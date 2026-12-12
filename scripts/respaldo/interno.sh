#!/bin/sh
# Se ejecuta DENTRO de un contenedor de la imagen postgres:17. No lo llames directamente:
# lo lanzan respaldar.sh / respaldar.ps1 y probar-restauracion.sh / probar-restauracion.ps1.
#
# La conexión (RESPALDO_DATABASE_URL) y la contraseña de cifrado (RESPALDO_CLAVE) llegan como
# variables de entorno; nunca se escriben en disco ni aparecen en la línea de comandos.
# El volcado sin cifrar solo existe en una carpeta temporal dentro del contenedor, que se borra
# al terminar; no llega al disco del equipo.
set -eu

# Una fila "tabla|filas" por cada tabla del esquema public, con conteo exacto.
CONTEO_SQL="SELECT table_name || '|' || (xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM %I.%I', table_schema, table_name), false, true, '')))[1]::text FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' ORDER BY table_name"

contar() {
  psql "$1" -X -At -v ON_ERROR_STOP=1 -c "$CONTEO_SQL"
}

# AES-256 con clave derivada por PBKDF2 (formato estándar de openssl, se descifra en cualquier equipo).
cifrar() {
  openssl enc -aes-256-cbc -pbkdf2 -iter 600000 -salt -pass env:RESPALDO_CLAVE -in "$1" -out "$2"
}

descifrar() {
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -pass env:RESPALDO_CLAVE -in "$1" -out "$2"
}

accion="${1:-}"
case "$accion" in
  volcar)
    nombre="${2:?falta el nombre del respaldo}"
    : "${RESPALDO_DATABASE_URL:?falta la variable RESPALDO_DATABASE_URL}"
    : "${RESPALDO_CLAVE:?falta la variable RESPALDO_CLAVE}"
    trabajo="$(mktemp -d)"
    trap 'rm -rf "$trabajo"' EXIT

    echo "1/4 Conteo de filas antes del volcado"
    contar "$RESPALDO_DATABASE_URL" > "$trabajo/antes.txt"

    echo "2/4 Volcado con $(pg_dump --version)"
    pg_dump --dbname="$RESPALDO_DATABASE_URL" --format=custom --no-owner --no-privileges \
      --file="$trabajo/volcado.dump"
    # Comprueba que el archivo generado es un volcado legible.
    pg_restore --list "$trabajo/volcado.dump" > /dev/null

    echo "3/4 Conteo de filas después del volcado"
    contar "$RESPALDO_DATABASE_URL" > "$trabajo/despues.txt"

    echo "4/4 Cifrado"
    cifrar "$trabajo/volcado.dump" "/respaldo/$nombre.dump.enc"
    # El archivo cifrado debe poder descifrarse y dar exactamente el mismo volcado.
    descifrar "/respaldo/$nombre.dump.enc" "$trabajo/comprobacion.dump"
    cmp -s "$trabajo/volcado.dump" "$trabajo/comprobacion.dump"       || { echo "ERROR: el archivo cifrado no coincide con el volcado" >&2; exit 4; }
    {
      echo "# Respaldo $nombre · $(date -u +%Y-%m-%dT%H:%M:%SZ) · $(pg_dump --version)"
      echo "# tabla|filas, contadas justo antes del volcado"
      cat "$trabajo/antes.txt"
    } > "/respaldo/$nombre.conteos.txt"
    (cd /respaldo && sha256sum "$nombre.dump.enc" > "$nombre.dump.enc.sha256")

    echo
    echo "Filas por tabla:"
    sed 's/^/  /' "$trabajo/antes.txt"
    if ! cmp -s "$trabajo/antes.txt" "$trabajo/despues.txt"; then
      {
        echo "# tabla|filas, contadas justo después del volcado"
        cat "$trabajo/despues.txt"
      } > "/respaldo/$nombre.conteos-despues.txt"
      echo
      echo "AVISO: los conteos cambiaron durante el volcado (hubo actividad). El volcado es"
      echo "coherente, pero para comparar con exactitud conviene repetirlo en un momento sin uso."
      echo "Después del volcado:"
      sed 's/^/  /' "$trabajo/despues.txt"
    fi
    echo
    echo "Volcado cifrado: $nombre.dump.enc ($(wc -c < "/respaldo/$nombre.dump.enc") bytes)"
    ;;

  restaurar)
    archivo="${2:?falta el archivo .dump.enc}"
    : "${RESPALDO_CLAVE:?falta la variable RESPALDO_CLAVE}"
    trabajo="$(mktemp -d)"
    trap 'rm -rf "$trabajo"' EXIT

    if ! descifrar "/respaldo/$archivo" "$trabajo/volcado.dump" 2> "$trabajo/error.txt"; then
      echo "ERROR: no se pudo descifrar (¿contraseña incorrecta o archivo dañado?)" >&2
      exit 3
    fi
    createdb -U postgres restauracion
    pg_restore -U postgres --dbname=restauracion --no-owner --no-privileges --exit-on-error \
      "$trabajo/volcado.dump" >&2
    contar "postgresql:///restauracion?user=postgres"
    ;;

  restaurar-en)
    # Restauración real en la base indicada por RESPALDO_DESTINO_URL (debe estar vacía).
    archivo="${2:?falta el archivo .dump.enc}"
    : "${RESPALDO_CLAVE:?falta la variable RESPALDO_CLAVE}"
    : "${RESPALDO_DESTINO_URL:?falta la variable RESPALDO_DESTINO_URL}"
    trabajo="$(mktemp -d)"
    trap 'rm -rf "$trabajo"' EXIT

    if ! descifrar "/respaldo/$archivo" "$trabajo/volcado.dump" 2> "$trabajo/error.txt"; then
      echo "ERROR: no se pudo descifrar (¿contraseña incorrecta o archivo dañado?)" >&2
      exit 3
    fi
    existentes="$(psql "$RESPALDO_DESTINO_URL" -X -At -v ON_ERROR_STOP=1 -c "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'")"
    if [ "$existentes" != "0" ]; then
      echo "ERROR: la base de destino ya tiene $existentes tablas en el esquema public; debe estar vacía" >&2
      exit 5
    fi
    pg_restore --dbname="$RESPALDO_DESTINO_URL" --no-owner --no-privileges --exit-on-error       "$trabajo/volcado.dump"
    echo "Restauración terminada. Filas por tabla en el destino:"
    contar "$RESPALDO_DESTINO_URL" | sed 's/^/  /'
    ;;

  *)
    echo "Uso: interno.sh volcar <nombre> | restaurar <archivo.dump.enc> | restaurar-en <archivo.dump.enc>" >&2
    exit 64
    ;;
esac
