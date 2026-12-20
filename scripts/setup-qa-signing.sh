#!/usr/bin/env bash
# Configuración única de la firma QA; ejecutar en un equipo propio, no en CI.
# Nunca usa los secrets de producción ni imprime material privado.
set -euo pipefail
umask 077

repo="mnavarrosqa/stocktin"
backup_dir="${HOME}/.config/stocktin/qa-signing"
keystore="$backup_dir/stocktin-qa.p12"
password_file="$backup_dir/password.txt"
cert_name="STOCKTIN_QA_CERT_SHA256"
key_name="STOCKTIN_QA_KEYSTORE_BASE64"
pass_name="STOCKTIN_QA_KEYSTORE_PASSWORD"

die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }
for cmd in gh keytool openssl awk grep tr; do
  command -v "$cmd" >/dev/null || die "Falta $cmd (GitHub CLI, JDK 17 y OpenSSL)."
done
gh auth status --hostname github.com >/dev/null 2>&1 || die "Iniciá sesión: gh auth login --hostname github.com --web"

# Leer únicamente nombres y la huella pública. Nunca se leen secretos de producción.
names=$(gh secret list --repo "$repo" --json name --jq '.[].name') || die "Tu sesión necesita permiso de administrador para los secrets del repositorio."
remote_cert=$(gh variable list --repo "$repo" --json name,value --jq '.[] | select(.name == "STOCKTIN_QA_CERT_SHA256") | .value') || die "No se pudo consultar la variable QA."
has_secret() { grep -Fxq "$1" <<<"$names"; }
has_existing=false
if has_secret "$key_name" || has_secret "$pass_name" || [ -n "$remote_cert" ]; then
  has_existing=true
fi

mkdir -p "$backup_dir"
chmod 700 "$backup_dir"
if [ ! -e "$keystore" ] && [ ! -e "$password_file" ]; then
  [ "$has_existing" = false ] || die "Ya existe configuración en GitHub, pero no está la copia local. No se genera otra clave ni se reemplaza la existente."
  temp_dir=$(mktemp -d "$backup_dir/.new.XXXXXX")
  trap 'rm -rf -- "$temp_dir"' EXIT
  openssl rand -hex 32 | tr -d '\n' > "$temp_dir/password.txt"
  keytool -genkeypair -alias stocktin-qa -keyalg RSA -keysize 3072 -sigalg SHA256withRSA \
    -validity 10000 -dname "CN=Stocktin QA, O=Stocktin" -storetype PKCS12 \
    -keystore "$temp_dir/stocktin-qa.p12" -storepass:file "$temp_dir/password.txt" >/dev/null
  mv "$temp_dir/stocktin-qa.p12" "$keystore"
  mv "$temp_dir/password.txt" "$password_file"
elif [ ! -f "$keystore" ] || [ ! -f "$password_file" ]; then
  die "La copia local está incompleta. Recuperá ambos archivos; no se reemplazará una clave."
fi
chmod 600 "$keystore" "$password_file"
fingerprint=$(keytool -exportcert -alias stocktin-qa -storetype PKCS12 \
  -keystore "$keystore" -storepass:file "$password_file" | openssl dgst -sha256 -r | awk '{print $1}')
[[ "$fingerprint" =~ ^[0-9a-f]{64}$ ]] || die "No se pudo verificar el certificado local."

# Se fija primero la huella pública; permite retomar una carga interrumpida
# sin generar otra clave ni pisar los secretos ya existentes.
if [ -n "$remote_cert" ]; then
  normalized=$(printf '%s' "$remote_cert" | tr -d ':' | tr '[:upper:]' '[:lower:]')
  [ "$normalized" = "$fingerprint" ] || die "La huella local no coincide con la de GitHub. No se modificó la configuración."
else
  if has_secret "$key_name" || has_secret "$pass_name"; then
    die "Hay secrets QA preexistentes sin huella. No se pueden verificar; no se sobrescriben."
  fi
  printf '%s' "$fingerprint" | gh variable set "$cert_name" --repo "$repo"
fi
if ! has_secret "$key_name"; then
  openssl base64 -A -in "$keystore" | gh secret set "$key_name" --repo "$repo"
fi
if ! has_secret "$pass_name"; then
  gh secret set "$pass_name" --repo "$repo" < "$password_file"
fi

# La huella no es secreta; los dos archivos privados permanecen en el equipo.
printf '\nFirma QA configurada para %s.\nCertificado SHA-256: %s\n' "$repo" "$fingerprint"
printf 'Conservá una copia segura y cifrada de ambos archivos en %s. No los subas al repo.\n' "$backup_dir"
printf 'La configuración de producción no se tocó. El siguiente build QA validará la huella antes de distribuir.\n'
