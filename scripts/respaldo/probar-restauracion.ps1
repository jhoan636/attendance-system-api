# Prueba de restauración: descifra el respaldo, lo restaura en un PostgreSQL desechable
# (un contenedor que se borra al terminar) y compara los conteos de filas con los del volcado.
#
#   .\probar-restauracion.ps1 asistencia-20261211-213000.dump.enc
#
# Pide la contraseña de cifrado sin mostrarla (o la toma de $env:RESPALDO_CLAVE si está definida).
# Como hay que volver a teclearla, también sirve para detectar una contraseña mal escrita al
# hacer el respaldo.

param(
    [Parameter(Mandatory = $true)]
    [string]$Archivo
)

$ErrorActionPreference = 'Stop'

$aqui = $PSScriptRoot
$salida = if ($env:RESPALDO_DIR) { $env:RESPALDO_DIR } else { Join-Path $aqui 'volcados' }
$imagen = if ($env:RESPALDO_IMAGEN) { $env:RESPALDO_IMAGEN } else { 'postgres:17' }
$Archivo = Split-Path $Archivo -Leaf
$base = $Archivo -replace '\.dump\.enc$', ''
$conteos = Join-Path $salida "$base.conteos.txt"
$conteosDespues = Join-Path $salida "$base.conteos-despues.txt"
if (-not (Test-Path (Join-Path $salida $Archivo))) { throw "No existe $(Join-Path $salida $Archivo)" }
if (-not (Test-Path $conteos)) { throw "No existe $conteos" }
$salida = (Resolve-Path $salida).Path

$claveDefinida = [bool]$env:RESPALDO_CLAVE
if (-not $claveDefinida) {
    try {
        $seguro = Read-Host -Prompt 'Contraseña de cifrado (no se muestra)' -AsSecureString
    }
    catch {
        throw 'No se pudo leer la contraseña (sin teclado): define $env:RESPALDO_CLAVE.'
    }
    $env:RESPALDO_CLAVE = [System.Net.NetworkCredential]::new('', $seguro).Password
    if (-not $env:RESPALDO_CLAVE) { throw 'La contraseña de cifrado está vacía.' }
}

function Read-Conteos([string]$ruta) {
    @(Get-Content -Path $ruta -Encoding UTF8 | Where-Object { $_ -and -not $_.StartsWith('#') })
}

$contenedor = 'respaldo-prueba-' + [Guid]::NewGuid().ToString('N').Substring(0, 10)
$claveDesechable = 'desechable-' + [Guid]::NewGuid().ToString('N')
$codigo = 1
try {
    Write-Host "1/3 PostgreSQL desechable ($contenedor)"
    docker run -d --name $contenedor -e "POSTGRES_PASSWORD=$claveDesechable" `
        -v "${aqui}:/scripts:ro" -v "${salida}:/respaldo:ro" $imagen | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo crear el contenedor de prueba.' }

    # Dos comprobaciones seguidas: la imagen reinicia el servidor una vez al inicializarse.
    $listo = 0
    for ($i = 0; $i -lt 60 -and $listo -lt 2; $i++) {
        docker exec $contenedor pg_isready -q -h 127.0.0.1 -U postgres | Out-Null
        if ($LASTEXITCODE -eq 0) { $listo++ } else { $listo = 0 }
        if ($listo -lt 2) { Start-Sleep -Seconds 1 }
    }
    if ($listo -lt 2) { throw 'El PostgreSQL de prueba no arrancó.' }

    Write-Host '2/3 Descifrado y restauración'
    $restaurado = @(docker exec -e RESPALDO_CLAVE $contenedor sh /scripts/interno.sh restaurar $Archivo)
    if ($LASTEXITCODE -ne 0) { throw "La restauración falló (código $LASTEXITCODE)." }

    Write-Host '3/3 Comparación de conteos'
    $restaurado | ForEach-Object { Write-Host "  $_" }
    $esperado = Read-Conteos $conteos
    if (($restaurado -join "`n") -eq ($esperado -join "`n")) {
        Write-Host 'CORRECTO: la restauración tiene las mismas filas por tabla que la base al hacer el volcado.'
        $codigo = 0
    }
    elseif ((Test-Path $conteosDespues) -and (($restaurado -join "`n") -eq ((Read-Conteos $conteosDespues) -join "`n"))) {
        Write-Host 'CORRECTO: coincide con el conteo tomado justo después del volcado (hubo actividad durante el volcado).'
        $codigo = 0
    }
    else {
        Write-Host 'DIFERENCIAS (<= esperado, => restaurado):'
        Compare-Object -ReferenceObject $esperado -DifferenceObject $restaurado |
            ForEach-Object { Write-Host "  $($_.SideIndicator) $($_.InputObject)" }
        $codigo = 2
    }
}
finally {
    # El aviso de docker si el contenedor ya no existe no debe ocultar el resultado.
    $ErrorActionPreference = 'SilentlyContinue'
    docker rm -f -v $contenedor 2>&1 | Out-Null
    # La contraseña tecleada aquí no queda definida en la sesión de PowerShell.
    if (-not $claveDefinida) { Remove-Item Env:RESPALDO_CLAVE -ErrorAction SilentlyContinue }
}
exit $codigo
