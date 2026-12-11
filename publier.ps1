# Publie une mise a jour : compile l'APK et l'envoie sur Firebase App Distribution (prive).
# Usage :  .\publier.ps1 0.3.0 "Ce qui change"
param(
    [Parameter(Mandatory)][ValidatePattern('^\d+\.\d+\.\d+$')][string]$Version,
    [string]$Notes = "Nouvelle version de Murmure."
)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

# Numero de version : Android exige que versionCode augmente.
$file = 'app/build.gradle.kts'
$original = Get-Content $file -Raw
if ($original -notmatch "versionName = `"$([regex]::Escape($Version))`"") {
    $code = [int][regex]::Match($original, 'versionCode = (\d+)').Groups[1].Value + 1
    $updated = $original -replace 'versionCode = \d+', "versionCode = $code" `
        -replace 'versionName = "[^"]*"', "versionName = `"$Version`""
    Set-Content $file $updated -NoNewline
}

& .\.tools\gradle-8.11.1\bin\gradle.bat assembleRelease
if ($LASTEXITCODE -ne 0) {
    Set-Content $file $original -NoNewline
    throw "La compilation a echoue, rien n'a ete publie."
}

$appId = (Get-Content app/google-services.json -Raw | ConvertFrom-Json).client[0].client_info.mobilesdk_app_id
npx -y firebase-tools appdistribution:distribute "app/build/outputs/apk/release/Murmure-$Version.apk" `
    --app $appId --groups amis --release-notes $Notes
if ($LASTEXITCODE -ne 0) { throw "L'envoi a Firebase a echoue (voir le message ci-dessus : connexion Firebase, ou groupe 'amis' inexistant)." }
Write-Host "Publie. Les telephones proposeront la mise a jour a la prochaine ouverture."
