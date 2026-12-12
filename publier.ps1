# Publie une mise a jour : compile l'APK et l'envoie sur Firebase App Distribution (prive).
# Usage :  .\publier.ps1 0.3.0 "Ce qui change"
param(
    [Parameter(Mandatory)][ValidatePattern('^\d+\.\d+\.\d+$')][string]$Version,
    [string]$Notes = "Nouvelle version de Murmure."
)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

# Sans relais TURN, les appels en 4G/5G ne passent souvent pas.
foreach ($cle in 'turn.host', 'turn.user', 'turn.password') {
    if (-not (Select-String -Path local.properties -Pattern "^\s*$([regex]::Escape($cle))\s*=\s*\S" -Quiet)) {
        throw "$cle manque dans local.properties : rien n'a ete publie."
    }
}

# Numero interne calcule depuis la version, pour que les deux correspondent :
# 0.13.0 -> 1300, 0.13.1 -> 1301, 1.2.3 -> 10203. Android exige qu'il augmente.
$v = [version]$Version
if ($v.Minor -gt 99 -or $v.Build -gt 99) { throw "Version invalide : chaque nombre doit rester sous 100." }
$code = $v.Major * 10000 + $v.Minor * 100 + $v.Build
$file = 'app/build.gradle.kts'
$original = Get-Content $file -Raw
if ($original -notmatch "versionName = `"$([regex]::Escape($Version))`"") {
    $actuel = [int][regex]::Match($original, 'versionCode = (\d+)').Groups[1].Value
    if ($code -le $actuel) { throw "La version $Version ($code) doit etre superieure a l'actuelle ($actuel)." }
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
    --app $appId --groups amis --release-notes $Notes | Tee-Object -Variable sortie
if ($LASTEXITCODE -ne 0) { throw "L'envoi a Firebase a echoue (voir le message ci-dessus : connexion Firebase, ou groupe 'amis' inexistant)." }

# Annonce la version aux telephones (Remote Config) : c'est ce qui affiche l'icone de mise a jour.
# Attention : remplace toute la configuration Remote Config du projet (rien d'autre ne l'utilise).
$url = [regex]::Match(($sortie -join "`n"), 'https://appdistribution\.firebase\.google\.com/testerapps/[\w:./-]+').Value
if (-not $url) { throw "APK envoye, mais lien de telechargement introuvable : l'icone de mise a jour n'apparaitra pas." }
$dir = 'build/annonce'
New-Item -ItemType Directory -Force $dir | Out-Null
@{ parameters = @{
    latest_version_code = @{ defaultValue = @{ value = "$code" }; valueType = 'NUMBER' }
    update_url = @{ defaultValue = @{ value = $url }; valueType = 'STRING' }
} } | ConvertTo-Json -Depth 5 | Set-Content "$dir/remoteconfig.json" -Encoding ascii
# Chemin absolu : firebase-tools le lit depuis le dossier courant, pas celui de la config.
@{ remoteconfig = @{ template = (Resolve-Path "$dir/remoteconfig.json").Path } } | ConvertTo-Json | Set-Content "$dir/firebase.json" -Encoding ascii
$project = (Get-Content .firebaserc -Raw | ConvertFrom-Json).projects.default
npx -y firebase-tools deploy --only remoteconfig --config "$dir/firebase.json" --project $project
if ($LASTEXITCODE -ne 0) { throw "APK envoye, mais l'annonce de la version a echoue : l'icone de mise a jour n'apparaitra pas." }
Write-Host "Publie. L'icone de mise a jour apparaitra dans l'app."
