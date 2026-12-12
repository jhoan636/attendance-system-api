#!/usr/bin/env bash
# Respaldo cifrado de la base de datos. Solo necesita Docker.
#
#   bash respaldar.sh
#
# Pide la URL de conexión y la contraseña de cifrado (dos veces) sin mostrarlas. Para usarlo
# sin teclado (tarea programada), define RESPALDO_DATABASE_URL y RESPALDO_CLAVE en el entorno.
#
# Deja en la carpeta de salida: <nombre>.dump.enc, <nombre>.dump.enc.sha256 y <nombre>.conteos.txt
set -euo pipefail

# Lee un valor sin mostrarlo en pantalla.
pedir() { # mensaje -> valor por la salida estándar
  local valor=""
  IFS= read -rs -p "$1" valor || { echo >&2; echo "No se pudo leer el valor (sin teclado): define la variable de entorno." >&2; exit 1; }
  echo >&2
  printf '%s' "$valor"
}

if [ -z "${RESPALDO_DATABASE_URL:-}" ]; then
  RESPALDO_DATABASE_URL="$(pedir 'URL de conexión (postgresql://usuario:clave@host:puerto/base, no se muestra): ')"
fi
[ -n "$RESPALDO_DATABASE_URL" ] || { echo "La URL de conexión está vacía." >&2; exit 1; }

if [ -z "${RESPALDO_CLAVE:-}" ]; then
  RESPALDO_CLAVE="$(pedir 'Contraseña de cifrado (no se muestra): ')"
  repetida="$(pedir 'Repite la contraseña de cifrado: ')"
  [ "$RESPALDO_CLAVE" = "$repetida" ] || { echo "Las dos contraseñas no coinciden. No se hizo el respaldo." >&2; exit 1; }
  unset repetida
fi
[ -n "$RESPALDO_CLAVE" ] || { echo "La contraseña de cifrado está vacía." >&2; exit 1; }
# Solo para este proceso y el contenedor: no quedan definidas en la terminal desde la que se llama.
export RESPALDO_DATABASE_URL RESPALDO_CLAVE

aqui="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
salida="${RESPALDO_DIR:-$aqui/volcados}"
imagen="${RESPALDO_IMAGEN:-postgres:17}"
nombre="asistencia-$(date -u +%Y%m%d-%H%M%S)"
mkdir -p "$salida"

usuario=()
if [ "$(uname -s)" = "Linux" ]; then
  usuario=(--user "$(id -u):$(id -g)")   # para que los archivos no queden a nombre de root
fi

# MSYS_NO_PATHCONV evita que Git Bash en Windows reescriba las rutas del contenedor.
MSYS_NO_PATHCONV=1 docker run --rm "${usuario[@]}" \
  --add-host=host.docker.internal:host-gateway \
  -e RESPALDO_DATABASE_URL -e RESPALDO_CLAVE \
  -v "$aqui:/scripts:ro" -v "$salida:/respaldo" \
  "$imagen" sh /scripts/interno.sh volcar "$nombre"

echo "Carpeta: $salida"
echo "Siguiente paso: bash probar-restauracion.sh $nombre.dump.enc   (vuelve a pedir la contraseña)"
