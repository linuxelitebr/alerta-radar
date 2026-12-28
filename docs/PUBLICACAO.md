# Publicar uma versão

1. Aumente `versionCode` e `versionName` em `app/build.gradle.kts` e atualize o `CHANGELOG.md`.
2. Crie e envie a tag: `git tag v0.1.0 && git push origin v0.1.0`.
3. O fluxo `release.yml` testa, assina e anexa o APK a um rascunho de release. Revise e publique.

O fluxo compila a partir de uma cópia limpa do repositório, então o APK publicado nunca contém uma base local.

## Segredos do GitHub

| Segredo | Valor |
|---|---|
| `KEYSTORE_BASE64` | saída de `base64 -w0 alerta-radar.jks` |
| `KEYSTORE_PASSWORD` | senha do arquivo |
| `KEY_ALIAS` | nome da chave |
| `KEY_PASSWORD` | senha da chave |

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
