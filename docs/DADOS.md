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

O app soma cinco origens.

| Origem | Onde fica | Quem muda |
|---|---|---|
| OpenStreetMap | [`dados/openstreetmap.csv`](../dados/openstreetmap.csv), dentro do APK | [automação mensal](PUBLICACAO.md#atualização-automática-do-openstreetmap) |
| Órgãos oficiais | [`dados/oficiais.csv`](../dados/oficiais.csv), dentro do APK | [automação mensal](PUBLICACAO.md#radares-oficiais) |
| Arquivo importado | só no aparelho; em geral, do MapaRadar | cada importação o substitui |
| Comunidade | [`dados/comunidade.csv`](../dados/comunidade.csv), dentro do APK | pull request |
| Meus pontos de alerta | só no aparelho | botão "+" do painel, depois de classificados |

## Como as bases se juntam

O mesmo radar costuma estar nas duas bases, com alguns metros de diferença. O app forma um par com um ponto de cada base quando os dois são o mais próximo um do outro, do mesmo grupo e estão a até 50 m (30 m para lombadas).

- O par gera **uma fala**, dada pelo ponto que vier primeiro. Os bipes e a sirene seguem até o último.
- Nenhuma base tem prioridade. Com limites diferentes, só pontos a até 15 m formam par, e vale o menor limite.
- Pontos da mesma base nunca formam par, e radar móvel não forma par com fixo.

Antes disso, o app soma as duas bases que traz, pela mesma regra de par. Do par entre elas fica só o ponto do OpenStreetMap, com o menor limite dos dois. Um radar oficial sem par entra inteiro.

As distâncias saíram de uma comparação entre bases reais. As regras completas estão em [ARQUITETURA.md](ARQUITETURA.md#regras-de-alerta-alertengine).

## OpenStreetMap

`dados/openstreetmap.csv` é © [colaboradores do OpenStreetMap](https://www.openstreetmap.org/copyright), sob a [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Quem redistribuir o arquivo, mesmo alterado, precisa manter o crédito e a licença. Não acrescente a ele pontos de outras fontes.

Uma automação atualiza o arquivo todo mês. Para atualizar à mão:

```bash
python3 scripts/atualizar_osm.py
```

Um radar errado ou faltando se corrige no próprio [OpenStreetMap](https://www.openstreetmap.org), e a correção chega na versão seguinte.

## Radares oficiais

`dados/oficiais.csv` traz radares que órgãos de trânsito publicam, reunidos pelo projeto [Pardal](https://github.com/murkiriel/pardal) sob a [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Cada linha diz de quais órgãos veio. Não é uma publicação oficial, e nenhum órgão endossa o app. Parte das posições foi confirmada com dados dos © [colaboradores do OpenStreetMap](https://www.openstreetmap.org/copyright).

| Abrangência | Fontes |
|---|---|
| Rodovias federais | ANTT (CC BY), DNIT |
| Rodovias estaduais | DER-SP, DER-GO (Goinfra), DER-PE, DER-SE, Seinfra-BA, Ageto-TO, Detran-MA |
| Cidades | CET-SP, BHTrans (CC BY), prefeituras de Curitiba, Fortaleza, Recife, João Pessoa, Joinville, Santo André, Mogi das Cruzes e Juiz de Fora, Transalvador, EPTC de Porto Alegre, Semtran de Porto Velho |

Alguns órgãos, como a Goinfra e as prefeituras de Santo André e Mogi das Cruzes, publicam a lista sem declarar licença.

Entram só os radares ativos de fontes que dão a coordenada. Ficaram de fora:

- Inmetro e Prefeitura do Rio: a posição é tirada do endereço.
- DER-MG: a posição é calculada pelo km da rodovia.
- Detran-DF: os dados são de 2019.
- PRF: a maioria dos pontos não bate com as outras bases.

O limite de Fortaleza, João Pessoa, Juiz de Fora e Salvador não é usado, porque divergia das outras bases em cerca de 20% ou mais dos radares comparados.

**Sentido.** Cerca de 940 pontos trazem o rumo do trânsito que o radar fiscaliza (`rumo 92`, em graus). O app não avisa desses radares quem vem na pista contrária. Na dúvida, avisa. O sentido só fica no arquivo quando:

- a lista de ANTT, DNIT, DER-SP ou DER-GO o informa;
- o ponto está a até 30 m de uma via de mão única nesse mesmo rumo, no OpenStreetMap;
- a pista contrária também aparece, pelo menos 8 m mais longe.

Se o radar forma par com um ponto do OpenStreetMap ou do arquivo importado, esse outro ponto continua avisando nos dois sentidos.

**Para retirar uma fonte**, apague a linha dela em `SOURCES`, no começo de `scripts/atualizar_oficiais.py`, rode o script e abra um pull request com o resultado. Funciona mesmo com o Pardal fora do ar. Um radar que outra fonte também publica continua.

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
