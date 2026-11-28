# Service configuration

`config-service` reads these files and serves them to the other services.

- Locally, `tools/run-local/start-backend.ps1` serves this folder directly.
- On Kubernetes, set `GIT_CONFIG_REPO` to this repository's URL; the server looks in `config-repo/`.

No keys are stored here. `JWT_SECRET`, `VAULT_MASTER_KEY` and `WEBHOOK_SECRET_ENCRYPTION_KEY`
come from the environment. The start script generates them once per machine.
