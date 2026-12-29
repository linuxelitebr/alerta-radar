#!/usr/bin/env bash
# Roda os testes de tela. Repete uma vez somente se o Android do emulador travar; falha do app não se repete.
set -o pipefail
log=$(mktemp)
./gradlew :app:connectedDebugAndroidTest 2>&1 | tee "$log" && exit 0
if grep -rqs 'System has crashed' "$log" app/build/outputs/androidTest-results; then
  echo "O emulador travou. Repetindo."
  adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
  sleep 20
  ./gradlew :app:connectedDebugAndroidTest
else
  exit 1
fi
