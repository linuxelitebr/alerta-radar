# Preparar o ambiente

## 1. Android Studio

Instale a versão estável mais recente, em <https://developer.android.com/studio>, e aceite a instalação padrão do SDK. Ela já traz o JDK. Reserve cerca de 15 GB de disco e, de preferência, 16 GB de memória para usar o emulador.

## 2. Abrir o projeto

```bash
git clone https://github.com/linuxelitebr/alerta-radar.git
```

1. No Android Studio, use **File > Open** e escolha a pasta `alerta-radar`, não a pasta `app`.
2. Aguarde o fim do **Gradle Sync**. A primeira vez baixa as dependências e demora.
3. Se faltar o SDK 37.2, aceite a instalação sugerida ou use **Tools > SDK Manager**.
4. Se o Studio oferecer atualizar o Android Gradle Plugin, faça isso num PR separado.

## 3. Rodar no celular

1. No celular, toque sete vezes em **Número da versão**, em **Configurações > Sobre o telefone**.
2. Ative **Depuração USB** em **Opções do desenvolvedor**, conecte o cabo e autorize o computador.
3. No Studio, escolha o aparelho e clique em **Run**.

A versão de desenvolvimento usa o identificador com final `.debug`, então convive com a versão final instalada.

No Linux, se o aparelho não aparecer, instale as regras de USB (`android-sdk-platform-tools-common` no Debian e no Ubuntu) e reconecte o cabo.

## 4. Base de pontos

O APK já traz os pontos do OpenStreetMap, de órgãos oficiais e da comunidade. Para somar os do MapaRadar, o jeito mais simples é importar o CSV pelo próprio app, uma vez. Ele permanece nas atualizações.

Para um APK **de uso pessoal** já com a base do MapaRadar, copie o arquivo do MapaRadar para `dados-locais/`, com o nome original (`maparadar.csv.xls`) ou como `alertas.csv`, e compile:

```bash
cp ~/Downloads/maparadar.csv.xls dados-locais/
./gradlew :app:assembleDebug
```

```powershell
copy "$HOME\Downloads\maparadar.csv.xls" dados-locais\
.\gradlew.bat :app:assembleDebug
```

O APK sai em `app/build/outputs/apk/debug` e instala ao lado da versão oficial. O Git ignora a pasta `dados-locais/`. **Não distribua esse APK:** a licença do MapaRadar não permite. Veja [DADOS.md](DADOS.md).

## 5. Onde mexer

| Quero mudar | Arquivo |
|---|---|
| Quando e a que distância avisar | `core/.../AlertEngine.kt` |
| O que é falado | `core/.../Phrases.kt` e `AlertPoint.kt` |
| Leitura do CSV | `core/.../CsvParser.kt` |
| Painel com os alertas ligados | `app/.../DrivingPanel.kt` |
| Outras telas | `app/.../MainScreen.kt`, `HomePage.kt` e `SettingsPages.kt` |
| Textos da tela | `app/src/main/res/values/strings.xml` |
| Marcar pontos | `core/.../PendingPoint.kt`, `app/.../PointMarker.kt`, `AddPoint.kt` e `PendingPage.kt` |
| Cartões e ícones dos tipos | `app/.../TypeGrid.kt` e `TypeIcon.kt` |
| Bipe e voz | `app/.../AlertSpeaker.kt` |
| Mapa | `core/.../map/` e `app/.../map/` |
| Alertas que seguem a via | `core/.../road/` |
| Chance de chuva | `core/.../rain/` e `app/.../rain/` |
| GPS e segundo plano | `app/.../MonitorService.kt` |

Antes de cada commit, rode `./gradlew ktlintCheck test :app:lintDebug`. Se a formatação falhar, `./gradlew ktlintFormat` corrige quase tudo. No Windows, use `gradlew.bat`.
