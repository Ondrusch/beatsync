# Guia de Atualização Automática (OTA) e Publicação — BeatSync

Este documento resume toda a arquitetura de atualizações automáticas (**OTA**) do **BeatSync** (Android + Windows Desktop), o servidor próprio hospedado no **Coolify** e os comandos do script `publish.ps1`.

---

## 1. Endereços e Repositórios

- **Servidor OTA (Coolify):** `https://beatsync.brunodev.com.br`
- **URL padrão embutida nos apps (Android e Desktop):** `https://beatsync.brunodev.com.br/dl`
- **Repositório GitHub do Servidor OTA:** `https://github.com/Ondrusch/beatsync-ota` (branch `main`, pasta local `ota-server/`)
- **Arquivo de Token de Publicação (local no PC):** `keys\UPDATE_TOKEN.txt` *(não subir para Git)*

---

## 2. Como funciona o Servidor OTA (`ota-server/`)

Servidor leve em Go (~15 MB no Docker) rodando na porta interna `8080` com armazenamento persistente em `/data`:

| Rota | Método | Acesso | Função |
|---|---|---|---|
| `/` | `GET` | Público | Página web de downloads (exibe versão, tamanho, SHA-256 e botões do APK/EXE) |
| `/health` | `GET` | Público | Healthcheck JSON (`{"status":"ok","service":"beatsync-ota"}`) |
| `/dl/beatsync-version.json` | `GET` | Público | Manifesto JSON consultado automaticamente pelos apps |
| `/dl/BeatSync-Android.apk` | `GET` | Público | Download do APK Android |
| `/dl/BeatSync.exe` | `GET` | Público | Download do executável Windows |
| `/dl/<arquivo>` | `PUT` | **Bearer Token** | Upload protegido pelo `UPDATE_TOKEN` (gravação atômica `.uploading` → rename) |

### Configuração no Coolify
- **Build Pack:** Docker Compose / Dockerfile (porta interna `8080`, usando `expose: - "8080"` para não conflitar com portas do host).
- **Domains:** `https://beatsync.brunodev.com.br:8080`
- **Environment Variable:** `UPDATE_TOKEN=<sua_chave_secreta>`
- **Persistent Storage:** Destination Path `/data`

---

## 3. Como Publicar Novas Versões (`publish.ps1`)

Antes da primeira publicação, cole o mesmo `UPDATE_TOKEN` configurado no Coolify dentro de `keys\UPDATE_TOKEN.txt`.

Execute no PowerShell, na raiz do projeto `spotdl-gui`:

### Publicação completa (PC + Android com nova versão)
```powershell
.\publish.ps1 -Notes "Descrição das novidades"
```
Atualiza `core\version.py` (`AAAAMMDDhhmm`) e `vCode`/`vName` do Android, compila ambos, calcula SHA-256, gera `dist\beatsync-version.json` e faz upload via `PUT`.

### Enviar sem recompilar (rápido, ~10 segundos)
```powershell
.\publish.ps1 -SkipBuild
```
Usa os binários **já compilados** em `dist\BeatSync\BeatSync.exe` e `dist\BeatSync-Android.apk`, gera o manifesto SHA-256 e envia direto para o servidor.

> **Importante:** para o Android detectar uma **nova atualização OTA**, o `versionCode` precisa ser maior que o instalado. Use `-SkipBuild` apenas para publicar builds recém-compilados com versão nova ou para a primeira publicação. Para novas atualizações reais no celular, use `.\publish.ps1` ou `-OnlyAndroid`.

### Compilar e enviar apenas uma plataforma (notas e versões independentes!)
```powershell
# Somente Android APK (atualiza só a nota/versão do Android e preserva a do Windows)
.\publish.ps1 -OnlyAndroid -Notes "Correção no mobile"

# Somente Windows Desktop EXE + ZIP (atualiza só a nota/versão do Windows e preserva a do Android)
.\publish.ps1 -OnlyDesktop -Notes "Melhoria no PC"

# Build completo com notas diferentes para cada plataforma
.\publish.ps1 -DesktopNotes "Nova aba Biblioteca no PC" -AndroidNotes "Cards dark e progresso OTA"
```

### Apenas compilar localmente (sem upload)
```powershell
.\publish.ps1 -NoUpload
```

### Publicar binários no GitHub Releases (CDN 500 Mb/s grátis!) + Manifesto no Coolify
1. Gere um Personal Access Token no GitHub (**Settings → Developer settings → Fine-grained tokens** com permissão **Contents: Read and write** no repo `Ondrusch/beatsync`).
2. Salve o token em `keys\GITHUB_TOKEN.txt`.
3. Rode:
```powershell
.\publish.ps1 -GitHubRelease -Notes "Novidades da versão"
```
Os arquivos `.zip`, `.exe` e `.apk` sobem direto para a CDN global do GitHub Releases (download em ~2 segundos!) e a página `https://beatsync.brunodev.com.br` aponta automaticamente para os links ultrarrápidos!

---

## 4. Como os Apps Atualizam (Zero Configuração)

Os dois apps já vêm com `https://beatsync.brunodev.com.br/dl` pré-configurado por padrão e **não precisam de token** (o download é público; o token protege somente o `PUT` de publicação).

### Android (`AppUpdater.kt`)
1. Ao abrir o app, faz uma checagem silenciosa em `/dl/beatsync-version.json`.
2. Se `versionCode` remoto > `versionCode` instalado, exibe um **banner de atualização** no topo do app (também disponível em **Configurações → Atualização Automática (OTA)**).
3. Ao clicar em **Atualizar**, baixa o APK em `cache/updates/beatsync-update.apk` com progresso 0–100%, valida o **SHA-256**, pede permissão de fontes desconhecidas (se ainda não tiver) e abre o instalador nativo via `FileProvider`.

### Windows Desktop (`core/updater.py`)
1. Ao abrir o app, faz uma checagem silenciosa após 5 segundos em `/dl/beatsync-version.json`.
2. Se `desktop.version` remoto > `APP_VERSION`, pergunta se deseja atualizar (ou manualmente em **Configurações → Atualização Automática (OTA)**).
3. Baixa `BeatSync.exe.new`, valida o **SHA-256**, renomeia o `BeatSync.exe` em execução para `BeatSync.exe.old`, move o novo para `BeatSync.exe` e reinicia o aplicativo automaticamente.

---

## 5. Mapa dos Arquivos no Projeto

- `publish.ps1` — Script automatizado de build, SHA-256 e upload
- `keys\UPDATE_TOKEN.txt` — Chave Bearer usada pelo `publish.ps1`
- `ota-server\` — Código-fonte Go, `Dockerfile` e `docker-compose.yml` do servidor no Coolify
- `core\version.py` — Versão atual do BeatSync Desktop (`APP_VERSION`)
- `core\updater.py` — Motor de checagem, download, SHA-256 e auto-restart do Desktop
- `beatsync-android\app\src\main\kotlin\com\beatsync\app\data\AppUpdater.kt` — Motor OTA Android
- `beatsync-android\app\src\main\res\xml\file_paths.xml` — Configuração `FileProvider` para instalar APK

---

## 6. Solução Rápida de Problemas

- **HTTP 401 no `publish.ps1`:** o texto em `keys\UPDATE_TOKEN.txt` não bate com a variável `UPDATE_TOKEN` no Coolify (verifique espaços ou quebras de linha extras).
- **HTTP 403 no `publish.ps1`:** a variável `UPDATE_TOKEN` não está definida no Coolify.
- **Erro de porta `8080` já alocada no Coolify:** garanta que `ota-server/docker-compose.yml` use `expose: - "8080"` e nunca `ports: - "8080:8080"`.
- **Android não detecta atualização nova:** verifique se o build foi compilado com `-PvCode` maior que o instalado (usando `.\publish.ps1` ou `.\publish.ps1 -OnlyAndroid`).

---

## 7. Como Criar o App no Spotify Developer (`Client ID` e `Client Secret`)

O BeatSync já busca no Spotify automaticamente pelo **Proxy Seguro** do seu servidor (`beatsync-ota`) assim que você configurar `SPOTIFY_CLIENT_ID` e `SPOTIFY_CLIENT_SECRET` no Coolify — e qualquer usuário também pode colocar suas próprias chaves personalizadas em **Configurações → API Oficial do Spotify**.

### Passo a passo (grátis, leva 1 minuto):
1. Acesse **https://developer.spotify.com/dashboard** e faça login com qualquer conta do Spotify (gratuita ou Premium).
2. Clique no botão azul/verde **Create app**.
3. Preencha os campos:
   - **App name:** `BeatSync`
   - **App description:** `Busca de catálogo musical`
   - **Redirect URIs:** `http://127.0.0.1:8888/callback` *(clique em **Add**)*
   - Em **Which API/SDKs are you planning to use?**, marque **Web API**.
4. Marque a caixa de termos e clique em **Save**.
5. Na página do app criado, clique em **Settings** (canto superior direito).
6. Copie o **Client ID** e clique em **View client secret** para copiar o **Client Secret**.

### Onde colar as chaves:
- **No servidor Coolify (`beatsync-ota`) — libera Spotify para todos os usuários sem expor a chave:**
  - Em **Environment Variables**, adicione `SPOTIFY_CLIENT_ID` e `SPOTIFY_CLIENT_SECRET` e clique em **Redeploy**.
  - Confirme em `https://beatsync.brunodev.com.br/api/spotify/status` (deve retornar `{"enabled":true,"cacheMinutes":10}`).
- **No app BeatSync (Android ou Desktop) — credencial personalizada (opcional):**
  - Vá em **Configurações → API Oficial do Spotify**, ative o switch, cole `Client ID` e `Client Secret` e clique em **Testar e Salvar**.

