# Como contribuir

1. Abra uma issue antes de mudanças grandes ou de alterar regras de alerta.
2. Crie um branch a partir de `main`.
3. Rode `./gradlew ktlintCheck test :app:lintDebug`. Se mexeu em `scripts/`, rode também `python3 -m unittest discover -s` com a pasta alterada, como `scripts/osm`. Os de `scripts/mapa` precisam de `pip install -r scripts/mapa/requirements.txt`.
4. Abra um pull request pequeno, explicando o motivo da mudança.

## Convenções

- Commits no padrão [Conventional Commits](https://www.conventionalcommits.org/pt-br/): `feat:`, `fix:`, `docs:`, `test:`, `chore:`.
- Código em inglês. Comentários, textos e documentação em português.
- Regra de alerta nova ou alterada fica em `core` e vem com teste.
- Textos de tela ficam em `strings.xml`.
- Toda dependência nova precisa de justificativa. Não aceitamos SDKs de anúncio ou rastreamento, nem uso novo da internet sem discussão prévia. Ela só é usada para o que a pessoa pede ou liga, e só a chance de chuva envia a localização.

## Testar no emulador

As regras são testadas em `core`. A janelinha, o painel e o botão rápido são testados num emulador, com GPS simulado: `./gradlew :app:connectedDebugAndroidTest`. O CI roda esses testes em três versões do Android. O som não tem teste automático. Para conferir à mão, importe `samples/exemplo.csv`, inicie os alertas e simule um percurso:

```bash
python3 scripts/simular_trajeto.py --lat -23.0 --lon -46.0 --kmh 80
```

O veículo segue para o norte e passa pelo ponto informado. Teste também com a tela apagada.

## Memória e CPU

Todo PR é medido num emulador e reprova se a memória passar do limite ou crescer com o uso. Veja [docs/DESEMPENHO.md](docs/DESEMPENHO.md).

## Dados

Pontos que você marcou no local são bem-vindos em `dados/comunidade.csv`. Não envie bases de terceiros nem trajetos seus. Veja como em [docs/DADOS.md](docs/DADOS.md#enviar-pontos-para-a-comunidade).

Ao contribuir, você concorda em licenciar seu código sob a [Apache 2.0](LICENSE). Trate todos com respeito.
