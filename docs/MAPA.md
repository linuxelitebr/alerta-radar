# Mapa

A página **Mapa dos radares** mostra os pontos sobre estradas e ruas, sem internet depois de baixar o mapa. É para consultar parado: com os alertas ligados, o painel ocupa a tela.

O mapa do Brasil também melhora os alertas: o radar depois de uma curva é avisado mais cedo, e o de outra via deixa de mandar reduzir. As regras estão em [ARQUITETURA.md](ARQUITETURA.md).

## Os arquivos

O mapa não vem no APK. Cada pessoa baixa o que quer, dentro do app:

| Arquivo | O que traz |
|---|---|
| Brasil | rodovias, avenidas, cidades, bairros, rios, lagos, mar e postos de combustível |
| Um por estado | as outras ruas, que aparecem de perto sobre as do Brasil |

Cada edição fica num release próprio, `mapas-data-número`, porque os releases deste repositório são imutáveis: depois de publicados, não aceitam arquivos novos. A lista da edição atual é o `mapas.csv` do branch [`mapas`](https://github.com/linuxelitebr/alerta-radar/tree/mapas) (`sigla;nome;data;bytes;sha256;edição/arquivo`).

O app busca a lista só quando a pessoa toca em **Ver mapas disponíveis**, mostra o tamanho antes de baixar e confere o tamanho e o SHA-256 depois. O mapa antigo só é trocado quando o novo chegou inteiro.

Esses releases não são versões do app. Saem como pré-lançamento, que o GitHub nunca trata como o mais recente, porque a verificação de atualizações usa `releases/latest`.

Os dados são © [colaboradores do OpenStreetMap](https://www.openstreetmap.org/copyright), sob a [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/).

## Publicar ou atualizar

Em [Actions > Mapas](https://github.com/linuxelitebr/alerta-radar/actions/workflows/mapa.yml), use **Run workflow** e marque **Publicar**. Sem marcar, ele só gera os arquivos e mostra os tamanhos. Não há agenda: as estradas mudam pouco, e cada atualização faz a pessoa baixar tudo de novo.

Não precisa de versão nova do app. Quem já baixou vê **Atualizar** ao abrir a lista. A edição anterior fica publicada até a seguinte.

## Gerar no computador

Precisa do `osmium-tool` e de uns 10 GB livres.

```bash
pip install -r scripts/mapa/requirements.txt
python3 scripts/mapa/gerar.py brazil-latest.osm.pbf --data 2026-12-28 --saida mapas
```

O arquivo de origem é o [Brasil da Geofabrik](https://download.geofabrik.de/south-america/brazil.html). Para mudar só o desenho, `--pular-recorte` reaproveita os recortes da vez anterior, e `--estados SP RJ` limita os estados.

## Formato `.mapa`

Próprio, lido por `core/map/MapFile.kt` e gravado por `scripts/mapa/formato.py`. Comparado com MapLibre e mapsforge, os mesmos dados ocupam cerca de um quinto e o app usa menos memória, sem biblioteca nova.

- O país é dividido em células de 2° a 0,1°, conforme a ampliação. Só o índice fica na memória; cada célula é lida quando aparece na tela.
- Cada célula é comprimida com zlib. As posições são diferenças de 0,00001° (cerca de 1 m), com largura variável.
- Os postos têm um nível só deles, lido apenas com o filtro ligado. As versões que não o conhecem o ignoram. Entram os `amenity=fuel` abertos ao público, com a marca ou, na falta dela, o nome.
- O nome das vias vai como `sigla|nome`: de longe, só cabe a sigla.

Mudança incompatível exige aumentar a versão no cabeçalho e publicar a lista em outro branch: os apps antigos continuam lendo o `mapas`.

## Desenho

`MapView` lê a posição do mapa só na hora de desenhar, então arrastar não recompõe a tela. `MapTiles` lê as células em segundo plano e descarta as mais antigas, mas nunca as que estão à vista. Ao sair da página, os arquivos são fechados e a memória, liberada.

As lombadas passam de 90 mil e só aparecem de perto. O mesmo radar nas duas bases aparece uma vez.
