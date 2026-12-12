# Respaldo cifrado de la base de datos. Solo necesita Docker Desktop.
#
#   .\respaldar.ps1
#
# Pide la URL de conexión y la contraseña de cifrado (dos veces) sin mostrarlas. Para usarlo
# sin teclado (tarea programada), define $env:RESPALDO_DATABASE_URL y $env:RESPALDO_CLAVE.
#
# Deja en la carpeta de salida: <nombre>.dump.enc, <nombre>.dump.enc.sha256 y <nombre>.conteos.txt

$ErrorActionPreference = 'Stop'

# Lee un valor sin mostrarlo en pantalla.
function Read-Secreto([string]$Mensaje) {
    try {
        $seguro = Read-Host -Prompt $Mensaje -AsSecureString
    }
    catch {
        throw 'No se pudo leer el valor (sin teclado): define la variable de entorno correspondiente.'
    }
    return [System.Net.NetworkCredential]::new('', $seguro).Password
}

$urlDefinida = [bool]$env:RESPALDO_DATABASE_URL
$claveDefinida = [bool]$env:RESPALDO_CLAVE
try {
    if (-not $urlDefinida) {
        $env:RESPALDO_DATABASE_URL = Read-Secreto 'URL de conexión (postgresql://usuario:clave@host:puerto/base, no se muestra)'
        if (-not $env:RESPALDO_DATABASE_URL) { throw 'La URL de conexión está vacía.' }
    }
    if (-not $claveDefinida) {
        $clave = Read-Secreto 'Contraseña de cifrado (no se muestra)'
        $repetida = Read-Secreto 'Repite la contraseña de cifrado'
        if (-not $clave) { throw 'La contraseña de cifrado está vacía.' }
        if ($clave -cne $repetida) { throw 'Las dos contraseñas no coinciden. No se hizo el respaldo.' }
        $env:RESPALDO_CLAVE = $clave
        $clave = $null
        $repetida = $null
    }

    $aqui = $PSScriptRoot
    $salida = if ($env:RESPALDO_DIR) { $env:RESPALDO_DIR } else { Join-Path $aqui 'volcados' }
    $imagen = if ($env:RESPALDO_IMAGEN) { $env:RESPALDO_IMAGEN } else { 'postgres:17' }
    $nombre = 'asistencia-' + (Get-Date).ToUniversalTime().ToString('yyyyMMdd-HHmmss')
    New-Item -ItemType Directory -Force -Path $salida | Out-Null
    $salida = (Resolve-Path $salida).Path

    # -e VARIABLE (sin valor) pasa la variable al contenedor sin mostrarla en la línea de comandos.
    docker run --rm `
        --add-host=host.docker.internal:host-gateway `
        -e RESPALDO_DATABASE_URL -e RESPALDO_CLAVE `
        -v "${aqui}:/scripts:ro" -v "${salida}:/respaldo" `
        $imagen sh /scripts/interno.sh volcar $nombre
    if ($LASTEXITCODE -ne 0) {
        throw "El respaldo falló (código $LASTEXITCODE)."
    }

    Write-Host "Carpeta: $salida"
    Write-Host "Siguiente paso: .\probar-restauracion.ps1 $nombre.dump.enc   (vuelve a pedir la contraseña)"
}
finally {
    # Lo que se tecleó aquí no queda definido en la sesión de PowerShell.
    if (-not $urlDefinida) { Remove-Item Env:RESPALDO_DATABASE_URL -ErrorAction SilentlyContinue }
    if (-not $claveDefinida) { Remove-Item Env:RESPALDO_CLAVE -ErrorAction SilentlyContinue }
}
