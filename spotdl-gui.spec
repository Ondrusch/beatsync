# -*- mode: python ; coding: utf-8 -*-
import shutil
from pathlib import Path
from PyInstaller.utils.hooks import collect_all, collect_data_files

datas = [("assets/app.ico", "assets")]
for asset_file in ("assets/logo.png", "assets/logo_dark.png"):
    if Path(asset_file).is_file():
        datas.append((asset_file, "assets"))
binaries = []

# Embutir FFmpeg e Deno na pasta bin/ do pacote portátil (zero dependência externa)
def _find_binary(name: str, spotdl_getter=None):
    cand = None
    if spotdl_getter is not None:
        try:
            cand = spotdl_getter()
        except Exception:
            cand = None
    if not cand:
        cand = shutil.which(name)
    if cand:
        p = Path(cand).resolve()
        if p.is_file():
            return p
    return None

try:
    from spotdl.utils.ffmpeg import get_ffmpeg_path
except Exception:
    get_ffmpeg_path = None

try:
    from spotdl.utils.deno import get_deno_path
except Exception:
    get_deno_path = None

ffmpeg_bin = _find_binary("ffmpeg", get_ffmpeg_path)
if ffmpeg_bin:
    binaries.append((str(ffmpeg_bin), "bin"))
    print(f"[spec] Embutindo FFmpeg: {ffmpeg_bin}")
else:
    print("[spec] AVISO: FFmpeg nao encontrado — o app baixara automaticamente na primeira execucao.")

deno_bin = _find_binary("deno", get_deno_path)
if deno_bin:
    binaries.append((str(deno_bin), "bin"))
    print(f"[spec] Embutindo Deno: {deno_bin}")
else:
    print("[spec] AVISO: Deno nao encontrado — o app baixara automaticamente na primeira execucao.")

hiddenimports = [
    "gui_settings",
    "core",
    "core.utils",
    "core.media_tools",
    "core.tooltip",
    "core.cover_cache",
    "core.beatsync_ytdl",
    "core.spotify_api",
    "core.ui_icons",
    "core.web_browser",
    "core.wifi_sync",
    "core.yt_downloader",
    "windnd",
    "PIL",
    "PIL._imaging",
    "spotdl",
    "spotdl.download.downloader",
    "spotdl.providers.audio.youtube",
    "spotdl.providers.audio.youtube_music",
    "spotdl.providers.audio.base",
    "spotdl.utils.formatter",
    "spotdl.utils.ffmpeg",
    "pykakasi",
    "pykakasi.kakasi",
    "yt_dlp",
    "mutagen",
    "mutagen.id3",
    "mutagen.mp4",
    "mutagen.flac",
    "syncedlyrics",
    "rapidfuzz",
    "spotipy",
    "spotipyfree",
    "ytmusicapi",
    "ytmusicapi.ytmusic",
    "ytmusicapi.parsers.i18n",
]

# Pacotes com arquivos de dados obrigatórios em runtime
for package in (
    "customtkinter",
    "pykakasi",
    "yt_dlp",
    "yt_dlp_ejs",
    "ytmusicapi",
    "syncedlyrics",
    "spotdl",
    "spotapi",
    "curl_cffi",
    "webview",
):
    tmp = collect_all(package)
    datas += tmp[0]
    binaries += tmp[1]
    hiddenimports += tmp[2]

# Dados extras que o PyInstaller costuma omitir
datas += collect_data_files("pykakasi", include_py_files=False)
datas += collect_data_files("ytmusicapi", include_py_files=False)

a = Analysis(
    ["app.py"],
    pathex=[],
    binaries=binaries,
    datas=datas,
    hiddenimports=hiddenimports,
    hookspath=[],
    hooksconfig={},
    runtime_hooks=[],
    excludes=[],
    noarchive=False,
    optimize=0,
)
pyz = PYZ(a.pure)

exe = EXE(
    pyz,
    a.scripts,
    [],
    exclude_binaries=True,
    name="BeatSync",
    icon="assets/app.ico",
    debug=False,
    bootloader_ignore_signals=False,
    strip=False,
    upx=False,
    console=False,
    disable_windowed_traceback=False,
    argv_emulation=False,
    target_arch=None,
    codesign_identity=None,
    entitlements_file=None,
)

coll = COLLECT(
    exe,
    a.binaries,
    a.datas,
    strip=False,
    upx=False,
    upx_exclude=[],
    name="BeatSync",
)
