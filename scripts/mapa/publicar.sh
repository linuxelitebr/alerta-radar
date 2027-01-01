#!/usr/bin/env bash
# Publica os mapas de uma pasta, de onde o app baixa. Uso: publicar.sh pasta
# Os releases do repositório são imutáveis: cada edição tem o seu, e a lista, no branch "mapas", aponta para a atual.
set -euo pipefail
cd "$1"
data=$(cut -d';' -f3 mapas.csv | sort | tail -n 1)
edicao="mapas-$data-$GITHUB_RUN_NUMBER"
texto="Mapas que o app baixa quando você pede. Não é uma versão do app: para instalar, veja a [última versão](../releases/latest).

Dados © [colaboradores do OpenStreetMap](https://www.openstreetmap.org/copyright), sob a [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Como são gerados: [docs/MAPA.md](../blob/main/docs/MAPA.md)."

# Com os arquivos no mesmo comando, o gh cria um rascunho, envia tudo e só então publica.
# A verificação de atualizações do app usa releases/latest. Um pré-lançamento nunca ocupa esse lugar, nem se a última
# versão for apagada.
# Sem --target: o release sai da main atual. O GitHub recusa um commit cujos workflows mudaram desde que a geração começou.
gh release create "$edicao" ./*.mapa --prerelease --latest=false --title "Mapas de $data" --notes "$texto"

# A lista por último: ela nunca aponta para um mapa que ainda não chegou.
git init -q -b mapas lista
awk -F';' -v OFS=';' -v edicao="$edicao" '{ $6 = edicao "/" $6; print }' mapas.csv > lista/mapas.csv
git -C lista add mapas.csv
git -C lista -c user.name="github-actions[bot]" -c user.email="41898282+github-actions[bot]@users.noreply.github.com" \
  commit -qm "chore: mapas de $data"
# O branch só guarda a lista atual.
git -C lista -c credential.helper='!gh auth git-credential' push -q --force "${MAPAS_REMOTO:-https://github.com/$GH_REPO.git}" mapas

# A edição anterior fica até a próxima, para quem abriu a lista antes da troca.
gh release list --limit 100 --json tagName,createdAt \
  --jq '[.[] | select(.tagName | startswith("mapas-"))] | sort_by(.createdAt) | reverse | .[2:][].tagName' \
  | while read -r antiga; do
    gh release delete "$antiga" --yes --cleanup-tag
  done
