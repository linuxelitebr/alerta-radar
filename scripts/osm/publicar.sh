#!/usr/bin/env bash
# Publica a base nova: envia o branch, espera os testes, abre e faz o merge do pull request e envia a tag.
# Com ACAO=pr, para depois de abrir o pull request. Usado por .github/workflows/base-osm.yml.
set -euo pipefail
: "${ACAO:?}" "${VERSAO:?}" "${BASE:?}" "${RESUMO:?}" "${GH_TOKEN:?}" "${GITHUB_REPOSITORY:?}"
repo="repos/$GITHUB_REPOSITORY"
branch=base-osm/atualizar
tag="v$VERSAO"

title="chore: atualiza os pontos do OpenStreetMap"
if [ "$ACAO" = lancar ]; then title="chore: versão $VERSAO, com os pontos do OpenStreetMap atualizados"; fi

open_pull_request() {
  gh api -X POST "$repo/pulls" -f title="$title" -f head="$branch" -f base=main -F body=@"$RESUMO" --jq .number
}

main_moved() {
  [ "$(gh api "$repo/commits/main" --jq .sha)" != "$BASE" ]
}

# Espera os testes que a proteção da main exige, no commit $1.
wait_for_checks() {
  local required runs name result pending
  required=$(gh api "$repo/rules/branches/main" \
    --jq '.[] | select(.type == "required_status_checks") | .parameters.required_status_checks[].context')
  if [ -z "$required" ]; then echo "A main não exige nenhum teste. Nada será lançado."; return 1; fi
  for _ in $(seq 70); do
    runs=$(gh api "$repo/commits/$1/check-runs?per_page=100" --jq '.check_runs[] | "\(.name)\t\(.conclusion // "")"')
    pending=0
    while read -r name; do
      result=$(awk -F '\t' -v name="$name" '$1 == name { print $2; exit }' <<< "$runs")
      case "$result" in
        success) ;;
        "") pending=1 ;;
        *) echo "O teste $name terminou em $result."; return 1 ;;
      esac
    done <<< "$required"
    if [ "$pending" = 0 ]; then return 0; fi
    sleep "${PAUSA:-60}"
  done
  echo "Os testes não terminaram a tempo."
  return 1
}

wait_for_release() {
  local failed
  for _ in $(seq 70); do
    if gh api "$repo/releases/tags/$tag" --jq .html_url 2> /dev/null; then return 0; fi
    failed=$(gh api "$repo/actions/workflows/release.yml/runs?branch=$tag" \
      --jq '[.workflow_runs[] | select(.status == "completed" and .conclusion != "success")] | length')
    if [ "$failed" != 0 ]; then break; fi
    sleep "${PAUSA:-60}"
  done
  echo "A tag $tag foi enviada, mas a versão não saiu. Veja o fluxo Release."
  return 1
}

git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git switch -C "$branch"
git add dados/openstreetmap.csv dados/oficiais.csv CHANGELOG.md app/build.gradle.kts
git commit -m "$title"
git push --force origin "$branch"

if [ "$ACAO" = pr ]; then
  open_pull_request
  exit
fi

head=$(git rev-parse HEAD)
wait_for_checks "$head"
if main_moved; then echo "A main mudou durante os testes. Nada foi lançado."; exit 1; fi
number=$(open_pull_request)
merged=$(gh api -X PUT "$repo/pulls/$number/merge" -f merge_method=squash -f sha="$head" \
  -f commit_title="$title (#$number)" -f commit_message="" --jq .sha)
gh api -X DELETE "$repo/git/refs/heads/$branch" || true

# Entre a conferência e o merge, alguém pode ter mudado a main. A versão só pode ter o que foi testado.
git fetch origin main
if [ "$(git rev-parse "$merged^")" != "$BASE" ]; then echo "A main mudou antes do merge. A tag não foi criada."; exit 1; fi
git tag "$tag" "$merged"
git push origin "refs/tags/$tag"
wait_for_release
