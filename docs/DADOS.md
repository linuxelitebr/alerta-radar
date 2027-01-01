# Dados

## Formato

CSV em UTF-8, separado por vírgula, sem cabeçalho:

```
longitude,latitude,Descrição - 60 kmh@60
```

- **Longitude vem antes da latitude.**
- O número depois do `@` é o limite em km/h. `0` significa "não informado".
- Maiúsculas e acentos na descrição não importam.
- Linhas iniciadas por `#` são comentários.
- Linhas inválidas são ignoradas e contadas na importação.

Descrições reconhecidas: `Radar Fixo`, `Radar Movel`, `Semaforo com Radar`, `Semaforo com Camera`, `Lombada`, `Pedagio` e `Policia Rodoviaria`. Qualquer outra vira "Ponto de alerta".

## Origens

O app soma quatro origens, sem apagar pontos.

| Origem | Onde fica | Quem muda |
|---|---|---|
| OpenStreetMap | [`dados/openstreetmap.csv`](../dados/openstreetmap.csv), dentro do APK | [automação mensal](PUBLICACAO.md#atualização-automática-do-openstreetmap) |
| Arquivo importado | só no aparelho; em geral, do MapaRadar | cada importação o substitui |
| Comunidade | [`dados/comunidade.csv`](../dados/comunidade.csv), dentro do APK | pull request |
| Meus pontos de alerta | só no aparelho | botão "+" do painel, depois de classificados |

## Como as bases se juntam

O mesmo radar costuma estar nas duas bases, com alguns metros de diferença. O app forma um par com um ponto de cada base quando os dois são o mais próximo um do outro, do mesmo grupo e estão a até 50 m (30 m para lombadas).

- O par gera **uma fala**, dada pelo ponto que vier primeiro. Os bipes e a sirene seguem até o último.
- Nenhuma base tem prioridade. Com limites diferentes, só pontos a até 15 m formam par, e vale o menor limite.
- Pontos da mesma base nunca formam par, e radar móvel não forma par com fixo.

As distâncias saíram de uma comparação entre bases reais. As regras completas estão em [ARQUITETURA.md](ARQUITETURA.md#regras-de-alerta-alertengine).

## OpenStreetMap

`dados/openstreetmap.csv` é © [colaboradores do OpenStreetMap](https://www.openstreetmap.org/copyright), sob a [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Quem redistribuir o arquivo, mesmo alterado, precisa manter o crédito e a licença. Não acrescente a ele pontos de outras fontes.

Uma automação atualiza o arquivo todo mês. Para atualizar à mão:

```bash
python3 scripts/atualizar_osm.py
```

Um radar errado ou faltando se corrige no próprio [OpenStreetMap](https://www.openstreetmap.org), e a correção chega na versão seguinte.

## Espelho da ANTT

A ANTT publica os [radares das rodovias federais concedidas](https://dados.antt.gov.br/dataset/radar), sob a licença Creative Commons Atribuição, mas o site costuma ficar fora do ar. O fluxo [Espelho da ANTT](../.github/workflows/espelho-antt.yml) tenta baixar o arquivo duas vezes por dia e guarda a cópia no branch `espelho-antt`. **O app ainda não usa esses dados.**

- `radares.csv` é a última cópia boa, sem alteração. `historico/` guarda uma cópia por data, e `fonte.json` cita a fonte, a licença e as datas.
- Um arquivo vazio, cortado, sem as colunas esperadas, mais antigo ou com mais de 20% de radares a menos é recusado, e a cópia anterior continua.
- A execução só falha se o arquivo for recusado ou se a ANTT passar mais de 30 dias sem responder. Antes da primeira cópia, a falta de resposta gera só um aviso na execução.
- Para desligar: **Actions → Espelho da ANTT → ⋯ → Disable workflow**.

## Enviar pontos para a comunidade

1. Com os alertas ligados, pare no local, toque em **+**, escolha o tipo e confirme.
2. Em **Meus pontos de alerta**, toque em **Exportar pontos**.
3. Copie as linhas para o fim de [`dados/comunidade.csv`](https://github.com/linuxelitebr/alerta-radar/edit/main/dados/comunidade.csv) e abra um pull request.

Regras:

- Só pontos que você viu e marcou no local. **Não copie do MapaRadar, do Waze, do Google Maps nem de outra base.**
- O arquivo é público e mostra lugares por onde você passa. Tire os pontos perto de casa se isso incomodar.
- Ao enviar, você coloca os pontos em domínio público ([CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/deed.pt-br)).

Os pontos aceitos entram no app na versão seguinte.

## Bases de terceiros

Não envie para o repositório, para issues ou para releases uma base cuja licença não permita redistribuição. Um APK compilado com um arquivo em `dados-locais/` contém a base inteira, então a mesma regra vale para ele.

O [MapaRadar](https://www.maparadar.com) licencia os dados em CC BY-NC-ND 4.0 e não permite redistribuí-los em apps, mesmo sem fins lucrativos (seção 2 dos [Termos de Uso](https://www.maparadar.com/termos.html)). Por isso, o repositório e os releases não trazem a base: cada pessoa baixa e importa a sua. A licença do código não se aplica aos dados.

Em testes, use pontos fictícios como os de [`samples/exemplo.csv`](../samples/exemplo.csv).
