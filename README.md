# Alerta Radar

App Android que avisa por bipe e voz quando você se aproxima de radares, lombadas, pedágios, semáforos com câmera e postos da polícia rodoviária.

<img src="docs/tela-alerta.png" alt="Painel vermelho a 90 km/h, com radar fixo de limite 60 a 130 metros" width="240">

- Mostra o próximo ponto, a distância e o limite, a partir de 2 km.
- Funciona sem internet, com a tela apagada ou com outro app aberto.
- A distância do aviso acompanha a sua velocidade.
- Dá um segundo aviso se você continuar acima do limite perto do radar.
- Cada tipo de alerta pode ser ligado ou desligado.
- Não coleta dados: o app nem pede permissão de internet. Veja [Privacidade](docs/PRIVACIDADE.md).

Requer Android 8.0 ou mais recente, com GPS.

## Uso

1. Baixe e instale um dos APKs em [Releases](https://github.com/linuxelitebr/alerta-radar/releases):
   - `alerta-radar-X.Y.Z.apk`: já vem com uma base de pontos.
   - `alerta-radar-X.Y.Z-publico.apk`: vem sem base. Toque em **Importar arquivo** e escolha o seu CSV ([formato](docs/DADOS.md)).
2. Toque em **Iniciar alertas** e permita a localização **precisa**, "durante o uso do app".
3. Use **Testar em 5 s com a tela apagada** para conferir o som antes de dirigir.

O repositório não inclui uma base de radares, só um [exemplo fictício](samples/exemplo.csv).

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

Para embutir a sua base no APK de uso pessoal, salve-a como `dados-locais/alertas.csv` antes de compilar. O Git ignora essa pasta.

## Projeto

| Pasta | Conteúdo |
|---|---|
| `core/` | Leitura do CSV, busca por proximidade e regras de alerta. Kotlin puro, sem Android. |
| `app/` | GPS, áudio, armazenamento e tela. |
| `docs/` | [Arquitetura](docs/ARQUITETURA.md), [dados](docs/DADOS.md), [privacidade](docs/PRIVACIDADE.md) e [publicação](docs/PUBLICACAO.md). |

Quer contribuir? Comece por [CONTRIBUTING.md](CONTRIBUTING.md).

## Licença

[Apache 2.0](LICENSE). A licença cobre o código, não as bases de pontos importadas.
