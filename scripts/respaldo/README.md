# Respaldo de la base de datos

Scripts para sacar una copia cifrada de PostgreSQL y comprobar que se puede restaurar. Solo necesitan **Docker**: `pg_dump`, `pg_restore`, `psql` y `openssl` se ejecutan dentro de la imagen oficial `postgres:17`, así que no hay que instalar nada más.

| Archivo | Para qué |
| --- | --- |
| `respaldar.ps1` / `respaldar.sh` | Cuenta filas, hace el volcado (`pg_dump`, formato custom), vuelve a contar y cifra el resultado |
| `probar-restauracion.ps1` / `probar-restauracion.sh` | Descifra, restaura en un PostgreSQL desechable y compara los conteos |
| `interno.sh` | Lo que corre dentro del contenedor. No se llama a mano |

Hay versión para PowerShell (Windows) y para bash; hacen lo mismo.

## Uso en Windows (PowerShell)

```powershell
cd scripts\respaldo
.\respaldar.ps1
.\probar-restauracion.ps1 asistencia-AAAAMMDD-HHMMSS.dump.enc
```

Si PowerShell no deja ejecutar scripts: `powershell -ExecutionPolicy Bypass -File .\respaldar.ps1`.

## Uso en bash (Linux, macOS, Git Bash)

```bash
cd scripts/respaldo
bash respaldar.sh
bash probar-restauracion.sh asistencia-AAAAMMDD-HHMMSS.dump.enc
```

## Qué pide

- `respaldar` pide la **URL de conexión** y la **contraseña de cifrado dos veces**. Nada de lo que se teclea se muestra en pantalla ni queda en el historial, y al terminar no queda definido en la terminal. Si las dos contraseñas no coinciden, no hace el respaldo.
- `probar-restauracion` vuelve a pedir la contraseña y descifra con la que se le dé. Así, además de comprobar el volcado, confirma que la contraseña que recuerdas es la que abre el archivo.

La URL de la base de Railway es la **pública** del servicio Postgres (variable `DATABASE_PUBLIC_URL` del panel, la del proxy `*.proxy.rlwy.net`); la interna `postgres.railway.internal` no es accesible desde fuera. Para una base en el propio equipo, usa `host.docker.internal` como host en lugar de `localhost` (el volcado corre dentro de un contenedor).

Usa una contraseña larga con letras sin tilde, números y signos corrientes: los caracteres acentuados pueden codificarse distinto en PowerShell y en bash, y el archivo no abriría en el otro.

La versión de `pg_dump` debe ser igual o mayor que la del servidor. Producción es PostgreSQL 17; si se actualiza a 18, define `RESPALDO_IMAGEN=postgres:18`.

## Variables de entorno (opcionales)

Sirven para ejecutar los scripts sin teclado (por ejemplo desde una tarea programada). Si una variable está definida, no se pregunta por ese dato. Ni la conexión ni la contraseña se escriben nunca en los scripts ni se pasan como argumentos.

| Variable | Contenido |
| --- | --- |
| `RESPALDO_DATABASE_URL` | URL de conexión: `postgresql://usuario:clave@host:puerto/base` |
| `RESPALDO_CLAVE` | Contraseña con la que se cifra y descifra el volcado |
| `RESPALDO_DIR` | Carpeta de salida. Por defecto `scripts/respaldo/volcados/` (ignorada por git) |
| `RESPALDO_IMAGEN` | Imagen de Docker con las herramientas. Por defecto `postgres:17` |
| `RESPALDO_DESTINO_URL` | Solo para "Restaurar de verdad": URL de la base vacía de destino |

Ojo: con `RESPALDO_CLAVE` definida en la sesión, `probar-restauracion` usa esa misma y no detecta una contraseña mal escrita. Para el uso a mano es mejor no definirla.

## Qué produce

En la carpeta de salida, por cada respaldo:

- `asistencia-AAAAMMDD-HHMMSS.dump.enc`: el volcado cifrado (fecha en UTC).
- `asistencia-AAAAMMDD-HHMMSS.dump.enc.sha256`: huella para detectar copias dañadas.
- `asistencia-AAAAMMDD-HHMMSS.conteos.txt`: filas por tabla justo antes del volcado (`tabla|filas`).
- `...conteos-despues.txt`: solo si los conteos cambiaron mientras se hacía el volcado (hubo actividad).

El volcado sin cifrar no se guarda en el equipo: solo existe en una carpeta temporal dentro del contenedor de Docker, que se elimina al terminar. Antes de dar el respaldo por bueno, el script descifra el archivo y comprueba que es idéntico al volcado. El archivo de conteos no contiene datos personales, solo cantidades.

## Prueba de restauración

`probar-restauracion` levanta un contenedor PostgreSQL vacío, descifra y restaura el volcado dentro de él, cuenta las filas de cada tabla y las compara con el archivo de conteos. Termina con código `0` y el mensaje `CORRECTO` si coinciden; con `2` y la lista de diferencias si no; con otro código distinto de cero si la contraseña es incorrecta o algo falla. El contenedor se borra siempre al terminar. No toca la base original.

Un respaldo que no se ha probado a restaurar no cuenta como respaldo: conviene correr la prueba cada vez.

## Restaurar de verdad

Restaura el respaldo en otra base, que debe estar **vacía** (por ejemplo un servicio Postgres recién creado). El volcado se descifra dentro del contenedor; no se escribe sin cifrar en el equipo. Los comandos se ejecutan desde `scripts/respaldo` y cada `docker run` va en una sola línea.

En PowerShell:

```powershell
cd scripts\respaldo
$env:RESPALDO_CLAVE = [System.Net.NetworkCredential]::new('', (Read-Host 'Contraseña de cifrado' -AsSecureString)).Password
$env:RESPALDO_DESTINO_URL = [System.Net.NetworkCredential]::new('', (Read-Host 'URL de la base de destino' -AsSecureString)).Password
docker run --rm -e RESPALDO_CLAVE -e RESPALDO_DESTINO_URL -v "${PWD}:/scripts:ro" -v "${PWD}\volcados:/respaldo:ro" postgres:17 sh /scripts/interno.sh restaurar-en asistencia-AAAAMMDD-HHMMSS.dump.enc
Remove-Item Env:RESPALDO_CLAVE, Env:RESPALDO_DESTINO_URL
```

En bash (Git Bash de Windows, Linux o macOS):

```bash
cd scripts/respaldo
read -rs -p 'Contraseña de cifrado: ' RESPALDO_CLAVE && export RESPALDO_CLAVE && echo
read -rs -p 'URL de la base de destino: ' RESPALDO_DESTINO_URL && export RESPALDO_DESTINO_URL && echo
MSYS_NO_PATHCONV=1 docker run --rm -e RESPALDO_CLAVE -e RESPALDO_DESTINO_URL -v "$PWD:/scripts:ro" -v "$PWD/volcados:/respaldo:ro" postgres:17 sh /scripts/interno.sh restaurar-en asistencia-AAAAMMDD-HHMMSS.dump.enc
unset RESPALDO_CLAVE RESPALDO_DESTINO_URL
```

Al terminar muestra las filas por tabla del destino, para compararlas con el archivo `.conteos.txt`. Si el destino ya tiene tablas, no hace nada y avisa. Si el respaldo se guardó en otra carpeta, cambia la ruta que va antes de `:/respaldo:ro`.

## Cuidados

- Los volcados contienen datos personales (documentos, correos, teléfonos). Guárdalos cifrados, fuera del repositorio y en al menos dos lugares (por ejemplo, el equipo y un almacenamiento en la nube).
- Sin la contraseña de cifrado el respaldo no se puede recuperar: guárdala en un gestor de contraseñas, no junto a los archivos.
- `.gitignore` excluye `scripts/respaldo/volcados/`, `*.dump` y `*.dump.enc`.
- Cifrado: AES-256-CBC con clave derivada por PBKDF2 (600 000 iteraciones), formato estándar de `openssl enc`.
