# CI do APK assinado

O arquivo `release.yml` é o workflow do GitHub Actions que compila o APK
assinado usando os secrets do repositório (KEYSTORE_BASE64,
KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD).

Ele ainda não está em `.github/workflows/` porque o token atual não tem o
escopo `workflow`. Para ativar:

1. `gh auth refresh -s workflow` (uma vez, na conta socrateslever1)
2. Mover `ci/release.yml` para `.github/workflows/release.yml` e dar push
3. Criar a tag `v1.5.3` — o CI compila e publica o APK na release
