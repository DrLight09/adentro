#!/usr/bin/env bash
# Crea la clave de firma FUERA del repositorio. Se ejecuta una sola vez en la vida de la app.
# Termux:  pkg install openjdk-21  y luego  bash crear-clave.sh
set -euo pipefail
dir="${1:-$HOME/adentro-firma}"
command -v keytool >/dev/null || { echo "Falta keytool: instala un JDK (Termux: pkg install openjdk-21)."; exit 1; }
mkdir -p "$dir"; chmod 700 "$dir"
if git -C "$dir" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  echo "Esa carpeta está dentro de un repositorio git. Elige otra."; exit 1
fi
[ -e "$dir/adentro.p12" ] && { echo "Ya existe $dir/adentro.p12. No la reemplazo."; exit 1; }
umask 077
ADENTRO_PASS="$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | cut -c1-32)"
export ADENTRO_PASS
keytool -genkeypair -storetype PKCS12 -keystore "$dir/adentro.p12" -alias adentro \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Adentro" \
  -storepass:env ADENTRO_PASS -keypass:env ADENTRO_PASS
base64 < "$dir/adentro.p12" | tr -d '\n' > "$dir/adentro.p12.b64"
printf 'ADENTRO_STORE_PASSWORD=%s\n' "$ADENTRO_PASS" > "$dir/secretos.txt"
cat <<FIN

Listo, en $dir
  1. GitHub > repositorio > Settings > Secrets and variables > Actions > New repository secret:
       ADENTRO_KEYSTORE_B64    = contenido de adentro.p12.b64
       ADENTRO_STORE_PASSWORD  = la contraseña que está en secretos.txt
  2. Guarda adentro.p12 y la contraseña en DOS sitios fuera del teléfono o PC
     (por ejemplo un USB y un gestor de contraseñas). Si se pierden, no podrás actualizar la app.
  3. Cuando termines, borra adentro.p12.b64.
FIN
