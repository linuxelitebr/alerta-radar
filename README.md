# Alerta Radar

[![CI](https://github.com/linuxelitebr/alerta-radar/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/linuxelitebr/alerta-radar/actions/workflows/ci.yml)
[![Versão](https://img.shields.io/github/v/release/linuxelitebr/alerta-radar?label=vers%C3%A3o)](https://github.com/linuxelitebr/alerta-radar/releases/latest)
[![Licença](https://img.shields.io/badge/licen%C3%A7a-Apache%202.0-blue)](LICENSE)

App Android que avisa por bipe e voz quando você se aproxima de radares, lombadas, pedágios, semáforos com câmera ou radar e postos da polícia rodoviária. Os alertas funcionam sem internet, e o app não pede conta e não tem anúncio.

Não é navegador: não traça rota. Faz uma coisa só: avisar do radar antes que a multa avise.

<img src="docs/tela-alerta.png" alt="Painel a 80 km/h com um radar de 60 a 720 metros; em vermelho, a 130 metros, com o aviso Reduza para 60; e sem pontos à frente, com a chance de chuva" width="720">

## O que ele faz

**Na estrada**

- Mostra o que vem nos próximos 2 km: o tipo do ponto, a distância e o limite de velocidade, quando a base informa.
- Quanto mais rápido você estiver, mais cedo ele avisa.
- Se a base não traz o limite, a voz pede para conferir a placa. Onde cada pista tem o seu, ela diz todos.
- Radares em sequência não passam em branco: ao passar o primeiro, ele fala "outro radar à frente", e os bipes seguem até o último.
- Conforme o radar se aproxima, os bipes ficam mais rápidos. O ritmo mais rápido começa cerca de 100 m antes do radar, e você pode mudar essa distância.
- Se você estiver dentro do limite de velocidade, os bipes são discretos. Se estiver acima, eles viram sirene e a voz manda reduzir.
- Com o mapa do Brasil baixado, acompanha a via: o radar depois de uma curva é avisado mais cedo, e o de uma via paralela, quando afastado da sua, não manda reduzir. Sem o mapa, os alertas também funcionam, guiados só pela direção do carro.
- Funciona com a tela apagada ou atrás de outro app, com uma janelinha opcional.
- Tem painel escuro, em pé ou deitado, com opção de manter a tela acesa.
- Avisa quando os alertas falham: sem sinal de GPS, com o volume em zero ou se o Android encerrar o app.
- Parar exige um toque longo no painel ou a confirmação na notificação. Esbarrão não desliga alerta.

**Com o veículo parado**

- Mostra num mapa onde estão os radares, as lombadas, os pedágios e, se você ligar, os postos de combustível. O toque em um radar diz o tipo, o limite e de qual base ele veio.
- O mapa é opcional e, depois de baixado, funciona sem internet. Você escolhe no app: o do Brasil, com estradas e avenidas, e os dos estados, com as ruas.

**Do seu jeito**

- Liga e desliga cada tipo de alerta.
- Ajusta a antecedência, o jeito de falar e a voz, entre as instaladas no aparelho.
- Se você ligar, mostra a chance de chuva no painel e avisa por voz da chuva à frente, quando pelo menos dois de três centros de previsão concordam. Os radares têm sempre a vez.
- Atalho para a previsão de chuva, no app de clima do aparelho, na tela de clima do Google ou no navegador.
- Início rápido: botão nas Configurações rápidas do Android e lembrete quando o Bluetooth do carro ou do capacete conecta.

**Seus pontos**

- Faltou uma lombada na base? Toque no "+" do painel. Parado, você já escolhe o tipo. Andando, um toque guarda o lugar, e você diz o que era quando parar.
- Só pare e mexa no celular em local permitido e seguro. No semáforo, manusear o aparelho pode dar multa.
- Dá para ver cada um no mapa, remover, exportar e importar. Atualizar a base não apaga os seus pontos.
- Quem quiser pode [enviar os seus para a comunidade](docs/DADOS.md#enviar-pontos-para-a-comunidade).

**Privacidade**

- A sua localização não sai do aparelho, a menos que você ligue a **Chance de chuva**, que começa desligada. Fora ela, o app só usa a internet para **Verificar atualizações** ou para baixar mapas, quando você pede. Veja [Privacidade](docs/PRIVACIDADE.md).

<img src="docs/telas.png" alt="Tela inicial com o botão Iniciar, mapa dos radares no centro de São Paulo e ajustes de como avisar" width="720">

Requer Android 8.0 ou mais recente, com GPS. Para os avisos falados, o aparelho precisa de uma voz em português; sem ela, o app só bipa.

## Uso

1. Baixe e instale o APK em [Releases](https://github.com/linuxelitebr/alerta-radar/releases).
2. O app já vem com os radares, as lombadas e os pedágios do OpenStreetMap, e com radares publicados por órgãos oficiais. **No Brasil, é muito recomendado importar também a base do MapaRadar**: há milhares de radares que só existem lá. Ela não vem no app porque a licença não permite. No [MapaRadar](https://www.maparadar.com), entre com a sua conta gratuita, escolha **CSV** em Formato do GPS, marque **todos** em Tipo de Alerta e exporte. O plano gratuito permite um download nacional por mês, com dados do mês anterior.
3. Abra o arquivo baixado com o Alerta Radar, ou use **Importar arquivo** no app. Dados de outra fonte também servem, no [formato descrito aqui](docs/DADOS.md).
4. Toque em **Iniciar** e permita a localização **precisa**, "durante o uso do app".
5. Em **Como avisar**, use **Testar som e voz** antes de dirigir. Os avisos usam o volume de mídia.
6. Para encerrar, segure o botão **Segure para parar**.

O app junta as bases no aparelho: o mesmo radar em mais de uma gera um aviso só, e os que só existem em uma delas continuam.

Depois de um mês, a tela inicial avisa que a base do MapaRadar está velha. É só repetir os passos 2 e 3. Os pontos que vêm no app se atualizam com ele.

Depois de 60 dias na mesma versão, a tela inicial lembra que pode haver uma nova. O botão consulta o GitHub e, se houver, abre a página para baixar. O app nunca procura sozinho.

### Instalação fora da Play Store

O app ainda está em testes e é distribuído só aqui. A Play Store está nos planos, sem data.

Na primeira vez, o Android pede para liberar a instalação de apps pelo navegador ou gerenciador de arquivos.

Desde 30 de setembro de 2026, o Android exige no Brasil a [verificação do desenvolvedor](https://developer.android.com/developer-verification), mas só para apps instalados por lojas participantes, como a Play Store. APK baixado direto, como este, ainda não entra na regra. O Google prevê ampliá-la em 2027. Se um dia a instalação for bloqueada, use o fluxo avançado do Android ou `adb install`, pelo computador.

## Limitações

- Poucos radares vêm com o sentido da via. O app filtra pelo seu rumo, mas pode avisar sobre um radar da pista contrária ou de uma rua paralela próxima.
- Os avisos são tão bons quanto a base: radar novo só aparece quando você atualiza o app, importa um arquivo mais recente ou marca o ponto. A cobertura do OpenStreetMap e dos órgãos oficiais varia muito de uma cidade para outra.
- A chance de chuva vale para uma região de uns 25 km e costuma errar a hora e o lugar das pancadas de verão.
- O app não inicia sozinho. Para isso, o Android exigiria a permissão de localização o tempo todo. O máximo que ele faz é lembrar, se você ativar o lembrete do Bluetooth.
- Alguns fabricantes encerram apps em segundo plano. Em **Configurações > Apps > Alerta Radar > Bateria**, escolha **Sem restrições**. O caminho pode variar conforme o aparelho.

O app é um apoio. A sinalização da via sempre prevalece.

## Compilar

Você precisa do JDK 17 ou mais recente e do Android SDK 37.2. O passo a passo com o Android Studio está em [docs/DESENVOLVIMENTO.md](docs/DESENVOLVIMENTO.md).

```bash
./gradlew :app:assembleDebug      # APK em app/build/outputs/apk/debug
./gradlew test :app:lintDebug     # testes e análise estática
```

Para um APK de uso pessoal com a base do MapaRadar embutida, veja [Base de pontos](docs/DESENVOLVIMENTO.md#4-base-de-pontos).

## Projeto

| Pasta | Conteúdo |
|---|---|
| `core/` | Leitura do CSV, busca por proximidade e regras de alerta. Kotlin puro, sem Android. |
| `app/` | GPS, som, armazenamento, Bluetooth e telas. |
| `dados/` | Pontos do OpenStreetMap, de órgãos oficiais e da comunidade, incluídos no APK. |
| `scripts/` | Atualização dos pontos, geração dos mapas e medição de desempenho, em Python. |
| `docs/` | [Arquitetura](docs/ARQUITETURA.md), [dados](docs/DADOS.md), [privacidade](docs/PRIVACIDADE.md), [desempenho](docs/DESEMPENHO.md), [mapa](docs/MAPA.md) e [publicação](docs/PUBLICACAO.md). |

Quer contribuir? Comece por [CONTRIBUTING.md](CONTRIBUTING.md). O que mudou está no [CHANGELOG](CHANGELOG.md), e o que vem a seguir, no [roadmap](docs/ROADMAP.md). Para relatar uma falha de segurança, veja [SECURITY.md](SECURITY.md).

## Licença

O código está sob a [Apache 2.0](LICENSE). Ela não cobre os dados, que têm licença própria:

| O quê | Origem | Licença |
|---|---|---|
| `dados/openstreetmap.csv` e os mapas que o app baixa | © [colaboradores do OpenStreetMap](https://www.openstreetmap.org/copyright) | [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/) |
| `dados/oficiais.csv` | [órgãos oficiais](docs/DADOS.md#radares-oficiais), reunidos pelo projeto [Pardal](https://github.com/murkiriel/pardal) | [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/) |
| `dados/comunidade.csv` | quem contribui com o projeto | [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/deed.pt-br) |
| Previsão de chuva | [Open-Meteo.com](https://open-meteo.com/) | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), com acesso grátis só para uso não comercial |
| Fonte Barlow | [The Barlow Project Authors](https://github.com/jpt/barlow) | [SIL OFL 1.1](app/src/main/assets/licencas/Barlow-OFL.txt) |
