# Alerta Radar

App Android que avisa por bipe e voz quando você se aproxima de radares, lombadas, pedágios, semáforos com câmera e postos da polícia rodoviária. Sem internet, sem conta e sem anúncio.

Não é navegador: não tem mapa nem rota. Faz uma coisa só, que é avisar do radar antes de a multa avisar.

<img src="docs/tela-alerta.png" alt="Painel com o radar a 720 metros e, ao lado, em vermelho, com o radar a 130 metros e o aviso Reduza 30 km/h" width="480">

## O que ele faz

**Na estrada**

- Mostra o que vem nos próximos 2 km: o tipo do ponto, a distância e o limite de velocidade, quando a base informa.
- Avisa mais cedo quanto mais rápido você estiver.
- Os bipes aceleram perto do radar e chegam ao máximo 100 m antes, distância ajustável. Dentro do limite são discretos; acima, viram sirene e a voz manda reduzir.
- Funciona com a tela apagada ou atrás de outro app, com uma janelinha opcional.
- Painel escuro, em pé ou deitado, que mantém a tela acesa se você quiser.
- Avisa quando o GPS perde o sinal, em vez de ficar calado como se estivesse tudo bem.
- Parar exige um toque longo no painel ou a confirmação na notificação. Esbarrão não desliga alerta.

**Do seu jeito**

- Liga e desliga cada tipo de alerta.
- Ajusta a antecedência, o jeito de falar e a voz, entre as instaladas no aparelho.
- Início rápido: botão nas Configurações rápidas do Android e lembrete quando o Bluetooth do carro ou do capacete conecta.

**Seus pontos**

- Faltou uma lombada na base? Pare no local, toque no "+" e escolha o tipo. Já vale na próxima passagem.
- Dá para ver no mapa, remover, exportar e importar. Atualizar a base não apaga os seus pontos.
- Quem quiser pode [enviar os seus para a comunidade](docs/DADOS.md#enviar-pontos-para-a-comunidade).

**Privacidade**

- O app nem pede permissão de internet, então não tem como enviar a sua localização. Veja [Privacidade](docs/PRIVACIDADE.md).

<img src="docs/telas.png" alt="Painel parado com o botão de marcar ponto, ajustes de como avisar e a lista Meus pontos" width="720">

Requer Android 8.0 ou mais recente, com GPS.

## Uso

1. Baixe e instale o APK em [Releases](https://github.com/linuxelitebr/alerta-radar/releases).
2. O app não traz a base de radares, porque a licença dela não permite. No [MapaRadar](https://www.maparadar.com), entre com a sua conta, escolha **CSV** em Formato do GPS, marque **todos** em Tipo de Alerta e exporte.
3. Abra o arquivo baixado com o Alerta Radar, ou use **Importar arquivo** no app. Outras fontes também servem, no [formato descrito aqui](docs/DADOS.md).
4. Toque em **Iniciar** e permita a localização **precisa**, "durante o uso do app".
5. Em **Como avisar**, use **Testar som e voz** antes de dirigir. Os avisos usam o volume de mídia.
6. Para encerrar, segure o botão **Segure para parar**.

Depois de um mês, o app lembra de atualizar a base. É repetir os passos 2 e 3.

### Instalação fora da Play Store

O app ainda está em testes e é distribuído só aqui. A Play Store está nos planos, sem data.

No Brasil, o Android passou a restringir, em setembro de 2026, apps de desenvolvedores não verificados. Se a instalação for bloqueada, use o [fluxo avançado do Android](https://developer.android.com/developer-verification) ou instale pelo computador com `adb install`.

## Limitações

- A base não informa o sentido da via. O app filtra pelo seu rumo, mas pode avisar sobre um radar da pista contrária ou de uma rua paralela próxima.
- Os avisos são tão bons quanto a base: radar novo só aparece quando você importa um arquivo atualizado ou marca o ponto.
- O app não inicia sozinho. O Android exigiria a localização o tempo todo, então ele lembra e você toca.
- Alguns fabricantes encerram apps em segundo plano. Em **Configurações > Apps > Alerta Radar > Bateria**, escolha **Sem restrições**.

O app é um apoio. A sinalização da via sempre prevalece.

## Compilar

Você precisa do JDK 17 ou mais recente e do Android SDK 37.2. O passo a passo com o Android Studio está em [docs/DESENVOLVIMENTO.md](docs/DESENVOLVIMENTO.md).

```bash
./gradlew :app:assembleDebug      # APK em app/build/outputs/apk/debug
./gradlew test :app:lintDebug     # testes e análise estática
```

Para um APK de uso pessoal com a base embutida, veja [Base de pontos](docs/DESENVOLVIMENTO.md#4-base-de-pontos).

## Projeto

| Pasta | Conteúdo |
|---|---|
| `core/` | Leitura do CSV, busca por proximidade e regras de alerta. Kotlin puro, sem Android. |
| `app/` | GPS, áudio, armazenamento e tela. |
| `dados/` | Pontos da comunidade, incluídos no APK. |
| `docs/` | [Arquitetura](docs/ARQUITETURA.md), [dados](docs/DADOS.md), [privacidade](docs/PRIVACIDADE.md) e [publicação](docs/PUBLICACAO.md). |

Quer contribuir? Comece por [CONTRIBUTING.md](CONTRIBUTING.md). O que vem a seguir está no [roadmap](docs/ROADMAP.md).

## Licença

[Apache 2.0](LICENSE). A licença cobre o código, não as bases de terceiros. Os pontos em `dados/comunidade.csv` são de domínio público (CC0). A fonte Barlow usa a [SIL Open Font License](docs/licencas/Barlow-OFL.txt).
