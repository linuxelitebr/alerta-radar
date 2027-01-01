# Alerta Radar

App Android que avisa por bipe e voz quando você se aproxima de radares, lombadas, pedágios, semáforos com câmera ou radar e postos da polícia rodoviária. Os alertas funcionam sem internet, e o app não pede conta e não tem anúncio.

Não é navegador: não traça rota. Faz uma coisa só: avisar do radar antes que a multa avise.

<img src="docs/tela-alerta.png" alt="Painel com o radar a 720 metros e, ao lado, em vermelho, com o radar a 130 metros e o aviso Reduza 30 km/h" width="480">

## O que ele faz

**Na estrada**

- Mostra o que vem nos próximos 2 km: o tipo do ponto, a distância e o limite de velocidade, quando a base informa.
- Quanto mais rápido você estiver, mais cedo ele avisa.
- Radares em sequência não passam em branco: ao passar o primeiro, ele fala "outro radar à frente", e os bipes seguem até o último.
- Conforme o radar se aproxima, os bipes ficam mais rápidos. O ritmo mais rápido começa cerca de 100 m antes do radar, e você pode mudar essa distância.
- Se você estiver dentro do limite de velocidade, os bipes são discretos. Se estiver acima, eles viram sirene e a voz manda reduzir.
- Funciona com a tela apagada ou atrás de outro app, com uma janelinha opcional.
- Tem painel escuro, em pé ou deitado, com opção de manter a tela acesa.
- Avisa quando o GPS perde o sinal, em vez de ficar calado como se estivesse tudo bem.
- Parar exige um toque longo no painel ou a confirmação na notificação. Esbarrão não desliga alerta.

**Com o carro parado**

- Mostra num mapa onde estão os radares, as lombadas e os pedágios. O toque em um deles diz o tipo, o limite e de qual base ele veio. Os postos de combustível também podem ser ligados.
- O mapa funciona sem internet e é opcional: você baixa no app o do Brasil, com estradas e avenidas, e os dos estados que quiser, com as ruas.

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

<img src="docs/telas.png" alt="Painel parado com o botão de marcar ponto, ajustes de como avisar e a lista dos seus pontos" width="720">

Requer Android 8.0 ou mais recente, com GPS. Para os avisos falados, o aparelho precisa de uma voz em português; sem ela, o app só bipa.

## Uso

1. Baixe e instale o APK em [Releases](https://github.com/linuxelitebr/alerta-radar/releases).
2. O app já vem com os radares, as lombadas e os pedágios do OpenStreetMap, e com radares publicados por órgãos oficiais. **No Brasil, é muito recomendado importar também a base do MapaRadar**: há milhares de radares que só existem lá. Ela não vem no app porque a licença não permite. No [MapaRadar](https://www.maparadar.com), entre com a sua conta gratuita, escolha **CSV** em Formato do GPS, marque **todos** em Tipo de Alerta e exporte. O plano gratuito permite um download nacional por mês, com dados do mês anterior.
3. Abra o arquivo baixado com o Alerta Radar, ou use **Importar arquivo** no app. Dados de outra fonte também servem, no [formato descrito aqui](docs/DADOS.md).
4. Toque em **Iniciar** e permita a localização **precisa**, "durante o uso do app".
5. Em **Como avisar**, use **Testar som e voz** antes de dirigir. Os avisos usam o volume de mídia.
6. Para encerrar, segure o botão **Segure para parar**.

O app junta as duas bases no aparelho: o mesmo radar nas duas gera um aviso só, e nenhum ponto é apagado.

Depois de um mês, a tela inicial avisa que a base do MapaRadar está velha. É só repetir os passos 2 e 3. A do OpenStreetMap se atualiza com o app.

Depois de 60 dias na mesma versão, a tela inicial lembra que pode haver uma nova. O botão consulta o GitHub e, se houver, abre a página para baixar. O app nunca procura sozinho.

### Instalação fora da Play Store

O app ainda está em testes e é distribuído só aqui. A Play Store está nos planos, sem data.

Na primeira vez, o Android pede para liberar a instalação de apps pelo navegador ou gerenciador de arquivos.

Desde 30 de setembro de 2026, o Android exige no Brasil a [verificação do desenvolvedor](https://developer.android.com/developer-verification), mas só para apps instalados por lojas participantes, como a Play Store. APK baixado direto, como este, ainda não entra na regra. O Google prevê ampliá-la em 2027. Se um dia a instalação for bloqueada, use o fluxo avançado do Android ou `adb install`, pelo computador.

## Limitações

- Poucos radares vêm com o sentido da via. O app filtra pelo seu rumo, mas pode avisar sobre um radar da pista contrária ou de uma rua paralela próxima.
- Os avisos são tão bons quanto a base: radar novo só aparece quando você atualiza o app, importa um arquivo mais recente ou marca o ponto. A cobertura do OpenStreetMap varia muito de uma cidade para outra.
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
| `docs/` | [Arquitetura](docs/ARQUITETURA.md), [dados](docs/DADOS.md), [privacidade](docs/PRIVACIDADE.md), [desempenho](docs/DESEMPENHO.md), [mapa](docs/MAPA.md) e [publicação](docs/PUBLICACAO.md). |

Quer contribuir? Comece por [CONTRIBUTING.md](CONTRIBUTING.md). O que vem a seguir está no [roadmap](docs/ROADMAP.md).

## Licença

[Apache 2.0](LICENSE). A licença cobre o código, não as bases de pontos. Os dados em `dados/openstreetmap.csv` são © [colaboradores do OpenStreetMap](https://www.openstreetmap.org/copyright), sob a [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Os mapas que o app baixa têm a mesma origem e a mesma licença. Os radares em `dados/oficiais.csv` vêm de [órgãos oficiais](docs/DADOS.md#radares-oficiais), reunidos pelo projeto Pardal, também sob a ODbL. A previsão de chuva é do [Open-Meteo.com](https://open-meteo.com/), sob a [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), com acesso grátis só para uso não comercial. Os pontos em `dados/comunidade.csv` são de domínio público (CC0). A fonte Barlow usa a [SIL Open Font License](docs/licencas/Barlow-OFL.txt).
