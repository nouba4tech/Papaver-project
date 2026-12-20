# Prepare le MySQL reduit livre dans l'installateur (serveur seul, environ 60 Mo).
#   -Destination  dossier a remplir (ex. input\mysql)
#   -Source       dossier d'un MySQL 8.4 deja present ; sinon telechargement officiel
param(
    [Parameter(Mandatory)] [string] $Destination,
    [string] $Source = ""
)
$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
$version = "8.4.9"

if (-not $Source) {
    $tmp = Join-Path ([IO.Path]::GetTempPath()) "papaver-mysql-$version"
    New-Item -ItemType Directory -Force $tmp | Out-Null
    $zip = Join-Path $tmp "mysql.zip"
    $name = "mysql-$version-winx64"
    # MySQL deplace les anciennes versions de "Downloads" vers "archives"
    try { Invoke-WebRequest -UseBasicParsing "https://cdn.mysql.com/archives/mysql-8.4/$name.zip" -OutFile $zip }
    catch { Invoke-WebRequest -UseBasicParsing "https://cdn.mysql.com/Downloads/MySQL-8.4/$name.zip" -OutFile $zip }
    Expand-Archive $zip -DestinationPath $tmp -Force
    $Source = Join-Path $tmp $name
}

# Seul un serveur signe par Oracle est livre aux clients
$exe = Join-Path $Source "bin\mysqld.exe"
$sig = Get-AuthenticodeSignature $exe
if ($sig.Status -ne "Valid" -or $sig.SignerCertificate.Subject -notmatch 'O="?Oracle America') {
    throw "Signature Oracle absente ou invalide : $exe ($($sig.Status))"
}
if ((Get-Item $exe).VersionInfo.ProductVersion -notlike "8.4.*") { throw "MySQL 8.4 attendu : $exe" }

New-Item -ItemType Directory -Force "$Destination\bin", "$Destination\share\english" | Out-Null
foreach ($f in "mysqld.exe", "libcrypto-3-x64.dll", "libssl-3-x64.dll", "libprotobuf-lite.dll", "abseil_dll.dll") {
    Copy-Item (Join-Path $Source "bin\$f") "$Destination\bin\"
}
Copy-Item (Join-Path $Source "share\english\errmsg.sys") "$Destination\share\english\"
Copy-Item (Join-Path $Source "share\charsets") "$Destination\share\" -Recurse -Force
Copy-Item (Join-Path $Source "LICENSE") "$Destination\LICENSE.txt"

# Bibliotheques Visual C++ fournies avec le JDK : un PC neuf ne les a pas toujours
$java = if ($env:JAVA_HOME) { "$env:JAVA_HOME\bin" } else { Split-Path (Get-Command jpackage.exe).Source }
foreach ($f in "vcruntime140.dll", "vcruntime140_1.dll", "msvcp140.dll") {
    Copy-Item "$java\$f" "$Destination\bin\"
}

@"
MySQL Community Server (GPL v2), copyright Oracle, non modifie.
Programme distinct de Papaver-Pharma. Licence complete : LICENSE.txt.
Code source de cette version : https://downloads.mysql.com/archives/community/
(choisir la version indiquee par bin\mysqld.exe --version, puis "Source Code").
L'editeur de Papaver-Pharma fournit aussi ce code source sur simple demande.
"@ | Out-File "$Destination\LISEZ-MOI.txt" -Encoding utf8

$mb = [math]::Round((Get-ChildItem $Destination -Recurse | Measure-Object Length -Sum).Sum / 1MB)
Write-Host "MySQL prepare dans $Destination ($mb Mo)"
