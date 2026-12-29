# Alerta Radar

App Android que avisa por bipe e voz quando você se aproxima de radares, lombadas, pedágios, semáforos com câmera e postos da polícia rodoviária.

<img src="docs/tela-alerta.png" alt="Painel com o radar a 720 metros e, ao lado, em vermelho, com o radar a 130 metros e o aviso Reduza 30 km/h" width="480">

- Mostra o próximo ponto, a distância e o limite, a partir de 2 km.
- Funciona sem internet, com a tela apagada ou com outro app aberto.
- A distância do aviso acompanha a sua velocidade.
- Os bipes aceleram conforme o radar se aproxima e chegam ao máximo 100 m antes, distância ajustável. Acima do limite, viram sirene e o app fala para reduzir.
- Painel escuro, em pé ou deitado, e janelinha sobre outros apps.
- Faltou uma lombada na base? Pare no local e marque no "+". Os seus pontos podem ser exportados e [enviados para a comunidade](docs/DADOS.md#enviar-pontos-para-a-comunidade).
- Início rápido: botão nas Configurações rápidas do Android e lembrete ao conectar o Bluetooth do carro ou do capacete.
- Cada tipo de alerta pode ser ligado ou desligado.
- Não coleta dados: o app nem pede permissão de internet. Veja [Privacidade](docs/PRIVACIDADE.md).

Requer Android 8.0 ou mais recente, com GPS.

## Uso

1. Baixe e instale o APK em [Releases](https://github.com/linuxelitebr/alerta-radar/releases).
2. O app não vem com pontos. No [MapaRadar](https://www.maparadar.com), entre com a sua conta, escolha **CSV** em Formato do GPS, marque **todos** em Tipo de Alerta e exporte. No app, toque em **Importar arquivo**. Outras fontes também servem, no [formato descrito aqui](docs/DADOS.md).
3. Toque em **Iniciar alertas** e permita a localização **precisa**, "durante o uso do app".
4. Em **Como avisar**, use **Testar som e voz** antes de dirigir. Os avisos usam o volume de mídia.
5. Para encerrar, segure o botão **Segure para parar**.

O repositório não inclui uma base de radares, só um [exemplo fictício](samples/exemplo.csv).

### Instalação fora da Play Store

O app ainda está em testes e é distribuído só aqui. A Play Store está nos planos, sem data.

No Brasil, o Android passou a restringir, em setembro de 2026, apps de desenvolvedores não verificados. Se a instalação for bloqueada, use o [fluxo avançado do Android](https://developer.android.com/developer-verification) ou instale pelo computador com `adb install`.

## Limitações

- A base não informa o sentido da via. O app filtra pelo seu rumo, mas pode avisar sobre um radar da pista contrária ou de uma rua paralela próxima.
- Os avisos são tão bons quanto a base: pontos novos ou removidos só mudam quando você importa um arquivo atualizado.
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
| `docs/` | [Arquitetura](docs/ARQUITETURA.md), [dados](docs/DADOS.md), [privacidade](docs/PRIVACIDADE.md) e [publicação](docs/PUBLICACAO.md). |

Quer contribuir? Comece por [CONTRIBUTING.md](CONTRIBUTING.md). O que vem a seguir está no [roadmap](docs/ROADMAP.md).

## Licença

[Apache 2.0](LICENSE). A licença cobre o código, não as bases de pontos. A fonte Barlow usa a [SIL Open Font License](docs/licencas/Barlow-OFL.txt).
