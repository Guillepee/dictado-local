#!/usr/bin/env bash
# One-time setup on the repository owner's trusted PC. Never put key material in Git.
set -euo pipefail
umask 077
repo="Guillepee/dictado-local"
dir="${XDG_DATA_HOME:-$HOME/.local/share}/dictado-local/signing"
key="$dir/dictado-local.p12"
for tool in gh keytool openssl base64; do
  command -v "$tool" >/dev/null || { echo "Falta $tool. Instalalo antes de continuar." >&2; exit 1; }
done
gh auth status >/dev/null 2>&1 || { echo "Primero ejecutá gh auth login." >&2; exit 1; }
# Do not replace an already configured signer if its original key is not on this PC.
existing="$(gh secret list --repo "$repo")"
if [[ ! -f "$key" ]] && grep -qE '^DICTADO_SIGNING_KEYSTORE_(BASE64|PASSWORD)[[:space:]]' <<< "$existing"; then
  echo "Ya existe una clave de firma en GitHub. Recuperá la copia original; no generes otra." >&2
  exit 1
fi
mkdir -p "$dir"
chmod 700 "$dir"
read -r -s -p "Contraseña del almacén (guardala en tu gestor de contraseñas): " DICTADO_KEYSTORE_PASSWORD
echo
if [[ ${#DICTADO_KEYSTORE_PASSWORD} -lt 12 ]]; then
  echo "Usá una contraseña de al menos 12 caracteres." >&2
  exit 1
fi
export DICTADO_KEYSTORE_PASSWORD
trap 'unset DICTADO_KEYSTORE_PASSWORD' EXIT
if [[ ! -f "$key" ]]; then
  read -r -s -p "Repetí la contraseña: " confirmation
  echo
  [[ "$DICTADO_KEYSTORE_PASSWORD" == "$confirmation" ]] || { echo "Las contraseñas no coinciden." >&2; exit 1; }
  unset confirmation
  keytool -genkeypair -storetype PKCS12 -keystore "$key" -alias dictado-local \
    -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Dictado Local" \
    -storepass:env DICTADO_KEYSTORE_PASSWORD -keypass:env DICTADO_KEYSTORE_PASSWORD
fi
chmod 600 "$key"
fingerprint="$(keytool -exportcert -alias dictado-local -keystore "$key" \
  -storetype PKCS12 -storepass:env DICTADO_KEYSTORE_PASSWORD | openssl dgst -sha256 -r | awk '{print $1}')"
[[ "$fingerprint" =~ ^[a-f0-9]{64}$ ]] || { echo "No se pudo calcular la huella de la clave." >&2; exit 1; }
prior="$(gh variable list --repo "$repo" | awk '$1=="DICTADO_CERT_SHA256" {print $2}')"
if [[ -n "$prior" && "$prior" != "$fingerprint" ]]; then
  echo "La huella de la clave no coincide con la que ya usa el repositorio. No se modificó GitHub." >&2
  exit 1
fi
# Pin the public fingerprint first so a partial setup is safe to retry with the same key.
gh variable set DICTADO_CERT_SHA256 --repo "$repo" --body "$fingerprint"
base64 -w0 "$key" | gh secret set DICTADO_SIGNING_KEYSTORE_BASE64 --repo "$repo"
printf '%s' "$DICTADO_KEYSTORE_PASSWORD" | gh secret set DICTADO_SIGNING_KEYSTORE_PASSWORD --repo "$repo"
unset DICTADO_KEYSTORE_PASSWORD
echo "Firma configurada. Copia de seguridad: $key (guardala fuera del repositorio)."
echo "Huella pública: $fingerprint"
gh workflow run android.yml --repo "$repo" --ref main
