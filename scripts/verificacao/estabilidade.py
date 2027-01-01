"""Temporário: uso longo no Android 17, com a versão release. Só usa a base aberta."""
import pathlib
import subprocess
import sys
import time

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "desempenho"))
import aparelho
import rotas
from aparelho import PACKAGE, adb, shell

ROOT = pathlib.Path(__file__).resolve().parents[2]
DEBUG = f"{PACKAGE}.debug"


def simulate(self, positions, rate, route=0):
    # O Android 17 recusa posições adiantadas no tempo: uma por segundo, em tempo real.
    rate = 1
    output = shell(
        "am instrument -w -e class io.github.linuxelitebr.alertaradar.GpsDeTeste "
        f"-e posicoes {positions} -e ritmo {rate} -e rota {route} -e relogio {self.clock} "
        f"{DEBUG}.test/androidx.test.runner.AndroidJUnitRunner", timeout=positions / rate + 90)
    if "OK (1 test)" not in output:
        raise SystemExit(f"O GPS simulado falhou: {output[-1500:]}")
    self.clock = int(shell("getprop debug.gpsteste"))


aparelho.Phone.simulate = simulate
aparelho.build_driver = lambda: None
shell(f"mkdir -p {aparelho.REMOTE}; touch {aparelho.REMOTE}/motorista.jar")
for apk in "debug/app-debug.apk", "androidTest/debug/app-debug-androidTest.apk":
    print(apk, adb("install", "-r", "-g", str(ROOT / "app/build/outputs/apk" / apk)), flush=True)
print(shell("pm list instrumentation"), flush=True)
phone = aparelho.Phone(rotas.build(ROOT / "dados/openstreetmap.csv"))
phone.install(sys.argv[1])
problems = []


def check(where):
    crash = shell(f"logcat -d -b crash | grep -A12 '{PACKAGE}'")
    anr = shell(f"logcat -d -b all | grep -E 'ANR in {PACKAGE}|am_anr.*{PACKAGE}'")
    if crash or anr:
        problems.append(where)
        print("PROBLEMA em", where, crash[:3000], anr[:600], flush=True)
        shell("logcat -b all -c")


def step(name, action):
    begin = time.monotonic()
    try:
        action()
    except SystemExit as error:
        problems.append(f"{name}: {error}")
        print("FALHOU", name, error, flush=True)
    check(name)
    print(f"{name}: {time.monotonic() - begin:.0f} s, problemas até aqui: {len(problems)}", flush=True)


def start():
    phone.turn_on()
    phone.settle()
    phone.drive(40, 1)


def long_drive():
    """36 min de trajeto em tempo real, com o app na tela, na janelinha, com a tela apagada e girada."""
    print("início", phone.memory(), flush=True)
    for turn in range(9):
        mode = ("tela", "janelinha", "apagada")[turn % 3]
        if mode == "tela":
            shell(f"input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; am start -n {aparelho.ACTIVITY}")
        elif mode == "janelinha":
            shell("input keyevent KEYCODE_HOME")
        else:
            shell("input keyevent KEYCODE_SLEEP")
        cpu = phone.drive(240, 1, turn)
        if not phone.running():
            raise SystemExit(f"serviço parou com {mode}")
        print(f"{(turn + 1) * 4} min, {mode}, {cpu} ms por posição", phone.memory(), flush=True)
    shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")


def rotate():
    shell(f"am start -n {aparelho.ACTIVITY}; settings put system accelerometer_rotation 0")
    for turn in range(30):
        shell(f"settings put system user_rotation {turn % 4}")
        phone.drive(4, 1)
    shell("settings put system user_rotation 0")
    print("depois de 30 giros", phone.memory(), flush=True)


def cycles():
    for turn in range(25):
        phone.turn_off()
        phone.close()
        phone.turn_on()
        phone.drive(4, 1, turn)
        if turn % 5 == 4:
            print(f"{turn + 1} ciclos", phone.memory(), flush=True)


def doze():
    """Economia de energia do Android com a tela apagada: o aviso não pode parar."""
    shell("input keyevent KEYCODE_SLEEP; dumpsys battery unplug; dumpsys deviceidle force-idle")
    phone.drive(90, 1)
    print("em repouso forçado:", shell("dumpsys deviceidle get deep"), "serviço ligado:", phone.running(), flush=True)
    shell("dumpsys deviceidle unforce; dumpsys battery reset; input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")


def no_network():
    shell("cmd connectivity airplane-mode enable")
    phone.turn_off()
    phone.turn_on()
    phone.drive(90, 1)
    print("modo avião: serviço ligado", phone.running(), flush=True)
    shell("cmd connectivity airplane-mode disable")


def monkey(seed, running):
    """Toques ao acaso, com e sem os alertas ligados."""
    shell(f"am start -n {aparelho.ACTIVITY}")
    if running and not phone.running():
        phone.turn_on()
    if not running and phone.running():
        phone.turn_off()
    shell(f"am start -n {aparelho.ACTIVITY}")
    out = shell(
        f"monkey -p {PACKAGE} -s {seed} --throttle 40 --pct-syskeys 0 --pct-anyevent 0 --pct-rotation 2 "
        "--ignore-security-exceptions -v 6000 2>&1 | tail -4", timeout=900)
    print(f"monkey {seed}", out, flush=True)


step("início", start)
step("36 min de trajeto", long_drive)
step("giros", rotate)
step("25 ciclos de desligar, fechar, abrir e ligar", cycles)
step("repouso", doze)
step("sem internet", no_network)
for seed in range(4):
    step(f"toques ao acaso {seed}", lambda: monkey(seed, seed % 2 == 0))
step("reabre depois dos toques", lambda: (shell(f"am force-stop {PACKAGE}"), start()))
print("fim", phone.memory())
print("TOTAL DE PROBLEMAS", len(problems), problems)
