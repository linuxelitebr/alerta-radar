# Publicar uma versão

1. Atualize os pontos do OpenStreetMap com `python3 scripts/atualizar_osm.py`.
2. Aumente `versionCode` e `versionName` em `app/build.gradle.kts` e atualize o `CHANGELOG.md`.
3. Crie e envie a tag: `git tag v0.1.0 && git push origin v0.1.0`.
4. O fluxo `release.yml` testa (inclusive as telas, em três versões do Android), assina e **publica** o release, com o APK e o texto da versão no `CHANGELOG.md`. Leva alguns minutos; acompanhe na aba Actions.

Não há etapa de revisão: confira o CHANGELOG antes de enviar a tag.

O fluxo compila a partir de uma cópia limpa do repositório, então gera só o APK sem a base do MapaRadar, `alerta-radar-X.Y.Z-publico.apk`.

Não anexe um APK compilado com um arquivo em `dados-locais/`: ele contém a base do MapaRadar, que não pode ser redistribuída.

## Segredos do GitHub

| Segredo | Valor |
|---|---|
| `KEYSTORE_BASE64` | saída de `base64 -w0 alerta-radar.jks` |
| `KEYSTORE_PASSWORD` | senha do arquivo |
| `KEY_ALIAS` | nome da chave |
| `KEY_PASSWORD` | senha da chave |

Os três últimos estão em `keystore.properties`, nos campos `storePassword`, `keyAlias` e `keyPassword`.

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
