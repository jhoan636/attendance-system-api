#!/usr/bin/env bash
# Prueba de restauración: descifra el respaldo, lo restaura en un PostgreSQL desechable
# (un contenedor que se borra al terminar) y compara los conteos de filas con los del volcado.
#
#   bash probar-restauracion.sh asistencia-20261211-213000.dump.enc
#
# Pide la contraseña de cifrado sin mostrarla (o la toma de RESPALDO_CLAVE si está definida).
# Como hay que volver a teclearla, también sirve para detectar una contraseña mal escrita al
# hacer el respaldo.
set -euo pipefail

archivo="${1:?Uso: probar-restauracion.sh <archivo.dump.enc> (nombre dentro de la carpeta de respaldos)}"
if [ -z "${RESPALDO_CLAVE:-}" ]; then
  IFS= read -rs -p 'Contraseña de cifrado (no se muestra): ' RESPALDO_CLAVE     || { echo >&2; echo "No se pudo leer la contraseña (sin teclado): define RESPALDO_CLAVE." >&2; exit 1; }
  echo >&2
fi
[ -n "$RESPALDO_CLAVE" ] || { echo "La contraseña de cifrado está vacía." >&2; exit 1; }
export RESPALDO_CLAVE

aqui="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
salida="${RESPALDO_DIR:-$aqui/volcados}"
imagen="${RESPALDO_IMAGEN:-postgres:17}"
archivo="$(basename "$archivo")"
base="${archivo%.dump.enc}"
[ -f "$salida/$archivo" ] || { echo "No existe $salida/$archivo" >&2; exit 1; }
[ -f "$salida/$base.conteos.txt" ] || { echo "No existe $salida/$base.conteos.txt" >&2; exit 1; }

contenedor="respaldo-prueba-$$-$RANDOM"
export MSYS_NO_PATHCONV=1
limpiar() { docker rm -f -v "$contenedor" > /dev/null 2>&1 || true; }
trap limpiar EXIT

echo "1/3 PostgreSQL desechable ($contenedor)"
docker run -d --name "$contenedor" -e POSTGRES_PASSWORD="desechable-$RANDOM$RANDOM" \
  -v "$aqui:/scripts:ro" -v "$salida:/respaldo:ro" "$imagen" > /dev/null
# Dos comprobaciones seguidas: la imagen reinicia el servidor una vez al inicializarse.
listo=0
for _ in $(seq 1 60); do
  if docker exec "$contenedor" pg_isready -q -h 127.0.0.1 -U postgres; then
    listo=$((listo + 1)); [ "$listo" -ge 2 ] && break
  else
    listo=0
  fi
  sleep 1
done
[ "$listo" -ge 2 ] || { echo "El PostgreSQL de prueba no arrancó" >&2; exit 1; }

echo "2/3 Descifrado y restauración"
restaurado="$(docker exec -e RESPALDO_CLAVE "$contenedor" sh /scripts/interno.sh restaurar "$archivo")"

echo "3/3 Comparación de conteos"
esperado="$(grep -v '^#' "$salida/$base.conteos.txt")"
echo "$restaurado" | sed 's/^/  /'
if [ "$restaurado" = "$esperado" ]; then
  echo "CORRECTO: la restauración tiene las mismas filas por tabla que la base al hacer el volcado."
  exit 0
fi
if [ -f "$salida/$base.conteos-despues.txt" ] \
   && [ "$restaurado" = "$(grep -v '^#' "$salida/$base.conteos-despues.txt")" ]; then
  echo "CORRECTO: coincide con el conteo tomado justo después del volcado (hubo actividad durante el volcado)."
  exit 0
fi
echo "DIFERENCIAS (< esperado, > restaurado):" >&2
diff <(echo "$esperado") <(echo "$restaurado") >&2 || true
exit 2
