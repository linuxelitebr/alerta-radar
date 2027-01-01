#!/usr/bin/env bash
# Publica os mapas de uma pasta no release "mapa", de onde o app baixa. Uso: publicar.sh pasta
set -euo pipefail
cd "$1"
texto="Mapas que o app baixa quando você pede. Não é uma versão do app: para instalar, veja a [última versão](../releases/latest).

Dados © [colaboradores do OpenStreetMap](https://www.openstreetmap.org/copyright), sob a [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Como são gerados: [docs/MAPA.md](../blob/main/docs/MAPA.md)."
# Sem --latest=false, a verificação de atualizações do app acharia este no lugar da última versão.
gh release view mapa --json id >/dev/null 2>&1 \
  || gh release create mapa --latest=false --target "$GITHUB_SHA" --title "Mapas" --notes "$texto"

anterior=$(gh release download mapa --pattern mapas.csv --output - 2>/dev/null || true)
gh release upload mapa ./*.mapa --clobber
# A lista por último: ela nunca aponta para um mapa que ainda não chegou.
gh release upload mapa mapas.csv --clobber

# A edição anterior fica até a próxima, para quem abriu a lista antes da troca.
gh release view mapa --json assets --jq '.assets[].name' | grep '\.mapa$' | while read -r nome; do
  if ! grep -qF ";$nome" mapas.csv && ! grep -qF ";$nome" <<<"$anterior"; then
    gh release delete-asset mapa "$nome" --yes
  fi
done
