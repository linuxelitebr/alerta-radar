"""O emulador visto de fora, por adb: instala, dirige e lê memória e CPU do app."""
import os
import pathlib
import re
import subprocess
import tempfile
import time

PACKAGE = "io.github.linuxelitebr.alertaradar"
ACTIVITY = f"{PACKAGE}/.MainActivity"
REMOTE = "/data/local/tmp"
STRINGS = pathlib.Path(__file__).resolve().parents[2] / "app/src/main/res/values/strings.xml"


def text(name):
    return re.search(rf'name="{name}">([^<]+)<', STRINGS.read_text(encoding="utf-8"))[1]


GPS_WORKING = text("notification_running")


def adb(*args, check=True, timeout=120):
    result = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout)
    if check and result.returncode:
        raise SystemExit(f"adb {' '.join(args)}: {result.stdout}{result.stderr}")
    return result.stdout.strip()


def shell(command, **options):
    return adb("shell", command, **{"check": False, **options})


def build_driver():
    """Compila o Motorista.java com o SDK que já está na máquina."""
    sdk = pathlib.Path(os.environ["ANDROID_HOME"])
    newest = lambda folder: max((sdk / folder).iterdir(), key=lambda path: [int(n) for n in re.findall(r"\d+", path.name)])
    source = pathlib.Path(__file__).with_name("Motorista.java")
    with tempfile.TemporaryDirectory() as folder:
        jar = pathlib.Path(folder, "motorista.jar")
        android = next(iter(sorted(sdk.glob("platforms/android-3*/android.jar"))))
        subprocess.run(["javac", "-nowarn", "-source", "8", "-target", "8", "-encoding", "UTF-8",
                        "-cp", android, "-d", folder, source], check=True, capture_output=True)
        subprocess.run([newest("build-tools") / "d8", "--release", "--min-api", "26", "--output", jar,
                        pathlib.Path(folder, "Motorista.class")], check=True, capture_output=True)
        adb("push", str(jar), f"{REMOTE}/motorista.jar")


class Phone:
    def __init__(self, routes):
        adb("root")
        adb("wait-for-device")
        build_driver()
        with tempfile.NamedTemporaryFile("w", suffix=".txt") as file:
            file.write(routes)
            file.flush()
            adb("push", file.name, f"{REMOTE}/rotas.txt")
        shell(f"chmod 644 {REMOTE}/motorista.jar {REMOTE}/rotas.txt")
        shell("settings put secure location_mode 3; settings put global hide_error_dialogs 1; svc power stayon true")
        shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; appops set android android:mock_location allow")
        self.clock = 0
        # Antes de abrir o app: a hora do GPS do emulador vem errada, no futuro, e depois de recebê-la
        # o Android descartaria todas as posições simuladas.
        self.simulate(1, 1)

    def install(self, apk):
        adb("uninstall", PACKAGE, check=False)
        adb("install", "-g", apk)
        shell("logcat -c")

    def pid(self):
        return shell(f"pidof {PACKAGE}")

    def running(self):
        return "isForeground=true" in shell(f"dumpsys activity services {PACKAGE}")

    def turn_on(self):
        shell(f"am start -n {ACTIVITY} -a {PACKAGE}.START")
        self.wait("alertas ligados", self.running)

    def turn_off(self):
        shell(f"am startservice -n {PACKAGE}/.MonitorService -a stop")
        # O serviço fala "Alertas encerrados" antes de sair.
        self.wait("alertas desligados", lambda: not self.running())

    def close(self):
        """Fecha a tela, para a próxima abertura criar outra: é aí que uma tela presa na memória aparece."""
        shell("input keyevent KEYCODE_BACK")
        self.wait("tela fechada", lambda: PACKAGE not in shell("dumpsys activity activities | grep -i ResumedActivity"))

    def open(self):
        """Abre pelo ícone, com os alertas desligados."""
        shell(f"am start -W -n {ACTIVITY}")
        self.settle()

    def put_maps(self, *files):
        folder = f"/data/data/{PACKAGE}/files/mapas"
        shell(f"mkdir -p {folder}")
        for file in files:
            adb("push", str(file), f"{folder}/{file.name[:2]}.mapa")
        shell(f"chown -R $(stat -c %u:%g /data/data/{PACKAGE}/files) {folder}; restorecon -R {folder}")

    def find(self, label):
        """O centro do que tem este texto ou descrição, ou None."""
        shell("uiautomator dump /sdcard/tela.xml")
        found = re.search(rf'(?:text|content-desc)="{re.escape(label)}"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',
                          shell("cat /sdcard/tela.xml"))
        if not found:
            return None
        left, top, right, bottom = map(int, found.groups())
        return (left + right) // 2, (top + bottom) // 2

    def tap(self, name, scroll=False):
        label, spot = text(name), None
        for _ in range(8):
            spot = self.find(label)
            if spot:
                break
            if scroll:
                shell("input swipe 500 1500 500 600 400")
            time.sleep(1)
        if not spot:
            raise SystemExit(f"Não apareceu na tela: {label}")
        shell(f"input tap {spot[0]} {spot[1]}")

    def browse_map(self, after=lambda: None):
        """Abre o mapa, arrasta, aproxima e volta."""
        self.tap("map_title", scroll=True)
        x, y = self.wait_for("map_closer")
        for _ in range(2):
            shell("input swipe 300 900 600 1100 300; input swipe 600 1100 300 900 300")
            shell("; ".join([f"input tap {x} {y}"] * 2))
        time.sleep(1)
        after()
        self.tap("back")
        self.wait_for("start_description")

    def wait_for(self, name):
        label, found = text(name), []
        self.wait(label, lambda: found.append(self.find(label)) or found[-1])
        return found[-1]

    def home(self):
        shell("input keyevent KEYCODE_HOME")
        time.sleep(1)

    @staticmethod
    def wait(what, condition, seconds=60):
        deadline = time.monotonic() + seconds
        while not condition():
            if time.monotonic() > deadline:
                raise SystemExit(f"Não aconteceu: {what}")
            time.sleep(0.5)

    def settle(self):
        """Espera a CPU acalmar: base lida, tela pronta."""
        quiet, last = 0, self.cpu()
        deadline = time.monotonic() + 60
        while quiet < 4 and time.monotonic() < deadline:
            time.sleep(0.5)
            now = self.cpu()
            quiet, last = (quiet + 1 if now - last <= 0.02 else 0), now

    def cpu(self):
        """Segundos de CPU que o processo do app já gastou."""
        fields = shell(f"cat /proc/{self.pid()}/stat").rsplit(")", 1)[-1].split()
        return (int(fields[11]) + int(fields[12])) / 100

    def simulate(self, positions, rate, route=0):
        output = shell(
            f"CLASSPATH={REMOTE}/motorista.jar su 1000 app_process {REMOTE} Motorista "
            f"{REMOTE}/rotas.txt {positions} {rate} {route} {self.clock} 2>&1", timeout=positions / rate + 60)
        done = re.search(r"posicoes (\d+) relogio (\d+)", output)
        if not done or int(done[1]) != positions:
            raise SystemExit(f"O GPS simulado falhou: {output[-2000:]}")
        self.clock = int(done[2])

    def drive(self, positions, rate, route=0):
        """Devolve os milissegundos de CPU que o app gastou por posição."""
        process, before = self.pid(), self.cpu()
        self.simulate(positions, rate, route)
        if self.pid() != process:
            raise SystemExit("O app caiu durante o trajeto:\n" + shell("logcat -d -b crash")[-3000:])
        spent = self.cpu() - before
        # Sem isto, posições que não chegam ao app dariam uma medição ótima.
        self.wait("GPS simulado recebido pelo app", self.has_gps, 5)
        return round(1000 * spent / positions, 1)

    def has_gps(self):
        return f"({GPS_WORKING})" in shell("dumpsys notification --noredact | grep android.text=")

    def memory(self):
        """Em MB, depois da coleta de lixo: sem ela, a variação do lixo esconde um vazamento."""
        for _ in range(2):  # A segunda recolhe o que dependia de finalizadores.
            shell(f"kill -USR1 {self.pid()}")
            time.sleep(1.5)
        info = shell(f"dumpsys meminfo {PACKAGE}")
        number = lambda pattern: int(re.search(pattern, info)[1])
        return {
            "pss": round(number(r"TOTAL(?: PSS)?:?\s+(\d+)") / 1024, 1),
            # Penúltima coluna: o que está em uso, e não o que está reservado.
            "java": round(number(r"Dalvik Heap\s+(?:\d+\s+)*?(\d+)\s+\d+\s*\n") / 1024, 2),
            "nativo": round(number(r"Native Heap\s+(?:\d+\s+)*?(\d+)\s+\d+\s*\n") / 1024, 2),
            "threads": int(shell(f"ls /proc/{self.pid()}/task | wc -l")),
            "telas": number(r"Activities:\s+(\d+)"),
        }
