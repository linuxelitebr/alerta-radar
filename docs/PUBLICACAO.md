# Publicar uma versão

1. Atualize os pontos do OpenStreetMap com `python3 scripts/atualizar_osm.py`. Se a automação abriu um pull request com eles, basta o merge.
2. Aumente `versionCode` e `versionName` em `app/build.gradle.kts` e atualize o `CHANGELOG.md`.
3. Crie e envie a tag: `git tag v0.1.0 && git push origin v0.1.0`.
4. O fluxo `release.yml` testa (inclusive as telas, em três versões do Android), assina e **publica** o release, com o APK e o texto da versão no `CHANGELOG.md`. Leva alguns minutos; acompanhe na aba Actions.

Não há etapa de revisão: confira o CHANGELOG antes de enviar a tag.

O fluxo compila a partir de uma cópia limpa do repositório, então gera só o APK sem a base do MapaRadar, `alerta-radar-X.Y.Z-publico.apk`.

Não anexe um APK compilado com um arquivo em `dados-locais/`: ele contém a base do MapaRadar, que não pode ser redistribuída.

## Atualização automática do OpenStreetMap

No dia 1 de cada mês, o fluxo `base-osm.yml` baixa os pontos, compara com os da `main` e faz uma destas coisas:

| Situação | O que acontece |
|---|---|
| Base normal, e a `main` igual à última versão | Lança a versão de correção (`0.9.0` vira `0.9.1`), depois de todos os testes |
| Base normal, mas a `main` tem mudanças no app ainda não publicadas | Abre um pull request só com os pontos, para sair na sua próxima versão |
| Menos de 50 mudanças em radares | Nada. Acumula para o mês seguinte |
| Base fora do normal, falha no download ou nos testes | Nada é publicado. Abre uma issue com o resumo |

O lançamento passa pelos mesmos testes de um pull request e pelo `release.yml`, com os emuladores. Mudanças só em documentação, testes, scripts e fluxos não contam como mudança no app.

### O que é "fora do normal"

Os limites estão no começo de `scripts/osm/comparar.py`. Eles saíram das mudanças reais de março a dezembro de 2026, mês a mês:

| | Maior valor em um mês (radares) | Limite |
|---|--:|--:|
| Saíram | 1,6% | 2% |
| Entraram | 7,8% | 10% |
| Mudaram de lugar, até 100 m | 1,4% | 4% |
| Mudaram de limite | 0,5% | 2% |

Lombadas e pedágios têm limites próprios. A comparação também para com:

- mais de 20% dos radares de uma região de 110 km apagados, ou mais de 150 novos nela;
- mais de 2 radares apagados na Serra das Araras, ou mais de 8 em Belo Horizonte;
- qualquer ponto fora do Brasil.

Aplicados a esses nove meses, os limites parariam em um: junho, quando 90 radares sumiram de uma faixa de Santa Catarina. A comparação não percebe um erro pequeno, como um radar falso isolado. Isso se corrige no próprio mapa.

### Radares oficiais

A mesma execução atualiza [`dados/oficiais.csv`](DADOS.md#radares-oficiais), a partir do projeto Pardal. O app não depende dele: a última cópia boa fica no repositório.

- Se o Pardal não responder, mudar de formato ou trouxer algo fora do normal, a cópia anterior fica, o resumo diz o motivo e a atualização do OpenStreetMap segue.
- Linhas do mesmo poste, a até 5 m, viram um ponto com o menor limite.
- Um ponto sem nenhuma via a até 100 m fica de fora. As vias são as do OpenStreetMap que o Pardal publica por estado (cerca de 65 MB, baixados só para a conferência).
- A cópia anterior fica se:
  - mais de 10% dos pontos sumirem ou mudarem, ou mais de 20% entrarem ou mudarem;
  - uma fonte perder mais da metade dos radares;
  - menos de 80% dos limites de uma fonte baterem com os do OpenStreetMap, com 20 ou mais comparações;
  - mais de 5% dos pontos estiverem longe de qualquer via, ou não der para conferir.
- Com a cópia parada há mais de 90 dias, a automação abre uma issue.
- Mudança só nos radares oficiais não gera versão. Ela sai com a próxima do OpenStreetMap.

Os limites estão no começo de `scripts/atualizar_oficiais.py`. São uma escolha inicial, ainda sem histórico para conferir.

### Trechos de referência

Antes de publicar, `scripts/osm/trechos.py` percorre com o motor de alertas cerca de 900 km de rodovia, nos dois sentidos: a Dutra com a Serra das Araras, a Marginal Tietê, a Castello Branco e a SP-075. O traçado está em `core/src/test/resources/trechos.csv`.

- **Radar perdido:** um lugar que avisava deixou de avisar.
- **Avisos fora da pista:** os de radares a mais de 20 m do traçado, como os da pista paralela ou de outra via, subiram mais de 10%, com pelo menos 6 a mais.

Nos dois casos, a automação repete o percurso com os radares oficiais anteriores. Se o problema some, só eles ficam para trás. Se continua, a base nova conta como fora do normal. Um radar retirado de verdade também para a automação: confira e rode com `aceitar`.

O teste não percebe o aviso do radar da pista contrária a menos de 20 m. Um segundo teste confere se o [sentido](DADOS.md#radares-oficiais) dos radares oficiais bate com a pista onde eles estão.

### Configurar, uma vez

1. No computador, crie a chave: `ssh-keygen -t ed25519 -N "" -C base-osm -f base-osm`.
2. Em [Deploy keys](https://github.com/linuxelitebr/alerta-radar/settings/keys/new), cole o conteúdo de `base-osm.pub` e marque **Allow write access**.
3. Em [Secrets](https://github.com/linuxelitebr/alerta-radar/settings/secrets/actions/new), crie `BASE_OSM_DEPLOY_KEY` com o conteúdo do arquivo `base-osm`. Depois apague os dois arquivos.
4. Em [Actions > General](https://github.com/linuxelitebr/alerta-radar/settings/actions), marque **Allow GitHub Actions to create and approve pull requests**.

A chave existe porque o GitHub não roda os testes nem o `release.yml` para o que um fluxo envia com o token padrão. Ela só alcança este repositório e não passa por cima da proteção da `main`.

### Rodar à mão, trocar a frequência ou desligar

- **Rodar:** em [Actions > Base do OpenStreetMap](https://github.com/linuxelitebr/alerta-radar/actions/workflows/base-osm.yml), use **Run workflow**. O modo `simular` mostra o resumo e não publica nada.
- **Frequência:** linha `cron` de `base-osm.yml`.
- **Desligar:** na mesma página, menu **⋯ > Disable workflow**.

O GitHub desliga agendamentos em repositórios públicos após 60 dias sem atividade. Cada lançamento conta como atividade. Se ele desligar, reative na mesma página.

### Quando a automação para

- **Base fora do normal:** confira no mapa as regiões da issue. Se a mudança for real, rode com `aceitar` marcado: ele abre o pull request, e a versão fica por sua conta. Se for erro no mapa, espere a correção.
- **Falha:** abra a execução indicada na issue e rode de novo. Se o merge já tiver acontecido, sem a tag, envie a tag à mão, como no passo 3 do começo desta página.
- **Pull request aberto:** o fluxo não mexe nele. Faça o merge ou feche antes da próxima execução.

## Segredos do GitHub

| Segredo | Valor |
|---|---|
| `BASE_OSM_DEPLOY_KEY` | chave da [atualização automática](#configurar-uma-vez) |
| `KEYSTORE_BASE64` | saída de `base64 -w0 alerta-radar.jks` |
| `KEYSTORE_PASSWORD` | senha do arquivo |
| `KEY_ALIAS` | nome da chave |
| `KEY_PASSWORD` | senha da chave |

Os que começam com `KEY` são da assinatura do APK. Os três últimos estão em `keystore.properties`, nos campos `storePassword`, `keyAlias` e `keyPassword`.

Guarde uma cópia da chave fora do computador. Sem ela, não é possível atualizar o app já instalado nos aparelhos.

## Assinar localmente

Crie `keystore.properties` na raiz, que o Git ignora:

```properties
storeFile=/caminho/alerta-radar.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Depois execute `./gradlew :app:assembleRelease`.
