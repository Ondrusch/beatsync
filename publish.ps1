# Publica uma nova versão do BeatSync (Windows Desktop + Android APK).
# Gera SHA-256 de ambos e cria dist\beatsync-version.json (mesmo padrão do DeskRemote).
#
# Uso:
#   .\publish.ps1                                             -> compila PC + Android e envia tudo
#   .\publish.ps1 -OnlyAndroid -Notes "Ajuste no mobile"      -> compila/envia só Android e preserva notas/versão do Desktop
#   .\publish.ps1 -OnlyDesktop -Notes "Ajuste no PC"          -> compila/envia só Desktop e preserva notas/versão do Android
#   .\publish.ps1 -DesktopNotes "PC..." -AndroidNotes "App.." -> notas separadas no build completo
#   .\publish.ps1 -GitHubRelease                              -> publica binários no GitHub Releases CDN (500 Mb/s!) + manifesto no Coolify
#   .\publish.ps1 -SkipBuild                                  -> não recompila; envia os binários já compilados em dist\
#   .\publish.ps1 -NoUpload                                   -> compila localmente sem enviar ao servidor
param(
  [string]$Server = "https://beatsync.brunodev.com.br/dl",
  [string]$Notes = "",
  [string]$DesktopNotes = "",
  [string]$AndroidNotes = "",
  [string]$GitHubRepo = "Ondrusch/beatsync",
  [switch]$GitHubRelease,
  [switch]$NoUpload,
  [switch]$SkipBuild,
  [switch]$OnlyAndroid,
  [switch]$OnlyDesktop
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$version = Get-Date -Format 'yyyyMMddHHmm'
$vName = Get-Date -Format 'yyyy.MM.dd.HHmm'
$vCode = [long]([DateTimeOffset]::UtcNow.ToUnixTimeSeconds() / 60) - 29000000
$dist = Join-Path $root 'dist'
New-Item -ItemType Directory -Force $dist | Out-Null

Write-Host "=== BeatSync Publish — Versão $vName (code $vCode / PC $version) ===" -ForegroundColor Green

$buildDesktop = (-not $SkipBuild) -and (-not $OnlyAndroid)
$buildAndroid = (-not $SkipBuild) -and (-not $OnlyDesktop)

# 1. Atualiza versão do Desktop em core/version.py (quando for compilar o Desktop)
$verPy = Join-Path $root 'core\version.py'
if ($buildDesktop) {
  [IO.File]::WriteAllText($verPy, "`"`"`"Versão atual do BeatSync Desktop (atualizada por publish.ps1).`"`"`"`n`nAPP_VERSION = `"$version`"`n")
} elseif (Test-Path $verPy) {
  $m = [regex]::Match((Get-Content $verPy -Raw), 'APP_VERSION\s*=\s*"([^"]+)"')
  if ($m.Success) { $version = $m.Groups[1].Value }
}

# 2. Compila BeatSync.exe (Windows Desktop)
$exePath = Join-Path $dist 'BeatSync\BeatSync.exe'
if ($buildDesktop) {
  Write-Host "[1/3] Compilando BeatSync.exe..." -ForegroundColor Cyan
  Stop-Process -Name BeatSync -Force -ErrorAction SilentlyContinue
  Start-Sleep -Milliseconds 300
  Remove-Item (Join-Path $dist 'BeatSync') -Recurse -Force -ErrorAction SilentlyContinue
  pyinstaller --noconfirm (Join-Path $root 'spotdl-gui.spec')
  if ($LASTEXITCODE -ne 0) { throw 'PyInstaller falhou' }
} else {
  Write-Host "[1/3] Pulando build Desktop (usando BeatSync.exe existente)..." -ForegroundColor Yellow
}
if (-not (Test-Path $exePath)) { throw "BeatSync.exe não encontrado em $exePath" }
Copy-Item $exePath (Join-Path $dist 'BeatSync.exe') -Force

# 3. Compila BeatSync-Android.apk (arm64-v8a Debug sem R8)
$apkPath = Join-Path $dist 'BeatSync-Android.apk'
if ($buildAndroid) {
  Write-Host "[2/3] Compilando BeatSync-Android.apk..." -ForegroundColor Cyan
  Push-Location (Join-Path $root 'beatsync-android')
  try {
    .\gradlew.bat --stop | Out-Null
    Remove-Item 'app\build\outputs\apk\debug','app\build\intermediates\packaged_res','app\build\intermediates\merged_res_blame_folder','app\build\intermediates\merged_res','app\build\intermediates\incremental' -Recurse -Force -ErrorAction SilentlyContinue
    .\gradlew.bat assembleDebug --no-daemon --no-configuration-cache "-PvCode=$vCode" "-PvName=$vName"
    if ($LASTEXITCODE -ne 0) { throw 'Gradle falhou' }
  } finally { Pop-Location }
  Copy-Item (Join-Path $root 'beatsync-android\app\build\outputs\apk\debug\app-debug.apk') $apkPath -Force
} else {
  Write-Host "[2/3] Pulando build Android (usando BeatSync-Android.apk existente)..." -ForegroundColor Yellow
}
if (-not (Test-Path $apkPath)) { throw "BeatSync-Android.apk não encontrado em $apkPath" }

# 4. Gera pacote completo BeatSync-Desktop.zip (para primeira instalação no PC) e beatsync-version.json
Write-Host "[3/3] Gerando BeatSync-Desktop.zip e beatsync-version.json com SHA-256..." -ForegroundColor Cyan
$zipPath = Join-Path $dist 'BeatSync-Desktop.zip'
$deskDir = Join-Path $dist 'BeatSync'
if ((-not $OnlyAndroid) -and ($buildDesktop -or (-not (Test-Path $zipPath)))) {
  if (Test-Path $deskDir) {
    Remove-Item $zipPath -Force -ErrorAction SilentlyContinue
    Compress-Archive -Path (Join-Path $deskDir '*') -DestinationPath $zipPath -CompressionLevel Optimal
    Write-Host "  Pacote PC completo gerado: $zipPath ($([math]::Round((Get-Item $zipPath).Length / 1MB, 1)) MB)" -ForegroundColor Green
  }
}
$manifestPath = Join-Path $dist 'beatsync-version.json'
$prevManifest = $null
if (Test-Path $manifestPath) {
  try { $prevManifest = Get-Content $manifestPath -Raw | ConvertFrom-Json } catch {}
} elseif ($Server.Trim().Length -gt 0) {
  try {
    $rawRemote = & curl.exe -s --max-time 8 "$($Server.Trim().TrimEnd('/'))/beatsync-version.json"
    if ($rawRemote -and $rawRemote.Trim().StartsWith('{')) {
      $prevManifest = $rawRemote | ConvertFrom-Json
    }
  } catch {}
}

$exeHash = (Get-FileHash $exePath -Algorithm SHA256).Hash.ToLower()
$apkHash = (Get-FileHash $apkPath -Algorithm SHA256).Hash.ToLower()
$exeSize = (Get-Item $exePath).Length
$apkSize = (Get-Item $apkPath).Length
$zipSize = if (Test-Path $zipPath) { (Get-Item $zipPath).Length } else { 0 }

# Preserva versão/notas/URLs da plataforma que NÃO foi recompilada nesta execução
$prevDesk = if ($prevManifest) { $prevManifest.desktop } else { $null }
$prevAnd  = if ($prevManifest) { if ($prevManifest.android) { $prevManifest.android } else { $prevManifest.app } } else { $null }

$finalDesktopNotes = if ($DesktopNotes.Trim().Length -gt 0) {
  $DesktopNotes.Trim()
} elseif ($buildDesktop -or ($SkipBuild -and -not $OnlyAndroid)) {
  if ($Notes.Trim().Length -gt 0) { $Notes.Trim() } elseif ($prevDesk -and $prevDesk.notes) { [string]$prevDesk.notes } else { "" }
} else {
  if ($prevDesk -and $prevDesk.notes) { [string]$prevDesk.notes } else { "" }
}

$finalAndroidNotes = if ($AndroidNotes.Trim().Length -gt 0) {
  $AndroidNotes.Trim()
} elseif ($buildAndroid -or ($SkipBuild -and -not $OnlyDesktop)) {
  if ($Notes.Trim().Length -gt 0) { $Notes.Trim() } elseif ($prevAnd -and $prevAnd.notes) { [string]$prevAnd.notes } else { "" }
} else {
  if ($prevAnd -and $prevAnd.notes) { [string]$prevAnd.notes } else { "" }
}

if (-not $buildAndroid -and $prevAnd -and $prevAnd.versionCode) {
  $vCode = [long]$prevAnd.versionCode
  if ($prevAnd.versionName) { $vName = [string]$prevAnd.versionName }
  elseif ($prevAnd.version) { $vName = [string]$prevAnd.version }
}

# Upload opcional para GitHub Releases (CDN global 500 Mb/s grátis!)
$ghApkUrl = if ($prevAnd -and $prevAnd.url) { [string]$prevAnd.url } else { "" }
$ghExeUrl = if ($prevDesk -and $prevDesk.url) { [string]$prevDesk.url } else { "" }
$ghZipUrl = if ($prevDesk -and $prevDesk.zipUrl) { [string]$prevDesk.zipUrl } else { "" }

if ($GitHubRelease -and (-not $NoUpload)) {
  $ghTokFile = Join-Path $root 'keys\GITHUB_TOKEN.txt'
  if (-not (Test-Path $ghTokFile)) {
    throw "Crie keys\GITHUB_TOKEN.txt com um Personal Access Token do GitHub (permissão Contents: Read & Write) para publicar no GitHub Releases."
  }
  $ghTok = (Get-Content $ghTokFile -Raw).Trim()
  $tag = "v$vName"
  $ghHeaders = @{
    Authorization = "Bearer $ghTok"
    Accept        = "application/vnd.github+json"
    "User-Agent"  = "BeatSync-Publish"
  }
  Write-Host "[GitHub Releases] Criando release $tag em $GitHubRepo..." -ForegroundColor Cyan
  $relBody = @{
    tag_name   = $tag
    name       = "BeatSync $tag"
    body       = (@($finalDesktopNotes, $finalAndroidNotes) | Where-Object { $_ } | Select-Object -Unique) -join "`n"
    draft      = $false
    prerelease = $false
  } | ConvertTo-Json
  $relResp = Invoke-RestMethod -Method Post -Uri "https://api.github.com/repos/$GitHubRepo/releases" -Headers $ghHeaders -ContentType "application/json" -Body $relBody
  $uploadBase = ($relResp.upload_url -replace '\{\?.*$', '')

  $ghFiles = @()
  if (-not $OnlyAndroid) {
    if (Test-Path $zipPath) { $ghFiles += 'BeatSync-Desktop.zip' }
    $ghFiles += 'BeatSync.exe'
  }
  if (-not $OnlyDesktop) { $ghFiles += 'BeatSync-Android.apk' }

  foreach ($gf in $ghFiles) {
    $fp = Join-Path $dist $gf
    $mb = [math]::Round((Get-Item $fp).Length / 1MB, 1)
    Write-Host "  [GitHub CDN] enviando $gf ($mb MB)..." -ForegroundColor Cyan
    $ghHdrFile = Join-Path $dist '.gh_auth'
    "Authorization: Bearer $ghTok" | Set-Content $ghHdrFile -Encoding ascii -NoNewline
    try {
      $respRaw = & curl.exe -sS -H "@$ghHdrFile" -H "Content-Type: application/octet-stream" -H "Expect:" -T "$fp" "$uploadBase`?name=$gf"
      $assetObj = $respRaw | ConvertFrom-Json
      if (-not $assetObj.browser_download_url) { throw "Falha no upload GitHub de ${gf}: $respRaw" }
      $dlLink = [string]$assetObj.browser_download_url
      if ($gf -eq 'BeatSync-Android.apk') { $ghApkUrl = $dlLink }
      elseif ($gf -eq 'BeatSync.exe') { $ghExeUrl = $dlLink }
      elseif ($gf -eq 'BeatSync-Desktop.zip') { $ghZipUrl = $dlLink }
      Write-Host "  [GitHub CDN] OK: $dlLink" -ForegroundColor Green
    } finally {
      Remove-Item $ghHdrFile -Force -ErrorAction SilentlyContinue
    }
  }
}

$androidInfo = [ordered]@{
  versionCode = $vCode
  versionName = $vName
  version     = $vName
  sha256      = $apkHash
  size        = $apkSize
  file        = if ($ghApkUrl) { $ghApkUrl } else { 'BeatSync-Android.apk' }
  url         = $ghApkUrl
  notes       = $finalAndroidNotes
}
$manifest = [ordered]@{
  updatedAt = (Get-Date -Format 'dd/MM/yyyy HH:mm')
  desktop = [ordered]@{
    version = $version
    sha256  = $exeHash
    size    = $exeSize
    zipSize = $zipSize
    file    = if ($ghExeUrl) { $ghExeUrl } else { 'BeatSync.exe' }
    url     = $ghExeUrl
    zipUrl  = $ghZipUrl
    notes   = $finalDesktopNotes
  }
  android = $androidInfo
  app     = $androidInfo
}
[IO.File]::WriteAllText($manifestPath, ($manifest | ConvertTo-Json -Depth 4))

Write-Host "Manifesto gerado: $manifestPath" -ForegroundColor Green
Write-Host "  Desktop v$version | SHA-256: $exeHash | Notas: $finalDesktopNotes"
Write-Host "  Android v$vName ($vCode) | SHA-256: $apkHash | Notas: $finalAndroidNotes"

# 5. Upload via HTTP PUT no Coolify (se -GitHubRelease foi usado, sobe apenas beatsync-version.json!)
if (-not $NoUpload -and $Server.Trim().Length -gt 0) {
  $srv = $Server.Trim().TrimEnd('/')
  $tokenFile = Join-Path $root 'keys\UPDATE_TOKEN.txt'
  $hdr = Join-Path $dist '.auth'
  try {
    $curlAuth = @()
    if (Test-Path $tokenFile) {
      $tok = (Get-Content $tokenFile -Raw).Trim()
      "Authorization: Bearer $tok" | Set-Content $hdr -Encoding ascii -NoNewline
      $curlAuth = @('-H', "@$hdr")
    }
    $uploadFiles = @()
    if (-not $GitHubRelease) {
      if (-not $OnlyAndroid) {
        if (Test-Path $zipPath) { $uploadFiles += 'BeatSync-Desktop.zip' }
        $uploadFiles += 'BeatSync.exe'
      }
      if (-not $OnlyDesktop) {
        $uploadFiles += 'BeatSync-Android.apk'
      }
    }
    $uploadFiles += 'beatsync-version.json'
    $chunkSize = 20 * 1024 * 1024  # 20 MB por parte (evita HTTP 499 / timeout do proxy em arquivos grandes)
    foreach ($name in $uploadFiles) {
      $fullPath = Join-Path $dist $name
      $fileLen = (Get-Item $fullPath).Length
      $mb = [math]::Round($fileLen / 1MB, 1)
      if ($fileLen -le (25 * 1024 * 1024)) {
        Write-Host "  enviando $name ($mb MB)..." -ForegroundColor Cyan
        $code = & curl.exe -sS -o NUL -w '%{http_code}' -H "Expect:" @curlAuth -T "$fullPath" "$srv/$name"
        if ($code -ne '200' -and $code -ne '201' -and $code -ne '204') {
          throw "Upload de $name falhou (HTTP $code)"
        }
        Write-Host "  enviado: $name (HTTP $code)" -ForegroundColor Green
      } else {
        $totalChunks = [int][math]::Ceiling($fileLen / [double]$chunkSize)
        Write-Host "  enviando $name ($mb MB em $totalChunks partes de 20 MB)..." -ForegroundColor Cyan
        $fs = [IO.File]::OpenRead($fullPath)
        try {
          $buf = New-Object byte[] $chunkSize
          for ($ci = 0; $ci -lt $totalChunks; $ci++) {
            $tmpChunk = Join-Path $dist ".chunk_${ci}.tmp"
            $read = $fs.Read($buf, 0, $chunkSize)
            $outFs = [IO.File]::Create($tmpChunk)
            try { $outFs.Write($buf, 0, $read) } finally { $outFs.Dispose() }
            try {
              $code = & curl.exe -sS -o NUL -w '%{http_code}' -H "Expect:" @curlAuth -T "$tmpChunk" "$srv/$name`?chunk=$ci&total=$totalChunks"
              if ($code -ne '200' -and $code -ne '201' -and $code -ne '204') {
                throw "Upload de $name parte $($ci + 1)/$totalChunks falhou (HTTP $code)"
              }
              Write-Host "    parte $($ci + 1)/$totalChunks OK" -ForegroundColor DarkGreen
            } finally {
              Remove-Item $tmpChunk -Force -ErrorAction SilentlyContinue
            }
          }
        } finally {
          $fs.Dispose()
          Get-ChildItem $dist -Filter '.chunk*.tmp' -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue
        }
        Write-Host "  enviado: $name ($totalChunks partes)" -ForegroundColor Green
      }
    }
  } finally {
    Remove-Item $hdr -ErrorAction SilentlyContinue
  }
}

Write-Host "Pronto! BeatSync PC $version e Android $vName ($vCode) gerados." -ForegroundColor Green
