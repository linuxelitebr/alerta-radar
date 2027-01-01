#!/usr/bin/env bash
# Temporário: roda o VerificacaoTest e guarda fotos e registro.
P=io.github.linuxelitebr.alertaradar.debug
adb shell 'rm -rf /data/local/tmp/fotos; mkdir -p /data/local/tmp/fotos; chmod 777 /data/local/tmp/fotos'
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put global hide_error_dialogs 1
adb logcat -G 16M; adb logcat -c
R=$(adb shell pm list instrumentation | grep "$P" | sed 's/instrumentation:\([^ ]*\) .*/\1/'); echo "$R"
for t in a_baseIncompleta b_telasNormais c_telasComLetraGrande d_telasDeitadas e_doisRadaresELombadas f_mapaDoBrasilEDutra g_mapaNaTela; do
  timeout 900 adb shell am instrument -w -e class io.github.linuxelitebr.alertaradar.VerificacaoTest#$t "$R" | grep -vE '^$|INSTRUMENTATION_CODE|^Time'
done
mkdir -p saida; adb pull /data/local/tmp/fotos saida/
adb logcat -d -s VERIFICA:I | tee saida/verifica.txt
adb logcat -d -s AlertaRadar:V > saida/app.txt
adb logcat -d -b crash > saida/crash.txt; cat saida/crash.txt | head -60
adb logcat -d | grep -E 'ANR in|am_anr' | head
exit 0
