#!/usr/bin/env python3
"""
Interface gráfica para spotDL — download de músicas e playlists do Spotify.
"""

from __future__ import annotations

import asyncio
import io
import json
import os
import queue
import re
import shutil
import subprocess
import sys
import threading
import time
import tkinter as tk
from collections import OrderedDict
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from tkinter import filedialog, messagebox
from typing import Any, Dict, List, Optional, Tuple

import customtkinter as ctk
import requests
from PIL import Image, ImageTk

from core.beatsync_ytdl import CatalogItem, CatalogSearchResult, LOGGER, NATIVE_YTDL, extract_video_id_from_url
from core.deezer_api import DEEZER_API, OFFICIAL_DEEZER_PLAYLISTS, fetch_deezer_songs, is_deezer_url
from core.spotify_api import OFFICIAL_SPOTIFY_PLAYLISTS, OFFICIAL_YTM_PLAYLISTS, SPOTIFY_API
from core.ui_icons import ui_icon
from core.updater import DesktopRelease, check_desktop_update, download_and_apply_desktop_update
from core.version import APP_VERSION
from core.web_browser import launch_explore_browser_subprocess, run_explore_browser_process
from core.wifi_sync import (
    SyncDiff,
    compute_sync_diff,
    discover_phone_on_lan,
    fetch_phone_info,
    fetch_phone_tracks,
    pull_tracks_from_phone,
    push_tracks_to_phone,
    scan_pc_library,
    sync_config_and_playlists_with_phone,
)
from core.cover_cache import CoverDiskCache, round_corners
from core.media_tools import (
    export_to_usb_pioneer,
    find_existing_song_file,
    fix_folder_metadata,
    list_removable_drives,
    optimize_cover_for_pioneer,
)
from core.tooltip import add_tooltip
from core.yt_downloader import (
    download_song_turbo_or_none,
    download_youtube_song,
    fetch_youtube_songs,
    is_youtube_song,
    is_youtube_url,
    search_ytmusic_songs,
)
from core.utils import (
    check_deno_available,
    check_ffmpeg_available,
    decode_drop_path,
    estimate_songs_size_mb,
    format_duration,
    format_eta,
    format_size_mb,
    format_total_duration,
    get_package_version,
    get_resource_path,
    open_file_default,
    open_url_safe,
    play_completion_sound,
    resolve_ffmpeg_executable,
    reveal_in_explorer,
    setup_bundled_bins,
    standardize_title,
)
from gui_settings import (
    APP_DATA_DIR,
    HISTORY_FILE,
    PRESETS,
    SETTINGS_FILE,
    SYNC_FILE,
    append_history,
    clear_history,
    delete_history_item,
    delete_saved_playlist,
    export_beatsync_backup_json,
    import_beatsync_backup_json,
    load_history,
    load_saved_playlists,
    load_settings,
    normalize_query,
    save_playlist_favorite,
    save_settings,
)
from spotdl import Spotdl
from spotdl.download.progress_handler import ProgressHandler, SongTracker
from spotdl.types.song import Song
from spotdl.utils.config import DEFAULT_CONFIG, DOWNLOADER_OPTIONS
from spotdl.utils.deno import download_deno
from spotdl.utils.ffmpeg import download_ffmpeg
from spotdl.utils.search import get_simple_songs

try:
    import windnd

    HAS_WINDND = True
except ImportError:
    HAS_WINDND = False

APP_TITLE = "BeatSync — Downloader & Sync de Playlists"
DEFAULT_OUTPUT = str(Path.home() / "Music")
SEARCH_SOURCES = ["Auto (Spotify / YT)", "YT Music (vários)"]
AUDIO_PROVIDER_PRESETS: Dict[str, List[str]] = {
    "YT Music + YouTube (recomendado)": ["youtube-music", "youtube"],
    "Apenas YouTube Music": ["youtube-music"],
    "YT Music + YouTube + SoundCloud": ["youtube-music", "youtube", "soundcloud"],
}
ALBUM_TYPE_OPTIONS: Dict[str, Optional[str]] = {
    "Todos": None,
    "Apenas Álbuns": "album",
    "Apenas Singles": "single",
    "Compilações": "compilation",
}
COOKIES_BROWSERS: Dict[str, Optional[str]] = {
    "Nenhum (usar cookies.txt)": None,
    "Chrome": "chrome",
    "Edge": "edge",
    "Firefox": "firefox",
}
TITLE_CASE_MODES = ["Modo Título", "CAIXA ALTA", "Original"]
FORMATS = ["mp3", "flac", "ogg", "opus", "m4a", "wav"]
BITRATES = [
    "128k", "auto", "disable", "64k", "96k", "112k",
    "160k", "192k", "224k", "256k", "320k",
]
OVERWRITE_MODES = ["skip", "metadata", "force"]
THEMES = ["dark", "light", "system"]
DOWNLOAD_MODES = [
    "Ordem da playlist (Pioneer / Sequencial)",
    "Mais rápido (Downloads simultâneos)",
]
NAME_FORMATS = [
    "Música - Artista",
    "Artista - Música",
    "Apenas Música",
]
FOLDER_LAYOUTS = [
    "Mesma pasta (todas juntas)",
    "Pasta por playlist",
    "Pasta por artista",
    "Pasta por álbum",
]
SORT_MODES = [
    "Ordem original",
    "A → Z",
    "Artista",
    "Duração",
    "Novas primeiro",
]
LEGACY_LAYOUT_MAPPING: Dict[str, str] = {
    "Mesma pasta (padrão)": "Mesma pasta (todas juntas)",
    "Mesma pasta (todas juntas)": "Mesma pasta (todas juntas)",
    "Pasta por playlist": "Pasta por playlist",
    "Playlist numerada": "Pasta por playlist",
    "Pasta por artista": "Pasta por artista",
    "Pasta por álbum": "Pasta por álbum",
    "Artista e álbum": "Pasta por álbum",
}

COVER_SIZE = (44, 44)
HERO_COVER_SIZE = (56, 56)
MAX_COVER_CACHE = 200

# Paleta Spotify Desktop (Light, Dark)
SPOTIFY_GREEN = "#1DB954"
SPOTIFY_GREEN_HOVER = "#1ED760"
ERROR_RED = "#E74C3C"
WARN_ORANGE = "#E67E22"

BG_SIDEBAR = ("#EAECEF", "#0A0A0C")
BG_MAIN = ("#F5F6F8", "#121212")
BG_CARD = ("#FFFFFF", "#181818")
BG_CARD_ALT = ("#EEF1F5", "#202024")
BG_ROW = ("#F8F9FB", "#1C1C1F")
BG_ROW_HOVER = ("#E9EEF4", "#28282D")
BG_PLAYER = ("#E4E7EC", "#161618")
BG_NAV_ACTIVE = ("#D9F2E2", "#1A3324")
BG_NAV_HOVER = ("#DFE4EA", "#1D1D21")
BORDER_SUBTLE = ("#D8DDE4", "#28282C")
TEXT_PRIMARY = ("#16181D", "#F5F5F7")
TEXT_MUTED = ("#5C6470", "#A7A7A7")
CARD_RADIUS = 12


class SpotdlGUI(ctk.CTk):
    def __init__(self) -> None:
        super().__init__()
        setup_bundled_bins()
        LOGGER.log("SISTEMA", "BeatSync Desktop iniciado (Motor Nativo BeatSyncYtdl pronto).")

        self._spotdl: Optional[Spotdl] = None
        self._spotdl_lock = threading.Lock()
        self._progress_queue: queue.Queue = queue.Queue()
        self._download_thread: Optional[threading.Thread] = None
        self._cancel_event = threading.Event()
        self._is_downloading = False
        self._is_closing = False

        self._song_rows: Dict[str, Dict[str, Any]] = {}
        self._url_to_row_ids: Dict[str, List[str]] = {}
        self._song_progress: Dict[str, int] = {}
        self._resolved_songs: List[Song] = []
        self._active_download_songs: List[Song] = []
        self._failed_songs: List[Song] = []
        self._download_start_ts: float = 0.0

        self._pending_download = False
        self._pending_sync_only_new = False
        self._playlist_queue: List[str] = []
        self._running_queue = False
        self._last_clipboard_seen = ""
        self._current_page = "Download"
        self._pages: Dict[str, ctk.CTkFrame] = {}
        self._page_built: Dict[str, bool] = {}
        self._history_dirty = False
        self._sync_dirty = False
        self._queue_dirty = False
        self._nav_buttons: Dict[str, ctk.CTkButton] = {}
        self._nav_bars: Dict[str, ctk.CTkFrame] = {}

        self._populate_batch: List[Song] = []
        self._populate_index = 0
        self._populate_after_id: Optional[str] = None
        self._poll_after_id: Optional[str] = None
        self._filter_after_id: Optional[str] = None
        self._hist_filter_after_id: Optional[str] = None
        self._explore_proc: Optional[subprocess.Popen] = None
        self._explore_ipc_path: Optional[Path] = None
        self._explore_last_ts: float = 0.0
        self._catalog_result: Optional[CatalogSearchResult] = None
        self._catalog_detail_item: Optional[CatalogItem] = None
        self._catalog_detail_url: Optional[str] = None
        self._catalog_detail_songs: List[Any] = []
        self._catalog_filter = tk.StringVar(value="Tudo")
        self._catalog_source = tk.StringVar(value="YouTube Music")
        self._catalog_query = tk.StringVar(value="")
        self._catalog_img_refs: List[ctk.CTkImage] = []
        self._toast_frame: Optional[ctk.CTkFrame] = None
        self._toast_after_id: Optional[str] = None
        self._search_collapsed = False
        self._existing_check_gen = 0
        self._existing_check_done = True

        self._cover_executor = ThreadPoolExecutor(max_workers=4, thread_name_prefix="cover")
        self._http_session = requests.Session()
        self._disk_cover_cache = CoverDiskCache()
        self._cover_cache: OrderedDict[str, ctk.CTkImage] = OrderedDict()
        self._cover_pending: Dict[str, List[str]] = {}
        self._hero_cover_url: Optional[str] = None
        self._history_items: List[Dict[str, Any]] = []
        self._saved_playlists: List[Dict[str, Any]] = []

        saved = load_settings()
        self._output_dir = tk.StringVar(value=saved.get("output_dir", DEFAULT_OUTPUT))
        self._format = tk.StringVar(value=saved.get("format", "mp3"))
        self._bitrate = tk.StringVar(value=saved.get("bitrate", "128k"))
        self._threads = tk.IntVar(value=max(1, min(12, int(saved.get("threads", 4)))))
        self._overwrite = tk.StringVar(value=saved.get("overwrite", "skip"))
        self._download_mode = tk.StringVar(
            value=saved.get("download_mode", "Ordem da playlist (Pioneer / Sequencial)")
        )
        self._name_format = tk.StringVar(value=saved.get("name_format", "Música - Artista"))
        self._title_case = tk.StringVar(value=saved.get("title_case", "Modo Título"))
        self._playlist_numbering = tk.BooleanVar(value=bool(saved.get("playlist_numbering", True)))
        self._restrict_filenames = tk.BooleanVar(value=bool(saved.get("restrict_filenames", False)))
        self._pioneer_cover = tk.BooleanVar(value=bool(saved.get("pioneer_cover", False)))
        self._embed_cover = tk.BooleanVar(value=bool(saved.get("embed_cover", True)))
        self._normalize_volume = tk.BooleanVar(value=bool(saved.get("normalize_volume", False)))
        self._generate_lrc = tk.BooleanVar(value=bool(saved.get("generate_lrc", False)))
        self._sponsor_block = tk.BooleanVar(value=bool(saved.get("sponsor_block", False)))
        self._skip_explicit = tk.BooleanVar(value=bool(saved.get("skip_explicit", False)))
        self._use_archive = tk.BooleanVar(value=bool(saved.get("use_archive", False)))
        self._clean_yt_titles = tk.BooleanVar(value=bool(saved.get("clean_yt_titles", True)))
        self._use_turbo_engine = tk.BooleanVar(value=bool(saved.get("use_turbo_engine", True)))
        self._spotify_api_enabled = tk.BooleanVar(value=bool(saved.get("spotify_api_enabled", False)))
        self._spotify_client_id = tk.StringVar(value=saved.get("spotify_client_id", ""))
        self._spotify_client_secret = tk.StringVar(value=saved.get("spotify_client_secret", ""))
        default_ota_url = "https://beatsync.brunodev.com.br/dl"
        self._update_server_url = tk.StringVar(
            value=(saved.get("update_server_url") or default_ota_url).strip() or default_ota_url
        )
        self._update_auth_token = tk.StringVar(value=saved.get("update_auth_token", ""))
        self._available_desktop_update: Optional[DesktopRelease] = None
        self._update_busy = False
        self._ota_status_label: Optional[ctk.CTkLabel] = None
        self._ota_install_btn: Optional[ctk.CTkButton] = None
        self._cookies_browser = tk.StringVar(
            value=saved.get("cookies_browser", "Nenhum (usar cookies.txt)")
        )
        self._audio_provider_preset = tk.StringVar(
            value=saved.get("audio_provider_preset", "YT Music + YouTube (recomendado)")
        )
        self._album_type_label = tk.StringVar(value=saved.get("album_type_label", "Todos"))
        self._search_source = tk.StringVar(value="Auto (Spotify / YT)")
        self._sound_on_finish = tk.BooleanVar(value=bool(saved.get("sound_on_finish", True)))
        self._open_folder_on_finish = tk.BooleanVar(value=bool(saved.get("open_folder_on_finish", False)))
        self._sleep_on_finish = tk.BooleanVar(value=bool(saved.get("sleep_on_finish", False)))
        self._clipboard_watch = tk.BooleanVar(value=bool(saved.get("clipboard_watch", True)))
        self._sort_mode = tk.StringVar(value="Ordem original")
        self._status_filter = "all"  # "all" | "new" | "error"
        self._history_filter = tk.StringVar(value="")

        raw_layout = saved.get("output_layout", "Mesma pasta (todas juntas)")
        mapped_layout = LEGACY_LAYOUT_MAPPING.get(raw_layout, "Mesma pasta (todas juntas)")
        self._output_layout = tk.StringVar(value=mapped_layout)
        self._cookie_file = tk.StringVar(value=saved.get("cookie_file", ""))
        self._appearance = tk.StringVar(value=saved.get("appearance", "dark"))
        self._filter_text = tk.StringVar(value="")
        self._show_log = tk.BooleanVar(value=False)

        ctk.set_appearance_mode(self._appearance.get())
        ctk.set_default_color_theme("green")

        self.title(APP_TITLE)
        self.geometry("1120x800")
        self.minsize(960, 660)
        self.configure(fg_color=BG_MAIN)
        self._apply_window_icon()

        self._build_ui()
        self._setup_shortcuts()
        self._setup_drag_drop()
        self._poll_progress()
        self.bind("<FocusIn>", self._on_window_focus)
        self.after(250, self._apply_window_icon)
        self.after(200, self._warmup_spotdl_async)
        self.after(500, self._check_dependencies_on_startup)
        if self._update_server_url.get().strip():
            self.after(5000, lambda: self._check_desktop_update(silent=True))
        self.protocol("WM_DELETE_WINDOW", self._on_close)

    def _warmup_spotdl_async(self) -> None:
        if self._is_closing or self._spotdl is not None:
            return
        threading.Thread(
            target=lambda: self._ensure_spotdl(show_error=False, update_status=False),
            daemon=True,
            name="spotdl-warmup",
        ).start()

    def _show_toast(self, message: str, tone: str = "ok", duration_ms: int = 2600) -> None:
        """Exibe notificação flutuante discreta no canto inferior direito sem bloquear a UI."""
        if self._is_closing:
            return
        if self._toast_after_id:
            try:
                self.after_cancel(self._toast_after_id)
            except tk.TclError:
                pass
            self._toast_after_id = None
        if self._toast_frame is not None:
            try:
                self._toast_frame.destroy()
            except tk.TclError:
                pass
            self._toast_frame = None

        if tone == "error":
            bg, border = ("#FADBD8", "#3D1B1B"), ERROR_RED
        elif tone == "warn":
            bg, border = ("#FEF3C7", "#3B2F0B"), WARN_ORANGE
        else:
            bg, border = ("#D5F5E3", "#143D26"), SPOTIFY_GREEN

        toast = ctk.CTkFrame(self, fg_color=bg, corner_radius=10, border_width=1, border_color=border)
        ctk.CTkLabel(
            toast, text=message, font=ctk.CTkFont(size=12, weight="bold"),
            text_color=TEXT_PRIMARY, padx=14, pady=8,
        ).pack()
        toast.place(relx=1.0, rely=1.0, x=-24, y=-70, anchor="se")
        toast.lift()
        self._toast_frame = toast

        def _dismiss() -> None:
            self._toast_after_id = None
            if self._toast_frame is not None:
                try:
                    self._toast_frame.destroy()
                except tk.TclError:
                    pass
                self._toast_frame = None

        self._toast_after_id = self.after(duration_ms, _dismiss)

    def _start_indeterminate_progress(self) -> None:
        try:
            self._overall_progress.configure(mode="indeterminate")
            self._overall_progress.start()
        except tk.TclError:
            pass

    def _stop_indeterminate_progress(self) -> None:
        try:
            self._overall_progress.stop()
            self._overall_progress.configure(mode="determinate")
        except tk.TclError:
            pass

    def _apply_window_icon(self) -> None:
        icon_path = get_resource_path("assets/app.ico")
        if icon_path.is_file():
            try:
                self.iconbitmap(default=str(icon_path))
                self.iconbitmap(str(icon_path))
            except tk.TclError:
                pass
        logo_path = get_resource_path("assets/logo_dark.png")
        if not logo_path.is_file():
            logo_path = get_resource_path("assets/logo.png")
        if logo_path.is_file():
            try:
                pil = Image.open(logo_path).convert("RGBA").resize((64, 64), Image.Resampling.LANCZOS)
                self._window_icon_photo = ImageTk.PhotoImage(pil)
                self.wm_iconphoto(True, self._window_icon_photo)
            except Exception:
                pass

    def _on_close(self) -> None:
        if self._is_downloading:
            confirm = messagebox.askyesno(
                "Download em andamento",
                "Há um download ou operação em andamento.\n\nDeseja interromper e fechar o aplicativo?",
            )
            if not confirm:
                return
        self._is_closing = True
        self._cancel_event.set()
        if self._poll_after_id:
            try:
                self.after_cancel(self._poll_after_id)
            except tk.TclError:
                pass
        if self._populate_after_id:
            try:
                self.after_cancel(self._populate_after_id)
            except tk.TclError:
                pass
        self._persist_settings()
        try:
            self._cover_executor.shutdown(wait=False, cancel_futures=True)
        except Exception:
            pass
        try:
            self._http_session.close()
        except Exception:
            pass
        self.destroy()

    def _current_settings_dict(self) -> Dict[str, Any]:
        return {
            "output_dir": self._output_dir.get(),
            "format": self._format.get(),
            "bitrate": self._bitrate.get(),
            "threads": self._threads.get(),
            "overwrite": self._overwrite.get(),
            "download_mode": self._download_mode.get(),
            "name_format": self._name_format.get(),
            "title_case": self._title_case.get(),
            "playlist_numbering": self._playlist_numbering.get(),
            "restrict_filenames": self._restrict_filenames.get(),
            "pioneer_cover": self._pioneer_cover.get(),
            "embed_cover": self._embed_cover.get(),
            "normalize_volume": self._normalize_volume.get(),
            "generate_lrc": self._generate_lrc.get(),
            "sponsor_block": self._sponsor_block.get(),
            "skip_explicit": self._skip_explicit.get(),
            "use_archive": self._use_archive.get(),
            "clean_yt_titles": self._clean_yt_titles.get(),
            "use_turbo_engine": self._use_turbo_engine.get(),
            "spotify_api_enabled": self._spotify_api_enabled.get(),
            "spotify_client_id": self._spotify_client_id.get().strip(),
            "spotify_client_secret": self._spotify_client_secret.get().strip(),
            "update_server_url": self._update_server_url.get().strip(),
            "update_auth_token": self._update_auth_token.get().strip(),
            "cookies_browser": self._cookies_browser.get(),
            "audio_provider_preset": self._audio_provider_preset.get(),
            "album_type_label": self._album_type_label.get(),
            "sound_on_finish": self._sound_on_finish.get(),
            "open_folder_on_finish": self._open_folder_on_finish.get(),
            "sleep_on_finish": self._sleep_on_finish.get(),
            "clipboard_watch": self._clipboard_watch.get(),
            "output_layout": self._output_layout.get(),
            "cookie_file": self._cookie_file.get(),
            "appearance": self._appearance.get(),
        }

    def _persist_settings(self) -> None:
        save_settings(self._current_settings_dict())

    # --- Dependências ---

    def _check_dependencies_on_startup(self) -> None:
        if self._is_closing:
            return
        missing: List[str] = []
        if not check_ffmpeg_available():
            missing.append("FFmpeg")
        if not check_deno_available():
            missing.append("Deno")
        if not missing:
            return
        names = " e ".join(missing)
        if messagebox.askyesno(
            f"{names} necessário(s)",
            f"O aplicativo precisa de {names} para baixar e converter áudios.\n\nDeseja instalar automaticamente agora?",
        ):
            self._install_dependencies_async(
                install_ffmpeg="FFmpeg" in missing,
                install_deno="Deno" in missing,
            )

    def _install_dependencies_async(self, install_ffmpeg: bool = False, install_deno: bool = False) -> None:
        if self._is_downloading:
            messagebox.showinfo("Aguarde", "Aguarde a operação atual terminar antes de instalar dependências.")
            return
        self._set_busy(True)
        self._set_status("Instalando dependências...")

        def worker() -> None:
            installed: List[str] = []
            errors: List[str] = []
            if install_ffmpeg:
                try:
                    self._progress_queue.put({"type": "status", "message": "Baixando FFmpeg..."})
                    path = download_ffmpeg()
                    installed.append(f"FFmpeg: {path}")
                except Exception as exc:
                    errors.append(f"FFmpeg: {exc}")
            if install_deno:
                try:
                    self._progress_queue.put({"type": "status", "message": "Baixando Deno..."})
                    path = download_deno()
                    installed.append(f"Deno: {path}")
                except Exception as exc:
                    errors.append(f"Deno: {exc}")
            self._progress_queue.put({
                "type": "deps_done",
                "installed": installed,
                "errors": errors,
            })

        threading.Thread(target=worker, daemon=True).start()

    def _update_ytdlp_async(self) -> None:
        if self._is_downloading:
            messagebox.showinfo("Aguarde", "Aguarde a operação atual terminar.")
            return
        if getattr(sys, "frozen", False):
            messagebox.showinfo(
                "Atualizar yt-dlp",
                "No pacote compilado (.exe), atualize o yt-dlp rodando 'pip install -U yt-dlp' "
                "e gerando novamente com build.bat.",
            )
            return
        self._set_busy(True)
        self._set_status("Atualizando yt-dlp...")

        def worker() -> None:
            try:
                creationflags = subprocess.CREATE_NO_WINDOW if sys.platform == "win32" else 0
                res = subprocess.run(
                    [sys.executable, "-m", "pip", "install", "-U", "yt-dlp", "yt-dlp-ejs"],
                    capture_output=True, text=True, creationflags=creationflags, timeout=120,
                )
                if res.returncode == 0:
                    new_ver = get_package_version("yt-dlp")
                    self._progress_queue.put({
                        "type": "deps_done",
                        "installed": [f"yt-dlp atualizado ({new_ver}). Reinicie o app para aplicar."],
                        "errors": [],
                    })
                else:
                    self._progress_queue.put({
                        "type": "deps_done",
                        "installed": [],
                        "errors": [res.stderr.strip() or "Falha ao atualizar yt-dlp."],
                    })
            except Exception as exc:
                self._progress_queue.put({"type": "deps_done", "installed": [], "errors": [str(exc)]})

        threading.Thread(target=worker, daemon=True).start()

    def _on_badge_click(self, dep: str) -> None:
        if dep == "ffmpeg":
            if check_ffmpeg_available():
                messagebox.showinfo("FFmpeg", "FFmpeg está instalado e pronto para uso.")
            elif messagebox.askyesno("Instalar FFmpeg", "FFmpeg não foi encontrado.\n\nDeseja instalar agora?"):
                self._install_dependencies_async(install_ffmpeg=True)
        elif dep == "deno":
            if check_deno_available():
                messagebox.showinfo("Deno", "Deno está instalado e pronto para uso.")
            elif messagebox.askyesno("Instalar Deno", "Deno não foi encontrado.\n\nDeseja instalar agora?"):
                self._install_dependencies_async(install_deno=True)

    # --- Atalhos e Clipboard ---

    def _setup_shortcuts(self) -> None:
        self.bind("<Control-f>", lambda _e: self._focus_filter())
        self.bind("<Control-Return>", lambda _e: self._on_search())
        self.bind("<Control-d>", lambda _e: self._on_download())

    def _focus_filter(self) -> None:
        self._switch_page("Download")
        self._filter_entry.focus_set()

    def _on_window_focus(self, event: Any) -> None:
        if event.widget is not self or not self._clipboard_watch.get() or self._is_downloading:
            return
        try:
            clip = self.clipboard_get().strip()
        except tk.TclError:
            return
        if not clip or clip == self._last_clipboard_seen:
            return
        if "open.spotify.com/" not in clip and not is_youtube_url(clip) and not is_deezer_url(clip):
            return
        norm = normalize_query(clip)
        if not norm or norm == self._last_clipboard_seen:
            return
        current = normalize_query(self._query_text.get("1.0", "end").strip())
        if norm in current:
            self._last_clipboard_seen = norm
            return
        self._last_clipboard_seen = norm
        self._show_clipboard_banner(norm)

    def _show_clipboard_banner(self, url: str) -> None:
        self._pending_clip_url = url
        short = url if len(url) <= 64 else url[:61] + "..."
        self._clip_label.configure(text=f"Link do Spotify detectado: {short}")
        self._clip_banner.grid(row=0, column=0, sticky="ew", pady=(0, 8))

    def _hide_clipboard_banner(self) -> None:
        self._clip_banner.grid_forget()

    def _use_clipboard_banner(self) -> None:
        url = getattr(self, "_pending_clip_url", "")
        self._hide_clipboard_banner()
        if not url:
            return
        self._query_text.delete("1.0", "end")
        self._query_text.insert("1.0", url)
        self._update_sync_button_state()
        self._switch_page("Download")
        self._on_search()

    # --- Helpers de UI ---

    def _section(self, parent: ctk.CTkBaseClass, title: str, subtitle: str = "") -> ctk.CTkFrame:
        card = ctk.CTkFrame(
            parent,
            corner_radius=CARD_RADIUS,
            fg_color=BG_CARD,
            border_width=1,
            border_color=BORDER_SUBTLE,
        )
        card.grid_columnconfigure(0, weight=1)
        ctk.CTkLabel(
            card, text=title, font=ctk.CTkFont(size=14, weight="bold"),
            text_color=TEXT_PRIMARY, anchor="w",
        ).grid(row=0, column=0, sticky="ew", padx=16, pady=(14, 0))
        if subtitle:
            ctk.CTkLabel(
                card, text=subtitle, font=ctk.CTkFont(size=11),
                text_color=TEXT_MUTED, anchor="w",
            ).grid(row=1, column=0, sticky="ew", padx=16, pady=(2, 10))
            content_row = 2
        else:
            content_row = 1
        body = ctk.CTkFrame(card, fg_color="transparent")
        body.grid(row=content_row, column=0, sticky="nsew", padx=14, pady=(8 if not subtitle else 0, 14))
        body.grid_columnconfigure(0, weight=1)
        card.grid_rowconfigure(content_row, weight=1)
        card._body = body  # type: ignore[attr-defined]
        return card

    def _badge(self, parent: ctk.CTkFrame, text: str, ok: bool, command: Any = None) -> ctk.CTkLabel:
        color = SPOTIFY_GREEN if ok else WARN_ORANGE
        lbl = ctk.CTkLabel(
            parent, text=text, font=ctk.CTkFont(size=10, weight="bold"),
            fg_color=color, corner_radius=12, text_color="white", padx=8, pady=3,
            cursor="hand2",
        )
        if command is not None:
            lbl.bind("<Button-1>", lambda _e: command())
        return lbl

    def _update_system_badges(self) -> None:
        if not hasattr(self, "_badge_deno"):
            return
        ffmpeg_ok = check_ffmpeg_available()
        deno_ok = check_deno_available()
        self._badge_ffmpeg.configure(
            text="FFmpeg ✓" if ffmpeg_ok else "FFmpeg !",
            fg_color=SPOTIFY_GREEN if ffmpeg_ok else WARN_ORANGE,
        )
        self._badge_deno.configure(
            text="Deno ✓" if deno_ok else "Deno !",
            fg_color=SPOTIFY_GREEN if deno_ok else WARN_ORANGE,
        )

    def _is_pioneer_mode(self) -> bool:
        mode = self._download_mode.get()
        return "Pioneer" in mode or "Sequencial" in mode

    def _update_config_summary(self) -> None:
        if not hasattr(self, "_config_summary"):
            return
        dest_name = Path(self._output_dir.get()).name or self._output_dir.get()
        mode_str = f"Pioneer {self._threads.get()}x" if self._is_pioneer_mode() else f"Rápido {self._threads.get()}x"
        extras = [self._format.get().upper(), self._bitrate.get(), mode_str]
        if self._restrict_filenames.get():
            extras.append("FAT32")
        if self._pioneer_cover.get():
            extras.append("Capa 500px")
        if self._normalize_volume.get():
            extras.append("-14 LUFS")
        if self._generate_lrc.get():
            extras.append("LRC")
        if self._cookie_file.get().strip():
            extras.append("Cookies")
        self._config_summary.configure(text=f"Pasta: {dest_name}\n" + " · ".join(extras))

    def _setup_drag_drop(self) -> None:
        if not HAS_WINDND or sys.platform != "win32":
            return
        windnd.hook_dropfiles(self, func=self._on_drop_files)

    def _on_drop_files(self, files: Any) -> None:
        lines: List[str] = []
        for raw in files:
            path = decode_drop_path(raw).strip().strip('"')
            if path.startswith("http") or "spotify.com" in path:
                lines.append(path)
            elif path.lower().endswith(".txt"):
                try:
                    lines.extend(Path(path).read_text(encoding="utf-8", errors="ignore").splitlines())
                except OSError:
                    pass
        if not lines:
            return
        current = self._query_text.get("1.0", "end").strip()
        merged = (current + "\n" + "\n".join(lines)).strip() if current else "\n".join(lines)
        self._query_text.delete("1.0", "end")
        self._query_text.insert("1.0", merged)
        self._update_sync_button_state()

    # --- Construção do Layout Principal (Sidebar + Conteúdo + Player Bar) ---

    def _build_ui(self) -> None:
        self.grid_columnconfigure(0, weight=0)
        self.grid_columnconfigure(1, weight=1)
        self.grid_rowconfigure(0, weight=0)
        self.grid_rowconfigure(1, weight=1)
        self.grid_rowconfigure(2, weight=0)

        # Barra superior fina verde Spotify
        ctk.CTkFrame(self, fg_color=SPOTIFY_GREEN, corner_radius=0, height=3).grid(
            row=0, column=0, columnspan=2, sticky="ew"
        )

        # === SIDEBAR ESQUERDA ===
        sidebar = ctk.CTkFrame(self, width=215, corner_radius=0, fg_color=BG_SIDEBAR)
        sidebar.grid(row=1, column=0, sticky="nsew")
        sidebar.grid_propagate(False)
        sidebar.grid_columnconfigure(0, weight=1)
        sidebar.grid_rowconfigure(3, weight=1)

        # Logo / Marca BeatSync (usa assets/logo.png e assets/logo_dark.png automaticamente)
        brand = ctk.CTkFrame(sidebar, fg_color="transparent")
        brand.grid(row=0, column=0, sticky="ew", padx=16, pady=(18, 16))
        brand_row = ctk.CTkFrame(brand, fg_color="transparent")
        brand_row.grid(row=0, column=0, sticky="w")
        logo_light_path = get_resource_path("assets/logo.png")
        logo_dark_path = get_resource_path("assets/logo_dark.png")
        if logo_light_path.is_file():
            try:
                pil_light = Image.open(logo_light_path).convert("RGBA").resize((36, 36), Image.Resampling.LANCZOS)
                pil_dark = (
                    Image.open(logo_dark_path).convert("RGBA").resize((36, 36), Image.Resampling.LANCZOS)
                    if logo_dark_path.is_file()
                    else pil_light
                )
                self._brand_logo_img = ctk.CTkImage(light_image=pil_light, dark_image=pil_dark, size=(36, 36))
                ctk.CTkLabel(brand_row, text="", image=self._brand_logo_img).grid(row=0, column=0, padx=(0, 8))
            except Exception:
                ctk.CTkLabel(
                    brand_row, text="●", font=ctk.CTkFont(size=20, weight="bold"), text_color=SPOTIFY_GREEN
                ).grid(row=0, column=0, padx=(0, 6))
        else:
            ctk.CTkLabel(
                brand_row, text="●", font=ctk.CTkFont(size=20, weight="bold"), text_color=SPOTIFY_GREEN
            ).grid(row=0, column=0, padx=(0, 6))

        name_box = ctk.CTkFrame(brand_row, fg_color="transparent")
        name_box.grid(row=0, column=1, sticky="w")
        ctk.CTkLabel(
            name_box, text="Beat", font=ctk.CTkFont(size=22, weight="bold"), text_color=SPOTIFY_GREEN
        ).grid(row=0, column=0)
        ctk.CTkLabel(
            name_box, text="Sync", font=ctk.CTkFont(size=22, weight="bold"), text_color=TEXT_PRIMARY
        ).grid(row=0, column=1)
        ctk.CTkLabel(
            brand, text="Spotify · YT Music · Pioneer Pro",
            font=ctk.CTkFont(size=10), text_color=TEXT_MUTED, anchor="w",
        ).grid(row=1, column=0, sticky="w", pady=(4, 0))

        # Menu de Navegação
        nav_frame = ctk.CTkFrame(sidebar, fg_color="transparent")
        nav_frame.grid(row=1, column=0, sticky="ew", padx=10)
        nav_frame.grid_columnconfigure(0, weight=1)

        nav_items = [
            ("Explorar", "Explorar", "search", "Buscar e ouvir músicas, playlists e álbuns estilo Spotify / YT Music."),
            ("Download", "Download", "download", "Colar links e baixar músicas ou playlists do Spotify e YouTube Music."),
            ("Biblioteca", "Biblioteca", "folder", "Gerenciar, ouvir e apagar playlists/pastas e músicas já baixadas."),
            ("Fila & Sync", "Fila & Sync", "queue", "Gerenciar fila de playlists em lote e favoritos para sincronizar."),
            ("Ferramentas", "Ferramentas", "tools", "Corrigir tags/capas de MP3s antigos e conectar conta Spotify."),
            ("Histórico", "Histórico", "history", "Ver e reutilizar buscas recentes."),
            ("Configurações", "Configurações", "settings", "Presets, formato, qualidade, SponsorBlock, API Spotify e sistema."),
        ]
        for idx, (page_key, label, icon_name, tip) in enumerate(nav_items):
            item_box = ctk.CTkFrame(nav_frame, fg_color="transparent")
            item_box.grid(row=idx, column=0, sticky="ew", pady=3)
            item_box.grid_columnconfigure(1, weight=1)

            bar = ctk.CTkFrame(item_box, width=4, height=28, corner_radius=2, fg_color="transparent")
            bar.grid(row=0, column=0, padx=(0, 6))
            btn = ctk.CTkButton(
                item_box,
                text=f"  {label}",
                image=ui_icon(icon_name, 16),
                compound="left",
                anchor="w",
                height=38,
                corner_radius=8,
                font=ctk.CTkFont(size=13, weight="bold"),
                fg_color="transparent",
                hover_color=BG_NAV_HOVER,
                text_color=TEXT_PRIMARY,
                command=lambda k=page_key: self._switch_page(k),
            )
            btn.grid(row=0, column=1, sticky="ew")
            add_tooltip(btn, tip)
            self._nav_buttons[page_key] = btn
            self._nav_bars[page_key] = bar

        # Rodapé da Sidebar (Status + Resumo + Tema rápido)
        side_bottom = ctk.CTkFrame(
            sidebar, fg_color=BG_CARD_ALT, corner_radius=10, border_width=1, border_color=BORDER_SUBTLE
        )
        side_bottom.grid(row=4, column=0, sticky="ew", padx=12, pady=14)
        side_bottom.grid_columnconfigure(0, weight=1)

        badge_row = ctk.CTkFrame(side_bottom, fg_color="transparent")
        badge_row.grid(row=0, column=0, sticky="ew", padx=10, pady=(10, 6))
        self._badge_ffmpeg = self._badge(
            badge_row, "FFmpeg", check_ffmpeg_available(), command=lambda: self._on_badge_click("ffmpeg")
        )
        self._badge_ffmpeg.grid(row=0, column=0, padx=(0, 6))
        add_tooltip(self._badge_ffmpeg, "Status do FFmpeg (conversão de áudio). Clique para verificar ou instalar.")

        self._badge_deno = self._badge(
            badge_row, "Deno", check_deno_available(), command=lambda: self._on_badge_click("deno")
        )
        self._badge_deno.grid(row=0, column=1)
        add_tooltip(self._badge_deno, "Status do Deno (suporte ao YouTube). Clique para verificar ou instalar.")
        self._update_system_badges()

        self._config_summary = ctk.CTkLabel(
            side_bottom, text="", font=ctk.CTkFont(size=10), text_color=TEXT_MUTED,
            justify="left", anchor="w", wraplength=170,
        )
        self._config_summary.grid(row=1, column=0, sticky="ew", padx=10, pady=(2, 8))
        self._update_config_summary()

        explore_btn = ctk.CTkButton(
            side_bottom, text=" Explorar Spotify / YT", image=ui_icon("globe", 14, "#000000", "#000000"),
            compound="left", height=28, corner_radius=6,
            font=ctk.CTkFont(size=10, weight="bold"), fg_color=SPOTIFY_GREEN,
            hover_color=SPOTIFY_GREEN_HOVER, text_color="#000000",
            command=lambda: self._open_explore_browser("ytm"),
        )
        explore_btn.grid(row=2, column=0, sticky="ew", padx=10, pady=(0, 6))
        add_tooltip(explore_btn, "Abre o navegador interno (Spotify + YT Music) com sessão isolada dos downloads.")

        wifi_sync_btn = ctk.CTkButton(
            side_bottom, text=" Sync Celular (Wi-Fi)", image=ui_icon("wifi", 14, SPOTIFY_GREEN, SPOTIFY_GREEN),
            compound="left", height=26, corner_radius=6,
            font=ctk.CTkFont(size=10, weight="bold"), fg_color="transparent", border_width=1,
            border_color=SPOTIFY_GREEN, text_color=SPOTIFY_GREEN,
            command=self._open_wifi_sync_window,
        )
        wifi_sync_btn.grid(row=3, column=0, sticky="ew", padx=10, pady=(0, 6))
        add_tooltip(wifi_sync_btn, "Sincroniza músicas novas direto entre o PC e o BeatSync Android pelo Wi-Fi.")

        diag_btn = ctk.CTkButton(
            side_bottom, text=" Logs / Diagnóstico", image=ui_icon("bolt", 14, SPOTIFY_GREEN, SPOTIFY_GREEN),
            compound="left", height=26, corner_radius=6,
            font=ctk.CTkFont(size=10, weight="bold"), fg_color="transparent", border_width=1,
            border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            command=self._open_diagnostics_window,
        )
        diag_btn.grid(row=4, column=0, sticky="ew", padx=10, pady=(0, 6))
        add_tooltip(diag_btn, "Abre a Central de Logs cronometrados, Raio-X e Benchmark do motor BeatSyncYtdl.")

        theme_btn = ctk.CTkButton(
            side_bottom, text="Alternar tema Claro/Escuro", height=26, corner_radius=6,
            font=ctk.CTkFont(size=10), fg_color="transparent", border_width=1,
            border_color=BORDER_SUBTLE, text_color=TEXT_MUTED,
            command=self._toggle_quick_theme,
        )
        theme_btn.grid(row=5, column=0, sticky="ew", padx=10, pady=(0, 10))
        add_tooltip(theme_btn, "Alterna rapidamente entre modo escuro e modo claro.")

        # === ÁREA DE CONTEÚDO PRINCIPAL ===
        self._content_host = ctk.CTkFrame(self, fg_color=BG_MAIN, corner_radius=0)
        self._content_host.grid(row=1, column=1, sticky="nsew", padx=18, pady=(14, 10))
        self._content_host.grid_columnconfigure(0, weight=1)
        self._content_host.grid_rowconfigure(0, weight=1)

        for name in ("Download", "Explorar", "Biblioteca", "Fila & Sync", "Ferramentas", "Histórico", "Configurações"):
            page = ctk.CTkFrame(self._content_host, fg_color=BG_MAIN, corner_radius=0)
            self._pages[name] = page
            self._page_built[name] = False

        # Constrói apenas a tela inicial (Download) no startup; as demais carregam sob demanda
        self._build_download_tab(self._pages["Download"])
        self._page_built["Download"] = True
        self._saved_playlists = load_saved_playlists()
        self._update_sync_button_state()
        self._stream_queue: List[Tuple[str, str, Optional[str], int]] = []
        self._stream_index: int = -1
        self._stream_playing: bool = False
        self._stream_paused: bool = False
        self._stream_slot: int = 0
        self._stream_gen: int = 0
        self._switch_page("Explorar")

        # === RODAPÉ GLOBAL ESTILO PLAYER BAR (STREAMING + STATUS) ===
        player = ctk.CTkFrame(
            self, fg_color=BG_PLAYER, corner_radius=0, height=62,
            border_width=1, border_color=BORDER_SUBTLE,
        )
        player.grid(row=2, column=0, columnspan=2, sticky="ew")
        player.grid_columnconfigure(1, weight=2)
        player.grid_columnconfigure(3, weight=1)

        self._status_dot = ctk.CTkLabel(player, text="●", text_color=SPOTIFY_GREEN, width=18)
        self._status_dot.grid(row=0, column=0, padx=(14, 4), pady=10)

        status_col = ctk.CTkFrame(player, fg_color="transparent")
        status_col.grid(row=0, column=1, sticky="ew", pady=8)
        self._status_label = ctk.CTkLabel(
            status_col, text="Pronto", anchor="w",
            font=ctk.CTkFont(size=12, weight="bold"), text_color=TEXT_PRIMARY,
        )
        self._status_label.grid(row=0, column=0, sticky="ew")
        ctk.CTkLabel(
            status_col, text="Ctrl+Enter buscar · Ctrl+D baixar · Ctrl+Setas trocar faixa",
            anchor="w", font=ctk.CTkFont(size=10), text_color=TEXT_MUTED,
        ).grid(row=1, column=0, sticky="ew")

        # Controles globais de streaming (sempre acessíveis em qualquer aba!)
        self._global_stream_ctrl = ctk.CTkFrame(player, fg_color="transparent")
        self._global_stream_ctrl.grid(row=0, column=2, padx=10, pady=8)
        ctk.CTkButton(
            self._global_stream_ctrl, text="Ant.", width=46, height=28, corner_radius=14,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=11),
            command=self._play_stream_prev,
        ).grid(row=0, column=0, padx=(0, 4))
        self._global_pause_btn = ctk.CTkButton(
            self._global_stream_ctrl, text="Pausar", width=66, height=28, corner_radius=14,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
            text_color="#000000", font=ctk.CTkFont(size=11, weight="bold"),
            command=self._toggle_stream_pause,
        )
        self._global_pause_btn.grid(row=0, column=1, padx=(0, 4))
        ctk.CTkButton(
            self._global_stream_ctrl, text="Próx.", width=48, height=28, corner_radius=14,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=11),
            command=self._play_stream_next,
        ).grid(row=0, column=2, padx=(0, 4))
        ctk.CTkButton(
            self._global_stream_ctrl, text="Parar", width=48, height=28, corner_radius=14,
            fg_color="transparent", border_width=1, border_color=ERROR_RED,
            text_color=ERROR_RED, font=ctk.CTkFont(size=11, weight="bold"),
            command=self._stop_stream_player,
        ).grid(row=0, column=3, padx=(0, 8))
        self._global_vol_slider = ctk.CTkSlider(
            self._global_stream_ctrl, from_=0, to=1000, width=82,
            progress_color=SPOTIFY_GREEN, button_color=SPOTIFY_GREEN,
            command=lambda v: self._mci_cmd(f"setaudio beatsync_stream volume to {int(v)}"),
        )
        self._global_vol_slider.set(900)
        self._global_vol_slider.grid(row=0, column=4)
        self._global_stream_ctrl.grid_remove()

        self.bind_all("<Control-Right>", lambda _e: self._play_stream_next())
        self.bind_all("<Control-Left>", lambda _e: self._play_stream_prev())

        prog_col = ctk.CTkFrame(player, fg_color="transparent")
        prog_col.grid(row=0, column=3, sticky="ew", padx=(12, 18), pady=8)
        prog_col.grid_columnconfigure(0, weight=1)
        self._overall_label = ctk.CTkLabel(
            prog_col, text="Progresso: 0%", anchor="w", font=ctk.CTkFont(size=11), text_color=TEXT_MUTED
        )
        self._overall_label.grid(row=0, column=0, sticky="ew")
        self._overall_progress = ctk.CTkProgressBar(
            prog_col, height=8, progress_color=SPOTIFY_GREEN, corner_radius=4
        )
        self._overall_progress.grid(row=1, column=0, sticky="ew", pady=(4, 0))
        self._overall_progress.set(0)

    def _ensure_page_built(self, page_name: str) -> None:
        if self._page_built.get(page_name):
            return
        page = self._pages[page_name]
        if page_name == "Explorar":
            self._build_explore_tab(page)
        elif page_name == "Biblioteca":
            self._build_library_tab(page)
        elif page_name == "Fila & Sync":
            self._build_queue_sync_tab(page)
        elif page_name == "Ferramentas":
            self._build_tools_tab(page)
        elif page_name == "Histórico":
            self._build_history_tab(page)
        elif page_name == "Configurações":
            self._build_settings_tab(page)
        self._page_built[page_name] = True

    def _switch_page(self, page_name: str) -> None:
        if page_name not in self._pages:
            return
        prev = self._current_page
        self._current_page = page_name

        # Remove a página anterior do grid (evita sobreposição de Canvas/HWND no Windows)
        for key, frame in self._pages.items():
            if key != page_name:
                frame.grid_remove()

        self._ensure_page_built(page_name)

        if page_name == "Histórico" and self._history_dirty:
            self._history_dirty = False
            self._refresh_history_ui()
        elif page_name == "Biblioteca":
            self._refresh_library_tab()
        elif page_name == "Fila & Sync":
            if self._queue_dirty:
                self._queue_dirty = False
                self._refresh_queue_ui()
            if self._sync_dirty:
                self._sync_dirty = False
                self._refresh_sync_ui()
        elif page_name == "Ferramentas":
            self._refresh_cache_stats()

        self._pages[page_name].grid(row=0, column=0, sticky="nsew")

        for key, btn in self._nav_buttons.items():
            is_active = key == page_name
            btn.configure(
                fg_color=BG_NAV_ACTIVE if is_active else "transparent",
                text_color=SPOTIFY_GREEN if is_active else TEXT_PRIMARY,
            )
            self._nav_bars[key].configure(fg_color=SPOTIFY_GREEN if is_active else "transparent")
        _ = prev

    def _toggle_quick_theme(self) -> None:
        cur = ctk.get_appearance_mode().lower()
        nxt = "light" if cur == "dark" else "dark"
        self._appearance.set(nxt)
        self._on_theme_change(nxt)

    # --- Página Download ---

    def _build_download_tab(self, parent: ctk.CTkFrame) -> None:
        parent.grid_columnconfigure(0, weight=1)
        parent.grid_rowconfigure(3, weight=1)

        # Banner de detecção automática de link do Spotify
        self._clip_banner = ctk.CTkFrame(
            parent, fg_color=("#D5F5E3", "#143D26"), corner_radius=10,
            border_width=1, border_color=SPOTIFY_GREEN,
        )
        self._clip_banner.grid_columnconfigure(0, weight=1)
        self._clip_label = ctk.CTkLabel(
            self._clip_banner, text="", anchor="w", font=ctk.CTkFont(size=12, weight="bold")
        )
        self._clip_label.grid(row=0, column=0, sticky="ew", padx=(14, 8), pady=8)
        ctk.CTkButton(
            self._clip_banner, text="Colar e buscar", width=112, height=28,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
            font=ctk.CTkFont(size=11, weight="bold"), command=self._use_clipboard_banner,
        ).grid(row=0, column=1, padx=(0, 6), pady=6)
        ctk.CTkButton(
            self._clip_banner, text="✕", width=28, height=28, fg_color="transparent",
            border_width=1, command=self._hide_clipboard_banner,
        ).grid(row=0, column=2, padx=(0, 10), pady=6)

        # Card de Busca (com seletor de fonte e botão recolher para Modo Foco)
        self._search_card = self._section(
            parent,
            "Buscar músicas ou playlists",
            "Cole links do Spotify, YouTube Music ou YouTube, ou digite o nome e aperte Enter.",
        )
        self._search_card.grid(row=1, column=0, sticky="ew", pady=(0, 10))
        header_ctrls = ctk.CTkFrame(self._search_card, fg_color="transparent")
        header_ctrls.grid(row=0, column=1, sticky="e", padx=14, pady=(12, 0))
        source_menu = ctk.CTkOptionMenu(
            header_ctrls, variable=self._search_source, values=SEARCH_SOURCES,
            width=155, height=24, font=ctk.CTkFont(size=10),
        )
        source_menu.grid(row=0, column=0, padx=(0, 6))
        add_tooltip(
            source_menu,
            "Auto: detecta links do Spotify/YouTube Music/YouTube automaticamente.\n"
            "YT Music (vários): ao digitar um texto, lista até 15 resultados do YouTube Music.",
        )
        self._collapse_btn = ctk.CTkButton(
            header_ctrls, text="▲ Recolher", width=82, height=24, corner_radius=6,
            font=ctk.CTkFont(size=10), fg_color="transparent", border_width=1,
            border_color=BORDER_SUBTLE, text_color=TEXT_MUTED, command=self._toggle_search_collapse,
        )
        self._collapse_btn.grid(row=0, column=1)
        add_tooltip(self._collapse_btn, "Recolhe ou expande o painel de busca para dar mais espaço à lista de músicas.")
        body = self._search_card._body
        body.grid_configure(columnspan=2)

        self._query_text = ctk.CTkTextbox(
            body, height=62, font=ctk.CTkFont(size=13), corner_radius=8,
            fg_color=BG_CARD_ALT, border_width=1, border_color=BORDER_SUBTLE,
        )
        self._query_text.grid(row=0, column=0, sticky="ew", pady=(0, 10))
        self._query_text.bind("<KeyRelease>", lambda _e: self._update_sync_button_state(), add="+")
        self._query_text.bind("<Return>", self._on_query_enter)
        self._query_text.bind("<Shift-Return>", lambda _e: None)

        # Barra de ações em 2 grupos: Principais (esq) + Utilitários (dir)
        btn_row = ctk.CTkFrame(body, fg_color="transparent")
        btn_row.grid(row=1, column=0, sticky="ew")
        btn_row.grid_columnconfigure(1, weight=1)

        left_btns = ctk.CTkFrame(btn_row, fg_color="transparent")
        left_btns.grid(row=0, column=0, sticky="w")

        self._search_btn = ctk.CTkButton(
            left_btns, text="Buscar", width=86, height=34, corner_radius=8,
            fg_color=("gray82", "#2A2A2E"), hover_color=("gray75", "#36363C"),
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=12, weight="bold"),
            command=self._on_search,
        )
        self._search_btn.grid(row=0, column=0, padx=(0, 6))
        add_tooltip(self._search_btn, "Carrega as músicas da URL ou termo digitado sem baixar ainda. (Ctrl+Enter)")

        self._download_btn = ctk.CTkButton(
            left_btns, text="Baixar selecionadas", width=168, height=34, corner_radius=17,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
            font=ctk.CTkFont(size=12, weight="bold"), command=self._on_download,
        )
        self._download_btn.grid(row=0, column=1, padx=(0, 6))
        add_tooltip(self._download_btn, "Inicia o download das faixas marcadas na lista (ou busca e baixa direto). (Ctrl+D)")

        self._cancel_btn = ctk.CTkButton(
            left_btns, text="Parar", width=66, height=34, corner_radius=8,
            fg_color="#C0392B", hover_color=ERROR_RED, state="disabled",
            font=ctk.CTkFont(size=12, weight="bold"), command=self._on_cancel,
        )
        self._cancel_btn.grid(row=0, column=2, padx=(0, 6))
        add_tooltip(self._cancel_btn, "Interrompe o download após concluir as faixas que já estão em andamento.")

        self._retry_btn = ctk.CTkButton(
            left_btns, text="Tentar falhas", width=116, height=34, corner_radius=8,
            fg_color=WARN_ORANGE, hover_color="#D35400",
            font=ctk.CTkFont(size=12, weight="bold"), command=self._retry_failed_downloads,
        )
        self._retry_btn.grid(row=0, column=3)
        add_tooltip(self._retry_btn, "Tenta baixar novamente apenas as faixas que falharam no último download.")
        self._retry_btn.grid_remove()

        right_btns = ctk.CTkFrame(btn_row, fg_color="transparent")
        right_btns.grid(row=0, column=2, sticky="e")

        self._paste_btn = ctk.CTkButton(
            right_btns, text="Colar", width=58, height=30, corner_radius=7,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=11), command=self._paste_from_clipboard,
        )
        self._paste_btn.grid(row=0, column=0, padx=(0, 5))
        add_tooltip(self._paste_btn, "Cola links ou nomes de músicas da área de transferência no campo de busca.")

        self._add_queue_btn = ctk.CTkButton(
            right_btns, text="+ Fila", width=58, height=30, corner_radius=7,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=11), command=self._add_current_to_queue,
        )
        self._add_queue_btn.grid(row=0, column=1, padx=(0, 5))
        add_tooltip(self._add_queue_btn, "Adiciona as URLs digitadas à Fila de Playlists (aba Fila & Sync) para baixar em lote.")

        self._save_sync_btn = ctk.CTkButton(
            right_btns, text="☆ Sync", width=72, height=30, corner_radius=7,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=11), command=self._save_current_as_sync,
        )
        self._save_sync_btn.grid(row=0, column=2, padx=(0, 5))
        add_tooltip(self._save_sync_btn, "Salva ou remove esta playlist nos favoritos de Sync (fica dourado quando salvo).")

        self._usb_btn = ctk.CTkButton(
            right_btns, text="Pendrive", width=72, height=30, corner_radius=7,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=11), command=self._on_export_usb,
        )
        self._usb_btn.grid(row=0, column=3, padx=(0, 5))
        add_tooltip(self._usb_btn, "Copia as músicas baixadas na ordem exata da playlist para um pendrive (FAT32 / Pioneer) com .m3u opcional.")

        open_dir_btn = ctk.CTkButton(
            right_btns, text="Pasta", width=56, height=30, corner_radius=7,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=11), command=self._open_output_folder,
        )
        open_dir_btn.grid(row=0, column=4, padx=(0, 5))
        add_tooltip(open_dir_btn, "Abre a pasta de destino onde as músicas estão sendo salvas.")

        self._clear_btn = ctk.CTkButton(
            right_btns, text="Limpar", width=58, height=30, corner_radius=7,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, font=ctk.CTkFont(size=11), command=self._clear_song_list,
        )
        self._clear_btn.grid(row=0, column=5)
        add_tooltip(self._clear_btn, "Limpa a lista de faixas carregadas na tela (não apaga arquivos do computador).")

        # Barra de opções rápidas
        options_bar = ctk.CTkFrame(body, fg_color=BG_CARD_ALT, corner_radius=8)
        options_bar.grid(row=2, column=0, sticky="ew", pady=(10, 0))
        options_bar.grid_columnconfigure(4, weight=1)

        ctk.CTkLabel(options_bar, text="Modo:", font=ctk.CTkFont(size=11, weight="bold"), text_color=TEXT_MUTED).grid(
            row=0, column=0, padx=(10, 4), pady=6, sticky="w"
        )
        self._quick_mode_menu = ctk.CTkOptionMenu(
            options_bar, variable=self._download_mode, values=DOWNLOAD_MODES, width=230, height=26,
            font=ctk.CTkFont(size=11), command=self._on_quick_options_change,
        )
        self._quick_mode_menu.grid(row=0, column=1, padx=(0, 10), pady=6, sticky="w")
        add_tooltip(self._quick_mode_menu, "Pioneer: baixa em paralelo e ordena data/hora na sequência da playlist.\nMais rápido: baixa sem reordenar timestamps.")

        ctk.CTkLabel(options_bar, text="Nome:", font=ctk.CTkFont(size=11, weight="bold"), text_color=TEXT_MUTED).grid(
            row=0, column=2, padx=(6, 4), pady=6, sticky="w"
        )
        self._quick_name_menu = ctk.CTkOptionMenu(
            options_bar, variable=self._name_format, values=NAME_FORMATS, width=142, height=26,
            font=ctk.CTkFont(size=11), command=self._on_quick_options_change,
        )
        self._quick_name_menu.grid(row=0, column=3, padx=(0, 10), pady=6, sticky="w")
        add_tooltip(self._quick_name_menu, "Define o formato do nome dos arquivos salvos (ex.: Música - Artista).")

        self._quick_numbering_cb = ctk.CTkCheckBox(
            options_bar, text="Numerar (01...)", variable=self._playlist_numbering,
            font=ctk.CTkFont(size=11), command=self._on_quick_options_change,
        )
        self._quick_numbering_cb.grid(row=0, column=4, padx=(6, 10), pady=6, sticky="w")
        add_tooltip(self._quick_numbering_cb, "Adiciona o número da posição na playlist no início do nome (ex.: 01. Música.mp3).")

        # === HERO CARD DA PLAYLIST (oculto até carregar músicas) ===
        self._hero_card = ctk.CTkFrame(
            parent, corner_radius=CARD_RADIUS, fg_color=("#E8F7EE", "#14261C"),
            border_width=1, border_color=("#B8E6CA", "#1E462F"),
        )
        self._hero_card.grid_columnconfigure(1, weight=1)
        self._hero_cover = ctk.CTkLabel(
            self._hero_card, text="♪", width=56, height=56, corner_radius=8,
            fg_color=("#CDEED9", "#1E3A2A"), font=ctk.CTkFont(size=22, weight="bold"),
        )
        self._hero_cover.grid(row=0, column=0, rowspan=2, padx=(12, 12), pady=10)
        self._hero_title = ctk.CTkLabel(
            self._hero_card, text="", anchor="w",
            font=ctk.CTkFont(size=15, weight="bold"), text_color=TEXT_PRIMARY,
        )
        self._hero_title.grid(row=0, column=1, sticky="ew", padx=(0, 12), pady=(12, 0))
        self._hero_meta = ctk.CTkLabel(
            self._hero_card, text="", anchor="w",
            font=ctk.CTkFont(size=11), text_color=TEXT_MUTED,
        )
        self._hero_meta.grid(row=1, column=1, sticky="ew", padx=(0, 12), pady=(2, 12))

        # === CARD DE FAIXAS ===
        list_card = ctk.CTkFrame(
            parent, corner_radius=CARD_RADIUS, fg_color=BG_CARD,
            border_width=1, border_color=BORDER_SUBTLE,
        )
        list_card.grid(row=3, column=0, sticky="nsew", pady=(0, 6))
        list_card.grid_columnconfigure(0, weight=1)
        list_card.grid_rowconfigure(2, weight=1)

        toolbar = ctk.CTkFrame(list_card, fg_color="transparent")
        toolbar.grid(row=0, column=0, sticky="ew", padx=14, pady=(12, 6))
        toolbar.grid_columnconfigure(0, weight=1)

        self._song_count_label = ctk.CTkLabel(
            toolbar, text="Nenhuma música ainda", font=ctk.CTkFont(size=12, weight="bold"),
            text_color=TEXT_PRIMARY, anchor="w",
        )
        self._song_count_label.grid(row=0, column=0, sticky="ew", padx=(0, 8))

        self._only_new_btn = ctk.CTkButton(
            toolbar, text="Só novas", width=68, height=26, corner_radius=13,
            font=ctk.CTkFont(size=11, weight="bold"),
            fg_color=BG_NAV_ACTIVE, hover_color=SPOTIFY_GREEN, text_color=TEXT_PRIMARY,
            command=self._toggle_only_new_filter,
        )
        self._only_new_btn.grid(row=0, column=1, padx=2)
        add_tooltip(self._only_new_btn, "Filtra para mostrar SOMENTE as músicas novas (ainda não baixadas) e marca só elas. Clique novamente para mostrar todas.")

        self._only_error_btn = ctk.CTkButton(
            toolbar, text="Com erro", width=68, height=26, corner_radius=13,
            font=ctk.CTkFont(size=11, weight="bold"),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            hover_color=("#FADBD8", "#3D1B1B"), text_color=TEXT_PRIMARY,
            command=self._toggle_only_error_filter,
        )
        self._only_error_btn.grid(row=0, column=2, padx=2)
        add_tooltip(self._only_error_btn, "Filtra para mostrar SOMENTE as faixas que deram erro no download. Clique novamente para mostrar todas.")

        dedup_btn = ctk.CTkButton(
            toolbar, text="Sem dup.", width=64, height=26, corner_radius=7, font=ctk.CTkFont(size=11),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, command=self._deselect_duplicates,
        )
        dedup_btn.grid(row=0, column=3, padx=2)
        add_tooltip(dedup_btn, "Desmarca automaticamente músicas repetidas (mantém apenas a 1ª ocorrência).")

        all_btn = ctk.CTkButton(
            toolbar, text="Todas", width=48, height=26, corner_radius=7, font=ctk.CTkFont(size=11),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, command=self._select_all_songs,
        )
        all_btn.grid(row=0, column=4, padx=2)
        add_tooltip(all_btn, "Marca todas as faixas visíveis na lista.")

        none_btn = ctk.CTkButton(
            toolbar, text="Nenhuma", width=62, height=26, corner_radius=7, font=ctk.CTkFont(size=11),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, command=self._deselect_all_songs,
        )
        none_btn.grid(row=0, column=5, padx=2)
        add_tooltip(none_btn, "Desmarca todas as faixas visíveis na lista.")

        inv_btn = ctk.CTkButton(
            toolbar, text="Inverter", width=54, height=26, corner_radius=7, font=ctk.CTkFont(size=11),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, command=self._invert_selection,
        )
        inv_btn.grid(row=0, column=6, padx=2)
        add_tooltip(inv_btn, "Inverte a seleção atual das faixas visíveis.")

        sort_menu = ctk.CTkOptionMenu(
            toolbar, variable=self._sort_mode, values=SORT_MODES, width=114, height=26,
            font=ctk.CTkFont(size=11), command=lambda _c: self._apply_sort_and_filter(),
        )
        sort_menu.grid(row=0, column=7, padx=2)
        add_tooltip(sort_menu, "Ordena a exibição das faixas na lista.")

        export_txt_btn = ctk.CTkButton(
            toolbar, text=" .txt", image=ui_icon("file", 13), compound="left", width=56, height=26, corner_radius=7, font=ctk.CTkFont(size=11),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, command=self._export_tracklist_txt,
        )
        export_txt_btn.grid(row=0, column=8, padx=(2, 0))
        add_tooltip(export_txt_btn, "Exporta a lista de faixas carregada para um arquivo .txt.")

        export_m3u_btn = ctk.CTkButton(
            toolbar, text=" .m3u", image=ui_icon("music", 13), compound="left", width=62, height=26, corner_radius=7, font=ctk.CTkFont(size=11),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, command=self._export_tracklist_m3u,
        )
        export_m3u_btn.grid(row=0, column=9, padx=(2, 0))
        add_tooltip(export_m3u_btn, "Exporta playlist .m3u compatível com players, pendrive e som automotivo.")

        filter_row = ctk.CTkFrame(list_card, fg_color="transparent")
        filter_row.grid(row=1, column=0, sticky="ew", padx=14, pady=(0, 8))
        filter_row.grid_columnconfigure(0, weight=1)
        self._filter_entry = ctk.CTkEntry(
            filter_row, textvariable=self._filter_text, height=30, corner_radius=8,
            fg_color=BG_CARD_ALT, border_color=BORDER_SUBTLE,
            placeholder_text="Filtrar por artista ou nome da música...",
        )
        self._filter_entry.grid(row=0, column=0, sticky="ew", padx=(0, 6))
        clear_filter_btn = ctk.CTkButton(
            filter_row, text="✕", width=30, height=30, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, command=self._clear_all_filters,
        )
        clear_filter_btn.grid(row=0, column=1)
        add_tooltip(clear_filter_btn, "Limpar filtro de texto e filtros de status (Só novas / Com erro).")
        self._filter_text.trace_add("write", lambda *_: self._schedule_filter())

        self._song_list = ctk.CTkScrollableFrame(
            list_card, label_text="", corner_radius=8, fg_color="transparent"
        )
        self._song_list.grid(row=2, column=0, sticky="nsew", padx=8, pady=(0, 8))
        self._song_list.grid_columnconfigure(0, weight=1)

        self._empty_label = ctk.CTkLabel(
            self._song_list,
            text="Nenhuma faixa carregada.\nCole uma URL do Spotify ou YouTube Music acima e clique em Buscar.",
            font=ctk.CTkFont(size=13), text_color=TEXT_MUTED, justify="center",
        )
        self._empty_label.grid(row=0, column=0, pady=48)

        # Log recolhível
        log_toggle = ctk.CTkFrame(parent, fg_color="transparent")
        log_toggle.grid(row=4, column=0, sticky="ew", padx=2, pady=(2, 0))
        ctk.CTkCheckBox(
            log_toggle, text="Log de erros", variable=self._show_log,
            font=ctk.CTkFont(size=11), command=self._toggle_log,
        ).grid(row=0, column=0, sticky="w")

        copy_log_btn = ctk.CTkButton(
            log_toggle, text="Copiar log", width=80, height=24, font=ctk.CTkFont(size=10),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, command=self._copy_error_log,
        )
        copy_log_btn.grid(row=0, column=1, padx=(10, 4))
        add_tooltip(copy_log_btn, "Copia todo o conteúdo do log de erros para a área de transferência.")

        export_log_btn = ctk.CTkButton(
            log_toggle, text="Exportar", width=72, height=24, font=ctk.CTkFont(size=10),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, command=self._export_error_log,
        )
        export_log_btn.grid(row=0, column=2, padx=4)
        add_tooltip(export_log_btn, "Salva o log de erros em um arquivo .txt.")

        clear_log_btn = ctk.CTkButton(
            log_toggle, text="Limpar", width=64, height=24, font=ctk.CTkFont(size=10),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, command=self._clear_error_log,
        )
        clear_log_btn.grid(row=0, column=3, padx=4)
        add_tooltip(clear_log_btn, "Limpa as mensagens exibidas no log de erros.")

        self._log_frame = ctk.CTkFrame(
            parent, corner_radius=CARD_RADIUS, fg_color=BG_CARD,
            border_width=1, border_color=BORDER_SUBTLE,
        )
        self._error_log = ctk.CTkTextbox(
            self._log_frame, height=74, font=ctk.CTkFont(family="Consolas", size=11),
            fg_color=BG_CARD_ALT,
        )
        self._error_log.pack(fill="both", expand=True, padx=10, pady=10)
        self._error_log.configure(state="disabled")

    def _on_query_enter(self, _event: Any = None) -> str:
        """Enter na caixa de busca dispara a busca (use Shift+Enter para nova linha)."""
        self._on_search()
        return "break"

    def _toggle_search_collapse(self) -> None:
        self._search_collapsed = not self._search_collapsed
        if self._search_collapsed:
            self._search_card._body.grid_remove()
            self._collapse_btn.configure(text="▼ Expandir")
        else:
            self._search_card._body.grid()
            self._collapse_btn.configure(text="▲ Recolher")

    def _schedule_filter(self) -> None:
        if self._filter_after_id:
            try:
                self.after_cancel(self._filter_after_id)
            except tk.TclError:
                pass
        self._filter_after_id = self.after(150, self._apply_filter)

    def _schedule_history_filter(self) -> None:
        if self._hist_filter_after_id:
            try:
                self.after_cancel(self._hist_filter_after_id)
            except tk.TclError:
                pass
        self._hist_filter_after_id = self.after(150, self._refresh_history_ui)

    def _toggle_log(self) -> None:
        if self._show_log.get():
            self._log_frame.grid(row=5, column=0, sticky="ew", pady=(6, 0))
        else:
            self._log_frame.grid_forget()

    # --- Página Explorar (Catálogo Nativo estilo Spotify / YT Music) ---

    def _build_explore_tab(self, parent: ctk.CTkFrame) -> None:
        parent.grid_columnconfigure(0, weight=1)
        parent.grid_rowconfigure(2, weight=1)

        top = ctk.CTkFrame(parent, fg_color=BG_CARD, corner_radius=CARD_RADIUS, border_width=1, border_color=BORDER_SUBTLE)
        top.grid(row=0, column=0, sticky="ew", pady=(0, 10))
        top.grid_columnconfigure(0, weight=1)

        head_row = ctk.CTkFrame(top, fg_color="transparent")
        head_row.grid(row=0, column=0, sticky="ew", padx=16, pady=(12, 6))
        head_row.grid_columnconfigure(0, weight=1)
        ctk.CTkLabel(
            head_row,
            text="Explorar Músicas, Playlists e Álbuns",
            font=ctk.CTkFont(size=16, weight="bold"),
            text_color=TEXT_PRIMARY,
            anchor="w",
        ).grid(row=0, column=0, sticky="w")
        ctk.CTkButton(
            head_row,
            text=" Navegador Web (Opcional)",
            image=ui_icon("globe", 13),
            compound="left",
            height=28,
            corner_radius=8,
            fg_color="transparent",
            border_width=1,
            border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY,
            font=ctk.CTkFont(size=11),
            command=lambda: self._open_explore_browser("ytm"),
        ).grid(row=0, column=1)

        search_row = ctk.CTkFrame(top, fg_color="transparent")
        search_row.grid(row=1, column=0, sticky="ew", padx=16, pady=(0, 14))
        search_row.grid_columnconfigure(0, weight=1)

        entry = ctk.CTkEntry(
            search_row,
            textvariable=self._catalog_query,
            height=38,
            corner_radius=10,
            fg_color=BG_CARD_ALT,
            border_color=BORDER_SUBTLE,
            placeholder_text="Digite artista, música, estilo ou nome de playlist (ex: Sertanejo 2026)...",
            font=ctk.CTkFont(size=13),
        )
        entry.grid(row=0, column=0, sticky="ew", padx=(0, 8))
        entry.bind("<Return>", lambda _e: self._run_catalog_search(self._catalog_query.get()))

        src_tabs = ctk.CTkFrame(search_row, fg_color="transparent")
        src_tabs.grid(row=0, column=1, padx=(0, 8))
        self._catalog_src_ytm_btn = ctk.CTkButton(
            src_tabs,
            text=" YT Music",
            image=ui_icon("ytmusic", 16),
            compound="left",
            width=106,
            height=38,
            corner_radius=10,
            font=ctk.CTkFont(size=12, weight="bold"),
            command=lambda: self._select_catalog_source("YouTube Music"),
        )
        self._catalog_src_ytm_btn.grid(row=0, column=0, padx=(0, 4))
        self._catalog_src_dz_btn = ctk.CTkButton(
            src_tabs,
            text=" Deezer",
            image=ui_icon("deezer", 16),
            compound="left",
            width=96,
            height=38,
            corner_radius=10,
            font=ctk.CTkFont(size=12, weight="bold"),
            command=lambda: self._select_catalog_source("Deezer"),
        )
        self._catalog_src_dz_btn.grid(row=0, column=1, padx=(0, 4))
        self._catalog_src_sp_btn = ctk.CTkButton(
            src_tabs,
            text=" Spotify",
            image=ui_icon("spotify", 16),
            compound="left",
            width=96,
            height=38,
            corner_radius=10,
            font=ctk.CTkFont(size=12, weight="bold"),
            command=lambda: self._select_catalog_source("Spotify (API)"),
        )
        self._catalog_src_sp_btn.grid(row=0, column=2)
        self._refresh_catalog_source_buttons()

        self._catalog_search_btn = ctk.CTkButton(
            search_row,
            text=" Buscar",
            image=ui_icon("search", 14, "#000000", "#000000"),
            compound="left",
            width=110,
            height=38,
            corner_radius=10,
            fg_color=SPOTIFY_GREEN,
            hover_color=SPOTIFY_GREEN_HOVER,
            text_color="#000000",
            font=ctk.CTkFont(size=13, weight="bold"),
            command=lambda: self._run_catalog_search(self._catalog_query.get()),
        )
        self._catalog_search_btn.grid(row=0, column=2)

        # Chips de filtro estilo Spotify
        filter_bar = ctk.CTkFrame(parent, fg_color="transparent")
        filter_bar.grid(row=1, column=0, sticky="ew", pady=(0, 8))
        self._catalog_filter_btns: Dict[str, ctk.CTkButton] = {}
        for idx, tab_name in enumerate(("Tudo", "Playlists", "Álbuns", "Músicas")):
            b = ctk.CTkButton(
                filter_bar,
                text=tab_name,
                height=28,
                corner_radius=14,
                width=90,
                font=ctk.CTkFont(size=11, weight="bold"),
                command=lambda n=tab_name: self._set_catalog_filter(n),
            )
            b.grid(row=0, column=idx, padx=(0, 6))
            self._catalog_filter_btns[tab_name] = b
        self._catalog_status_lbl = ctk.CTkLabel(
            filter_bar, text="", font=ctk.CTkFont(size=11), text_color=TEXT_MUTED
        )
        self._catalog_status_lbl.grid(row=0, column=4, padx=(10, 0))

        self._catalog_scroll = ctk.CTkScrollableFrame(
            parent, fg_color=BG_CARD, corner_radius=CARD_RADIUS, border_width=1, border_color=BORDER_SUBTLE
        )
        self._catalog_scroll.grid(row=2, column=0, sticky="nsew")
        self._catalog_scroll.grid_columnconfigure(0, weight=1)

        # Barra de Player em Streaming (aparece ao tocar playlist ou música sem baixar)
        self._stream_bar = ctk.CTkFrame(
            parent, fg_color=BG_CARD, corner_radius=12, border_width=1, border_color=SPOTIFY_GREEN
        )
        self._stream_bar.grid(row=3, column=0, sticky="ew", pady=(8, 0))
        self._stream_bar.grid_columnconfigure(0, weight=1)
        self._stream_lbl = ctk.CTkLabel(
            self._stream_bar,
            text="",
            font=ctk.CTkFont(size=12, weight="bold"),
            text_color=TEXT_PRIMARY,
            anchor="w",
        )
        self._stream_lbl.grid(row=0, column=0, sticky="ew", padx=(14, 10), pady=8)
        ctrl = ctk.CTkFrame(self._stream_bar, fg_color="transparent")
        ctrl.grid(row=0, column=1, padx=(0, 10), pady=6)
        ctk.CTkButton(
            ctrl, text="Anterior", width=68, height=26, corner_radius=7,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=11),
            command=self._play_stream_prev,
        ).grid(row=0, column=0, padx=(0, 4))
        self._stream_pause_btn = ctk.CTkButton(
            ctrl, text="Pausar", width=68, height=26, corner_radius=7,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
            text_color="#000000", font=ctk.CTkFont(size=11, weight="bold"),
            command=self._toggle_stream_pause,
        )
        self._stream_pause_btn.grid(row=0, column=1, padx=(0, 4))
        ctk.CTkButton(
            ctrl, text="Próxima", width=68, height=26, corner_radius=7,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=11),
            command=self._play_stream_next,
        ).grid(row=0, column=2, padx=(0, 4))
        ctk.CTkButton(
            ctrl, text="Parar", width=56, height=26, corner_radius=7,
            fg_color="transparent", border_width=1, border_color=ERROR_RED,
            text_color=ERROR_RED, font=ctk.CTkFont(size=11, weight="bold"),
            command=self._stop_stream_player,
        ).grid(row=0, column=3)
        self._stream_bar.grid_remove()

        self.after(120, lambda: self._set_catalog_filter("Tudo"))

    def _has_custom_spotify_api(self) -> bool:
        return bool(
            self._spotify_api_enabled.get()
            and self._spotify_client_id.get().strip()
            and self._spotify_client_secret.get().strip()
        )

    def _refresh_catalog_source_buttons(self) -> None:
        has_sp = self._has_custom_spotify_api()
        cur = self._catalog_source.get()
        if cur == "Spotify (API)" and not has_sp:
            cur = "YouTube Music"
            self._catalog_source.set(cur)
        is_yt = cur == "YouTube Music"
        is_dz = cur == "Deezer"
        is_sp = cur == "Spotify (API)"
        yt_btn = getattr(self, "_catalog_src_ytm_btn", None)
        dz_btn = getattr(self, "_catalog_src_dz_btn", None)
        sp_btn = getattr(self, "_catalog_src_sp_btn", None)
        if yt_btn is not None:
            yt_btn.configure(
                fg_color=("#FFE4E6", "#3D1118") if is_yt else "transparent",
                border_width=1,
                border_color="#FF0033" if is_yt else BORDER_SUBTLE,
                text_color=TEXT_PRIMARY if is_yt else TEXT_MUTED,
            )
        if dz_btn is not None:
            dz_btn.configure(
                fg_color=("#F3E8FF", "#2D1245") if is_dz else "transparent",
                border_width=1,
                border_color="#A238FF" if is_dz else BORDER_SUBTLE,
                text_color=TEXT_PRIMARY if is_dz else TEXT_MUTED,
            )
        if sp_btn is not None:
            if has_sp:
                sp_btn.grid()
                sp_btn.configure(
                    fg_color=("#DCFCE7", "#0F3420") if is_sp else "transparent",
                    border_width=1,
                    border_color=SPOTIFY_GREEN if is_sp else BORDER_SUBTLE,
                    text_color=TEXT_PRIMARY if is_sp else TEXT_MUTED,
                )
            else:
                sp_btn.grid_remove()

    def _select_catalog_source(self, source_name: str) -> None:
        if source_name == "Spotify (API)" and not self._has_custom_spotify_api():
            self._show_toast("Configure sua API do Spotify (conta Premium) em Configurações para ativar o Spotify.", tone="warn")
            return
        self._catalog_source.set(source_name)
        self._refresh_catalog_source_buttons()
        q = self._catalog_query.get().strip()
        if q:
            self._run_catalog_search(q)
        else:
            self._catalog_detail_item = None
            self._catalog_result = None
            self._render_catalog_results()

    def _set_catalog_filter(self, tab_name: str) -> None:
        self._catalog_filter.set(tab_name)
        for name, btn in getattr(self, "_catalog_filter_btns", {}).items():
            if name == tab_name:
                btn.configure(fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER, text_color="#000000", border_width=0)
            else:
                btn.configure(fg_color="transparent", hover_color=BG_NAV_HOVER, text_color=TEXT_PRIMARY, border_width=1, border_color=BORDER_SUBTLE)
        self._render_catalog_results()

    def _run_catalog_search(self, raw_query: str) -> None:
        q = (raw_query or "").strip()
        if not q:
            return
        cur_src = self._catalog_source.get()
        has_custom_spotify = self._has_custom_spotify_api()
        use_spotify = cur_src == "Spotify (API)" and has_custom_spotify
        use_deezer = cur_src == "Deezer"
        if cur_src == "Spotify (API)" and not has_custom_spotify:
            self._show_toast("Informe sua API do Spotify em Configurações para buscar no Spotify (usando Deezer/YT Music).", tone="warn")
            self._catalog_source.set("YouTube Music")
            self._refresh_catalog_source_buttons()

        self._catalog_query.set(q)
        self._catalog_detail_item = None
        self._catalog_search_btn.configure(state="disabled", text="Buscando...")
        src_lbl = "Spotify" if use_spotify else ("Deezer" if use_deezer else "YouTube Music")
        self._catalog_status_lbl.configure(text=f"Buscando '{q}' ({src_lbl})...")

        cid = self._spotify_client_id.get().strip()
        csec = self._spotify_client_secret.get().strip()

        def _bg() -> None:
            if use_spotify:
                res = SPOTIFY_API.search_catalog(q, cid, csec)
            elif use_deezer:
                res = DEEZER_API.search_catalog(q)
            else:
                res = NATIVE_YTDL.search_catalog(q)
            def _ui() -> None:
                self._catalog_search_btn.configure(state="normal", text=" Buscar")
                if res is None:
                    self._catalog_status_lbl.configure(text=f"Falha ao buscar em {src_lbl}.")
                    self._show_toast(
                        "Falha na API do Spotify (requer conta Premium) — use Deezer ou YT Music"
                        if use_spotify else f"Falha na busca ({src_lbl})",
                        tone="error",
                    )
                    return
                self._catalog_result = res
                self._catalog_status_lbl.configure(
                    text=f"{src_lbl}: {len(res.playlists)} playlist(s) · {len(res.albums)} álbum(ns) · {len(res.songs)} música(s)"
                )
                self._render_catalog_results()
            self.after(0, _ui)

        threading.Thread(target=_bg, daemon=True).start()

    def _load_catalog_thumb(self, url: Optional[str], size: Tuple[int, int], target_label: ctk.CTkLabel) -> None:
        if not url:
            return
        def _bg() -> None:
            try:
                pil = self._disk_cover_cache.get(url)
                if pil is None:
                    r = requests.get(
                        url,
                        timeout=8,
                        headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"},
                    )
                    if r.ok and r.content:
                        pil = Image.open(io.BytesIO(r.content)).convert("RGBA")
                        self._disk_cover_cache.put(url, pil)
                if pil is None:
                    return
                resized = round_corners(pil.convert("RGBA").resize(size, Image.Resampling.LANCZOS), radius=10)
                def _apply(im: Image.Image = resized) -> None:
                    if not target_label.winfo_exists():
                        return
                    img = ctk.CTkImage(light_image=im, dark_image=im, size=size)
                    self._catalog_img_refs.append(img)
                    target_label._beatsync_img = img  # evita garbage collection
                    target_label.configure(image=img, text="")
                self.after(0, _apply)
            except Exception as exc:
                LOGGER.log("CAPA", f"Falha ao carregar capa {url}: {exc}")
        self._cover_executor.submit(_bg)

    def _open_catalog_item(self, item: CatalogItem) -> None:
        if item.kind in ("playlist", "album"):
            self._catalog_detail_item = item
            self._catalog_detail_url = item.url
            self._catalog_detail_songs = []
            self._catalog_status_lbl.configure(text=f"Carregando músicas de '{item.title}'...")
            self._render_catalog_detail_loading(item)

            def _bg() -> None:
                try:
                    target_url = item.url
                    if "open.spotify.com/" in target_url:
                        songs = SPOTIFY_API.fetch_collection_tracks(
                            target_url,
                            self._spotify_client_id.get().strip(),
                            self._spotify_client_secret.get().strip(),
                        )
                    elif is_deezer_url(target_url):
                        _, songs = DEEZER_API.fetch_collection_tracks(target_url)
                    else:
                        if item.kind == "album" and item.browse_id:
                            resolved = NATIVE_YTDL.resolve_album_playlist_url(item.browse_id)
                            if not resolved:
                                self.after(0, lambda: self._show_toast("Não foi possível abrir este álbum", tone="warn"))
                                return
                            target_url = resolved
                        songs = fetch_youtube_songs(target_url, clean_titles=self._clean_yt_titles.get())
                    def _ui() -> None:
                        self._catalog_detail_url = target_url
                        self._catalog_detail_songs = songs
                        self._catalog_status_lbl.configure(text=f"{len(songs)} faixa(s) em '{item.title}'")
                        self._render_catalog_results()
                    self.after(0, _ui)
                except Exception as exc:
                    self.after(0, lambda e=str(exc): self._show_toast(f"Erro ao abrir: {e}", tone="error"))

            threading.Thread(target=_bg, daemon=True).start()
        else:
            self._load_url_into_download(item.url)

    def _close_catalog_detail(self) -> None:
        self._catalog_detail_item = None
        self._catalog_detail_url = None
        self._catalog_detail_songs = []
        self._render_catalog_results()

    def _mci_cmd(self, cmd: str) -> str:
        try:
            import ctypes
            buf = ctypes.create_unicode_buffer(256)
            ctypes.windll.winmm.mciSendStringW(cmd, buf, 255, 0)
            return buf.value
        except Exception:
            return ""

    def _stop_stream_player(self) -> None:
        self._stream_gen += 1
        self._stream_playing = False
        self._stream_paused = False
        self._mci_cmd("stop beatsync_stream")
        self._mci_cmd("close beatsync_stream")
        bar = getattr(self, "_stream_bar", None)
        if bar is not None:
            bar.grid_remove()
        gbar = getattr(self, "_global_stream_ctrl", None)
        if gbar is not None:
            gbar.grid_remove()

    def _toggle_stream_pause(self) -> None:
        if not self._stream_playing:
            return
        if self._stream_paused:
            self._mci_cmd("resume beatsync_stream")
            self._stream_paused = False
        else:
            self._mci_cmd("pause beatsync_stream")
            self._stream_paused = True
        btn = getattr(self, "_stream_pause_btn", None)
        if btn is not None:
            btn.configure(text="Retomar" if self._stream_paused else "Pausar")
        gbtn = getattr(self, "_global_pause_btn", None)
        if gbtn is not None:
            gbtn.configure(text="Retomar" if self._stream_paused else "Pausar")

    def _play_stream_next(self) -> None:
        if not self._stream_queue:
            return
        nxt = self._stream_index + 1
        if nxt < len(self._stream_queue):
            self._play_stream_at(nxt)
        else:
            self._stop_stream_player()

    def _play_stream_prev(self) -> None:
        if not self._stream_queue:
            return
        prv = max(0, self._stream_index - 1)
        self._play_stream_at(prv)

    def _play_stream_queue(self, items: List[Tuple[str, str, Optional[str], int]], start_index: int = 0) -> None:
        if not items:
            return
        self._stream_queue = list(items)
        self._play_stream_at(max(0, min(start_index, len(items) - 1)))

    def _play_stream_at(self, index: int) -> None:
        if not (0 <= index < len(self._stream_queue)):
            return
        self._stream_gen += 1
        my_gen = self._stream_gen
        self._stream_index = index
        title, artist, video_id, duration_sec = self._stream_queue[index]
        self._mci_cmd("stop beatsync_stream")
        self._mci_cmd("close beatsync_stream")
        self._stream_playing = True
        self._stream_paused = False
        self._update_stream_bar(f"Carregando: {title} — {artist}", loading=True)
        self._set_status(f"Carregando áudio de '{title}'...")

        def _bg() -> None:
            try:
                import tempfile
                self._stream_slot = 1 - self._stream_slot
                tmp_file = Path(tempfile.gettempdir()) / f"beatsync_stream_{self._stream_slot}.mp3"
                res = NATIVE_YTDL.download_song_turbo(
                    title=title,
                    artist=artist or "YouTube Music",
                    album="Streaming",
                    target_path=tmp_file,
                    file_format="mp3",
                    bitrate="128k",
                    duration_sec=duration_sec,
                    video_id=video_id,
                    normalize_volume=False,
                    sponsor_block=False,
                    embed_cover=False,
                    download_lyrics=False,
                )
                if my_gen != self._stream_gen:
                    return
                if res and res.is_file():
                    def _start_mci(p: Path = res) -> None:
                        if my_gen != self._stream_gen:
                            return
                        self._mci_cmd("stop beatsync_stream")
                        self._mci_cmd("close beatsync_stream")
                        self._mci_cmd(f'open "{str(p)}" type mpegvideo alias beatsync_stream')
                        self._mci_cmd("play beatsync_stream")
                        pos_info = f"[{index + 1}/{len(self._stream_queue)}] " if len(self._stream_queue) > 1 else ""
                        self._update_stream_bar(f"{pos_info}{title} — {artist}", loading=False)
                        self._set_status(f"Tocando: {title} — {artist}")
                        self._poll_stream_end(my_gen)
                    self.after(0, _start_mci)
                else:
                    def _fail() -> None:
                        if my_gen != self._stream_gen:
                            return
                        self._show_toast(f"Áudio indisponível para '{title}'", tone="warn")
                        if len(self._stream_queue) > 1 and index + 1 < len(self._stream_queue):
                            self._play_stream_at(index + 1)
                        else:
                            self._stop_stream_player()
                    self.after(0, _fail)
            except Exception as exc:
                self.after(0, lambda e=str(exc): self._show_toast(f"Erro no player: {e}", tone="error"))

        threading.Thread(target=_bg, daemon=True).start()

    def _poll_stream_end(self, gen: int) -> None:
        if gen != self._stream_gen or not self._stream_playing:
            return
        if not self._stream_paused:
            mode = self._mci_cmd("status beatsync_stream mode").strip().lower()
            if mode == "stopped":
                self._play_stream_next()
                return
        self.after(1000, lambda g=gen: self._poll_stream_end(g))

    def _update_stream_bar(self, text: str, loading: bool = False) -> None:
        bar = getattr(self, "_stream_bar", None)
        lbl = getattr(self, "_stream_lbl", None)
        pbtn = getattr(self, "_stream_pause_btn", None)
        if bar is None or lbl is None:
            return
        lbl.configure(text=text)
        if pbtn is not None:
            pbtn.configure(text="Pausar", state="disabled" if loading else "normal")
        bar.grid()
        gbar = getattr(self, "_global_stream_ctrl", None)
        gbtn = getattr(self, "_global_pause_btn", None)
        if gbtn is not None:
            gbtn.configure(text="Pausar", state="disabled" if loading else "normal")
        if gbar is not None:
            gbar.grid()

    def _play_local_preview_by_video(self, title: str, artist: str, video_id: Optional[str] = None, duration_sec: int = 0) -> None:
        self._play_stream_queue([(title, artist or "YouTube Music", video_id, duration_sec)], start_index=0)

    def _render_catalog_detail_loading(self, item: CatalogItem) -> None:
        host = getattr(self, "_catalog_scroll", None)
        if host is None:
            return
        for w in host.winfo_children():
            w.destroy()
        ctk.CTkLabel(
            host,
            text=f"Carregando músicas de '{item.title}'...",
            font=ctk.CTkFont(size=13, weight="bold"),
            text_color=TEXT_MUTED,
        ).grid(row=0, column=0, padx=20, pady=40)

    def _load_url_into_download(self, url: str) -> None:
        self._catalog_detail_item = None
        self._catalog_detail_url = None
        self._catalog_detail_songs = []
        self._switch_page("Download")
        self._query_text.delete("1.0", "end")
        self._query_text.insert("1.0", url)
        self._update_sync_button_state()
        if not self._is_downloading:
            self.after(60, self._on_search)

    def _render_catalog_results(self) -> None:
        host = getattr(self, "_catalog_scroll", None)
        if host is None:
            return
        for w in host.winfo_children():
            w.destroy()
        self._catalog_img_refs.clear()

        # Visualização interna da Playlist / Álbum selecionada (antes de ir para Download)
        detail = self._catalog_detail_item
        if detail is not None:
            top_d = ctk.CTkFrame(host, fg_color=BG_ROW, corner_radius=12, border_width=1, border_color=BORDER_SUBTLE)
            top_d.grid(row=0, column=0, sticky="ew", padx=12, pady=(12, 10))
            top_d.grid_columnconfigure(1, weight=1)

            th = ctk.CTkLabel(top_d, text="", width=92, height=92, fg_color=BG_CARD_ALT, corner_radius=8)
            th.grid(row=0, column=0, padx=12, pady=12)
            self._load_catalog_thumb(detail.cover_url, (92, 92), th)

            info_d = ctk.CTkFrame(top_d, fg_color="transparent")
            info_d.grid(row=0, column=1, sticky="ew", padx=(0, 12), pady=10)
            ctk.CTkLabel(
                info_d, text=detail.title, font=ctk.CTkFont(size=15, weight="bold"), text_color=TEXT_PRIMARY, anchor="w"
            ).grid(row=0, column=0, sticky="w")
            ctk.CTkLabel(
                info_d,
                text=f"{len(self._catalog_detail_songs)} música(s) · {detail.subtitle}",
                font=ctk.CTkFont(size=11),
                text_color=TEXT_MUTED,
                anchor="w",
            ).grid(row=1, column=0, sticky="w", pady=(2, 8))

            btn_d = ctk.CTkFrame(info_d, fg_color="transparent")
            btn_d.grid(row=2, column=0, sticky="w")
            ctk.CTkButton(
                btn_d,
                text="Voltar",
                height=30,
                width=74,
                corner_radius=8,
                fg_color="transparent",
                border_width=1,
                border_color=BORDER_SUBTLE,
                text_color=TEXT_PRIMARY,
                command=self._close_catalog_detail,
            ).grid(row=0, column=0, padx=(0, 8))
            detail_queue = [
                (
                    s.name,
                    s.artist or "YouTube Music",
                    extract_video_id_from_url(getattr(s, "url", "") or ""),
                    int(getattr(s, "duration", 0) or 0),
                )
                for s in self._catalog_detail_songs
            ]
            ctk.CTkButton(
                btn_d,
                text="Tocar Playlist",
                image=ui_icon("play", 13, "#000000", "#000000"),
                compound="left",
                height=30,
                corner_radius=8,
                fg_color=SPOTIFY_GREEN,
                hover_color=SPOTIFY_GREEN_HOVER,
                text_color="#000000",
                font=ctk.CTkFont(size=12, weight="bold"),
                command=lambda q=detail_queue: self._play_stream_queue(q, start_index=0),
            ).grid(row=0, column=1, padx=(0, 8))
            ctk.CTkButton(
                btn_d,
                text=f"Baixar ({len(self._catalog_detail_songs)})",
                image=ui_icon("download", 13, SPOTIFY_GREEN, SPOTIFY_GREEN),
                compound="left",
                height=30,
                corner_radius=8,
                fg_color="transparent",
                border_width=1,
                border_color=SPOTIFY_GREEN,
                text_color=TEXT_PRIMARY,
                font=ctk.CTkFont(size=12, weight="bold"),
                command=lambda u=(self._catalog_detail_url or detail.url): self._load_url_into_download(u),
            ).grid(row=0, column=2)

            for idx, s in enumerate(self._catalog_detail_songs, 1):
                r = ctk.CTkFrame(host, fg_color=BG_ROW, corner_radius=8, border_width=1, border_color=BORDER_SUBTLE)
                r.grid(row=idx, column=0, sticky="ew", padx=12, pady=2)
                r.grid_columnconfigure(1, weight=1)
                ctk.CTkLabel(
                    r, text=f"{idx:02d}", width=28, font=ctk.CTkFont(size=11, weight="bold"), text_color=TEXT_MUTED
                ).grid(row=0, column=0, padx=(8, 4), pady=8)
                mc = ctk.CTkFrame(r, fg_color="transparent")
                mc.grid(row=0, column=1, sticky="ew", pady=4)
                ctk.CTkLabel(
                    mc, text=s.name, font=ctk.CTkFont(size=12, weight="bold"), text_color=TEXT_PRIMARY, anchor="w"
                ).grid(row=0, column=0, sticky="w")
                dur_t = format_duration(getattr(s, "duration", 0) or 0)
                sub_t = f"{s.artist}" + (f" · {dur_t}" if dur_t else "")
                ctk.CTkLabel(
                    mc, text=sub_t, font=ctk.CTkFont(size=11), text_color=TEXT_MUTED, anchor="w"
                ).grid(row=1, column=0, sticky="w")
                ctk.CTkButton(
                    r,
                    text="Tocar",
                    width=74,
                    height=26,
                    corner_radius=7,
                    fg_color="transparent",
                    border_width=1,
                    border_color=SPOTIFY_GREEN,
                    text_color=SPOTIFY_GREEN,
                    font=ctk.CTkFont(size=11, weight="bold"),
                    command=lambda q=detail_queue, i=(idx - 1): self._play_stream_queue(q, start_index=i),
                ).grid(row=0, column=2, padx=(6, 10))
            return

        res = self._catalog_result
        if res is None:
            cur_home = self._catalog_source.get()
            if cur_home == "Spotify (API)" and self._has_custom_spotify_api():
                featured_list = OFFICIAL_SPOTIFY_PLAYLISTS[:10]
                section_title = " Oficiais Spotify Brasil"
                section_icon = ui_icon("spotify", 18)
            elif cur_home == "Deezer":
                featured_list = OFFICIAL_DEEZER_PLAYLISTS[:10]
                section_title = " Oficiais Deezer Brasil"
                section_icon = ui_icon("deezer", 18)
            else:
                featured_list = OFFICIAL_YTM_PLAYLISTS[:10]
                section_title = " Oficiais YouTube Music Brasil"
                section_icon = ui_icon("ytmusic", 18)
            ctk.CTkLabel(
                host,
                text=section_title,
                image=section_icon,
                compound="left",
                font=ctk.CTkFont(size=15, weight="bold"),
                text_color=TEXT_PRIMARY,
                anchor="w",
            ).grid(row=0, column=0, sticky="w", padx=14, pady=(12, 6))

            off_grid = ctk.CTkFrame(host, fg_color="transparent")
            off_grid.grid(row=1, column=0, sticky="ew", padx=10, pady=(0, 10))
            for c in range(5):
                off_grid.grid_columnconfigure(c, weight=1, uniform="offpl")

            for i, pl in enumerate(featured_list):
                r_idx, c_idx = divmod(i, 5)
                card = ctk.CTkFrame(
                    off_grid,
                    fg_color=BG_CARD,
                    corner_radius=12,
                    border_width=1,
                    border_color=BORDER_SUBTLE,
                )
                card.grid(row=r_idx, column=c_idx, sticky="nsew", padx=5, pady=5)
                card.grid_columnconfigure(0, weight=1)

                img_lbl = ctk.CTkLabel(
                    card,
                    text="OFICIAL",
                    height=110,
                    fg_color=BG_CARD_ALT,
                    corner_radius=8,
                    text_color=SPOTIFY_GREEN,
                    font=ctk.CTkFont(size=11, weight="bold"),
                    cursor="hand2",
                )
                img_lbl.grid(row=0, column=0, sticky="ew", padx=8, pady=(8, 6))
                img_lbl.bind("<Button-1>", lambda _e, it=pl: self._open_catalog_item(it))
                if pl.cover_url:
                    self._load_catalog_thumb(pl.cover_url, (116, 116), img_lbl)

                title_lbl = ctk.CTkLabel(
                    card,
                    text=pl.title,
                    font=ctk.CTkFont(size=12, weight="bold"),
                    text_color=TEXT_PRIMARY,
                    anchor="w",
                    wraplength=150,
                    justify="left",
                    cursor="hand2",
                )
                title_lbl.grid(row=1, column=0, sticky="ew", padx=8)
                title_lbl.bind("<Button-1>", lambda _e, it=pl: self._open_catalog_item(it))

                ctk.CTkLabel(
                    card,
                    text=pl.subtitle,
                    font=ctk.CTkFont(size=10),
                    text_color=TEXT_MUTED,
                    anchor="w",
                ).grid(row=2, column=0, sticky="ew", padx=8, pady=(2, 8))

            ctk.CTkLabel(
                host,
                text="Explorar por estilo",
                font=ctk.CTkFont(size=15, weight="bold"),
                text_color=TEXT_PRIMARY,
                anchor="w",
            ).grid(row=2, column=0, sticky="w", padx=14, pady=(8, 8))

            grid = ctk.CTkFrame(host, fg_color="transparent")
            grid.grid(row=3, column=0, sticky="ew", padx=12, pady=(0, 14))
            for c in range(4):
                grid.grid_columnconfigure(c, weight=1, uniform="genre")

            genres = [
                ("Sertanejo 2026", "Lançamentos & Ao Vivo", "Sertanejo 2026", "#1DB954"),
                ("Modão Raiz", "Viola & Clássicos", "Modão Sertanejo Raiz", "#D97706"),
                ("Pagode & Samba", "Roda & Churrasco", "Pagode 2026", "#E11D48"),
                ("Funk Hits", "Baile & Mandelão", "Funk 2026", "#A855F7"),
                ("Pop Brasil", "Hits Nacionais", "Pop Brasil 2026", "#38BDF8"),
                ("Eletrônica", "Club & House", "Eletronica 2026", "#14B8A6"),
                ("Rock Clássico", "Guitarras & Hinos", "Rock Classico", "#EF4444"),
                ("Gospel", "Louvor & Adoração", "Louvor Gospel 2026", "#60A5FA"),
            ]
            for i, (label, subtitle, q_val, accent_hex) in enumerate(genres):
                r_idx, c_idx = divmod(i, 4)
                card = ctk.CTkFrame(
                    grid,
                    fg_color=BG_CARD,
                    corner_radius=12,
                    border_width=1,
                    border_color=BORDER_SUBTLE,
                    height=68,
                    cursor="hand2",
                )
                card.grid(row=r_idx, column=c_idx, sticky="ew", padx=6, pady=6)
                card.grid_propagate(False)
                card.grid_columnconfigure(1, weight=1)
                card.grid_rowconfigure(0, weight=1)

                accent_bar = ctk.CTkFrame(card, width=4, height=34, corner_radius=2, fg_color=accent_hex)
                accent_bar.grid(row=0, column=0, padx=(12, 10), pady=16, sticky="ns")

                txt_box = ctk.CTkFrame(card, fg_color="transparent")
                txt_box.grid(row=0, column=1, sticky="ew", padx=(0, 10))
                t_lbl = ctk.CTkLabel(
                    txt_box, text=label, anchor="w",
                    font=ctk.CTkFont(size=13, weight="bold"), text_color=TEXT_PRIMARY,
                )
                t_lbl.grid(row=0, column=0, sticky="w")
                s_lbl = ctk.CTkLabel(
                    txt_box, text=subtitle, anchor="w",
                    font=ctk.CTkFont(size=10), text_color=TEXT_MUTED,
                )
                s_lbl.grid(row=1, column=0, sticky="w")

                def _bind_genre_click(widget, q=q_val, frame=card, acc=accent_hex):
                    widget.bind("<Button-1>", lambda _e, qq=q: self._run_catalog_search(qq))
                    widget.bind("<Enter>", lambda _e, f=frame, a=acc: f.configure(fg_color=BG_CARD_ALT, border_color=a))
                    widget.bind("<Leave>", lambda _e, f=frame: f.configure(fg_color=BG_CARD, border_color=BORDER_SUBTLE))

                for w_item in (card, accent_bar, txt_box, t_lbl, s_lbl):
                    _bind_genre_click(w_item)
            return

        active_tab = self._catalog_filter.get()
        row_cursor = 0

        def _render_card_grid(section_title: str, items: List[CatalogItem], badge_text: str) -> None:
            nonlocal row_cursor
            if not items:
                return
            ctk.CTkLabel(
                host,
                text=section_title,
                font=ctk.CTkFont(size=15, weight="bold"),
                text_color=TEXT_PRIMARY,
                anchor="w",
            ).grid(row=row_cursor, column=0, sticky="w", padx=14, pady=(12, 6))
            row_cursor += 1

            grid = ctk.CTkFrame(host, fg_color="transparent")
            grid.grid(row=row_cursor, column=0, sticky="ew", padx=10, pady=(0, 10))
            cols = 4
            for c in range(cols):
                grid.grid_columnconfigure(c, weight=1, uniform=f"cat_{row_cursor}")
            row_cursor += 1

            for idx, it in enumerate(items[:8 if active_tab == "Tudo" else 40]):
                r_i, c_i = divmod(idx, cols)
                card = ctk.CTkFrame(grid, fg_color=BG_ROW, corner_radius=10, border_width=1, border_color=BORDER_SUBTLE)
                card.grid(row=r_i, column=c_i, sticky="nsew", padx=5, pady=5)
                card.grid_columnconfigure(0, weight=1)

                thumb = ctk.CTkLabel(card, text="", width=116, height=116, fg_color=BG_CARD_ALT, corner_radius=8)
                thumb.grid(row=0, column=0, padx=10, pady=(10, 6))
                self._load_catalog_thumb(it.cover_url, (116, 116), thumb)

                ctk.CTkLabel(
                    card,
                    text=it.title[:44] + ("..." if len(it.title) > 44 else ""),
                    font=ctk.CTkFont(size=12, weight="bold"),
                    text_color=TEXT_PRIMARY,
                    wraplength=150,
                    justify="left",
                    anchor="w",
                ).grid(row=1, column=0, sticky="ew", padx=10)
                ctk.CTkLabel(
                    card,
                    text=(it.subtitle or badge_text)[:42],
                    font=ctk.CTkFont(size=10),
                    text_color=TEXT_MUTED,
                    anchor="w",
                ).grid(row=2, column=0, sticky="ew", padx=10, pady=(2, 6))
                ctk.CTkButton(
                    card,
                    text="Ver músicas",
                    height=26,
                    corner_radius=7,
                    fg_color=SPOTIFY_GREEN,
                    hover_color=SPOTIFY_GREEN_HOVER,
                    text_color="#000000",
                    font=ctk.CTkFont(size=11, weight="bold"),
                    command=lambda item=it: self._open_catalog_item(item),
                ).grid(row=3, column=0, sticky="ew", padx=10, pady=(0, 10))

        if active_tab in ("Tudo", "Playlists"):
            _render_card_grid("Playlists", res.playlists, "Playlist")

        if active_tab in ("Tudo", "Álbuns"):
            _render_card_grid("Álbuns", res.albums, "Álbum")

        if active_tab in ("Tudo", "Músicas") and res.songs:
            ctk.CTkLabel(
                host,
                text="Músicas",
                font=ctk.CTkFont(size=15, weight="bold"),
                text_color=TEXT_PRIMARY,
                anchor="w",
            ).grid(row=row_cursor, column=0, sticky="w", padx=14, pady=(12, 6))
            row_cursor += 1

            for it in res.songs:
                row = ctk.CTkFrame(host, fg_color=BG_ROW, corner_radius=9, border_width=1, border_color=BORDER_SUBTLE)
                row.grid(row=row_cursor, column=0, sticky="ew", padx=12, pady=3)
                row.grid_columnconfigure(1, weight=1)
                row_cursor += 1

                th = ctk.CTkLabel(row, text="", width=42, height=42, fg_color=BG_CARD_ALT, corner_radius=6)
                th.grid(row=0, column=0, padx=(8, 10), pady=6)
                self._load_catalog_thumb(it.cover_url, (42, 42), th)

                meta = ctk.CTkFrame(row, fg_color="transparent")
                meta.grid(row=0, column=1, sticky="ew", pady=4)
                ctk.CTkLabel(
                    meta, text=it.title, font=ctk.CTkFont(size=12, weight="bold"), text_color=TEXT_PRIMARY, anchor="w"
                ).grid(row=0, column=0, sticky="w")
                ctk.CTkLabel(
                    meta, text=it.subtitle, font=ctk.CTkFont(size=11), text_color=TEXT_MUTED, anchor="w"
                ).grid(row=1, column=0, sticky="w")

                ctk.CTkButton(
                    row,
                    text="Prévia",
                    width=66,
                    height=28,
                    corner_radius=7,
                    fg_color="transparent",
                    border_width=1,
                    border_color=SPOTIFY_GREEN,
                    text_color=SPOTIFY_GREEN,
                    font=ctk.CTkFont(size=11, weight="bold"),
                    command=lambda item=it: self._play_local_preview_by_video(
                        item.title, item.subtitle.split("•")[0].strip(), item.video_id, item.duration_sec
                    ),
                ).grid(row=0, column=2, padx=(8, 4))
                ctk.CTkButton(
                    row,
                    text="Carregar",
                    width=80,
                    height=28,
                    corner_radius=7,
                    fg_color=SPOTIFY_GREEN,
                    hover_color=SPOTIFY_GREEN_HOVER,
                    text_color="#000000",
                    font=ctk.CTkFont(size=11, weight="bold"),
                    command=lambda item=it: self._open_catalog_item(item),
                ).grid(row=0, column=3, padx=(0, 10))

    # --- Página Fila & Sync ---

    def _build_queue_sync_tab(self, parent: ctk.CTkFrame) -> None:
        parent.grid_columnconfigure(0, weight=1)
        parent.grid_rowconfigure(0, weight=1)
        parent.grid_rowconfigure(1, weight=1)

        q_card = self._section(
            parent,
            "Fila de Playlists (Download em lote)",
            "Adicione várias URLs para baixar automaticamente uma após a outra.",
        )
        q_card.grid(row=0, column=0, sticky="nsew", pady=(0, 10))
        qbody = q_card._body
        qbody.grid_rowconfigure(1, weight=1)

        q_add_row = ctk.CTkFrame(qbody, fg_color="transparent")
        q_add_row.grid(row=0, column=0, sticky="ew", pady=(0, 8))
        q_add_row.grid_columnconfigure(0, weight=1)
        self._queue_entry = ctk.CTkEntry(
            q_add_row, placeholder_text="Cole uma URL de playlist do Spotify...",
            fg_color=BG_CARD_ALT, border_color=BORDER_SUBTLE,
        )
        self._queue_entry.grid(row=0, column=0, sticky="ew", padx=(0, 8))
        add_q_btn = ctk.CTkButton(q_add_row, text="Adicionar", width=88, command=self._add_entry_to_queue)
        add_q_btn.grid(row=0, column=1, padx=(0, 6))
        add_tooltip(add_q_btn, "Adiciona a URL digitada ao final da fila de playlists.")

        self._run_queue_btn = ctk.CTkButton(
            q_add_row, text="Processar fila", width=116,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER, command=self._start_playlist_queue,
        )
        self._run_queue_btn.grid(row=0, column=2, padx=(0, 6))
        add_tooltip(self._run_queue_btn, "Baixa todas as playlists da fila automaticamente, uma após a outra.")

        clr_q_btn = ctk.CTkButton(
            q_add_row, text="Limpar", width=68, fg_color="transparent",
            border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_MUTED,
            command=self._clear_playlist_queue,
        )
        clr_q_btn.grid(row=0, column=3)
        add_tooltip(clr_q_btn, "Remove todos os itens da fila.")

        self._queue_list = ctk.CTkScrollableFrame(qbody, label_text="", fg_color="transparent")
        self._queue_list.grid(row=1, column=0, sticky="nsew")
        self._queue_list.grid_columnconfigure(0, weight=1)
        ctk.CTkCheckBox(
            qbody, text="Suspender o PC automaticamente ao concluir a fila (com aviso de 30s)",
            variable=self._sleep_on_finish, font=ctk.CTkFont(size=11), command=self._persist_settings,
        ).grid(row=2, column=0, sticky="w", pady=(8, 0))
        self._refresh_queue_ui()

        s_card = self._section(
            parent,
            "Playlists Salvas (Sincronização rápida)",
            "Salve suas playlists favoritas para baixar apenas as músicas novas com 1 clique.",
        )
        s_card.grid(row=1, column=0, sticky="nsew")
        sbody = s_card._body
        sbody.grid_rowconfigure(0, weight=1)

        self._sync_list = ctk.CTkScrollableFrame(sbody, label_text="", fg_color="transparent")
        self._sync_list.grid(row=0, column=0, sticky="nsew")
        self._sync_list.grid_columnconfigure(0, weight=1)
        self._refresh_sync_ui()

    # --- Página Ferramentas ---

    def _build_tools_tab(self, parent: ctk.CTkFrame) -> None:
        parent.grid_columnconfigure(0, weight=1)

        # Card 1: Corrigir Tags e Capas de MP3s antigos
        meta_card = self._section(
            parent,
            "Corrigir Tags e Capas de Músicas Antigas",
            "Seleciona uma pasta de arquivos já baixados (MP3/M4A/FLAC) e preenche metadados e capa oficial do Spotify.",
        )
        meta_card.grid(row=0, column=0, sticky="ew", pady=(0, 12))
        mbody = meta_card._body

        self._meta_folder_var = tk.StringVar(value=self._output_dir.get())
        self._meta_pioneer_cover_var = tk.BooleanVar(value=True)

        m_row = ctk.CTkFrame(mbody, fg_color="transparent")
        m_row.grid(row=0, column=0, sticky="ew", pady=(0, 8))
        m_row.grid_columnconfigure(0, weight=1)
        ctk.CTkEntry(
            m_row, textvariable=self._meta_folder_var, fg_color=BG_CARD_ALT, border_color=BORDER_SUBTLE
        ).grid(row=0, column=0, sticky="ew", padx=(0, 8))
        ctk.CTkButton(
            m_row, text="Escolher pasta", width=116, command=self._pick_meta_folder
        ).grid(row=0, column=1)

        ctk.CTkCheckBox(
            mbody,
            text="Otimizar capa embutida para Pioneer (JPEG 500×500 baseline)",
            variable=self._meta_pioneer_cover_var,
        ).grid(row=1, column=0, sticky="w", pady=(0, 10))

        self._fix_meta_btn = ctk.CTkButton(
            mbody, text="Corrigir tags e capas", width=180, height=34, corner_radius=17,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
            font=ctk.CTkFont(size=12, weight="bold"), command=self._on_fix_folder_tags,
        )
        self._fix_meta_btn.grid(row=2, column=0, sticky="w")
        add_tooltip(self._fix_meta_btn, "Busca a capa e metadados oficiais no Spotify para cada música da pasta.")

        # Card 2: Conta Spotify (Músicas Curtidas e Playlists Privadas)
        acct_card = self._section(
            parent,
            "Conta Spotify (Músicas Curtidas & Playlists Privadas)",
            "Conecte sua conta via navegador (OAuth) para carregar suas Músicas Curtidas ou todas as suas playlists.",
        )
        acct_card.grid(row=1, column=0, sticky="ew", pady=(0, 12))
        abody = acct_card._body

        acct_btns = ctk.CTkFrame(abody, fg_color="transparent")
        acct_btns.grid(row=0, column=0, sticky="w")
        saved_btn = ctk.CTkButton(
            acct_btns, text="  Carregar Músicas Curtidas", image=ui_icon("heart", 14, "#FFFFFF", "#FFFFFF"), compound="left", width=215, height=34, corner_radius=8,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
            font=ctk.CTkFont(size=12, weight="bold"),
            command=lambda: self._on_load_spotify_account("saved"),
        )
        saved_btn.grid(row=0, column=0, padx=(0, 10))
        add_tooltip(saved_btn, "Abre o login do Spotify no navegador (na 1ª vez) e carrega suas músicas curtidas.")

        all_pl_btn = ctk.CTkButton(
            acct_btns, text="  Todas as Minhas Playlists", image=ui_icon("queue", 14), compound="left", width=215, height=34, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, font=ctk.CTkFont(size=12, weight="bold"),
            command=lambda: self._on_load_spotify_account("all-user-playlists"),
        )
        all_pl_btn.grid(row=0, column=1)
        add_tooltip(all_pl_btn, "Carrega todas as playlists públicas e privadas da sua conta Spotify.")

        ctk.CTkLabel(
            abody,
            text="Dica: o login é feito direto no site oficial do Spotify — o BeatSync nunca pede sua senha.",
            font=ctk.CTkFont(size=11), text_color=TEXT_MUTED, anchor="w",
        ).grid(row=1, column=0, sticky="w", pady=(10, 0))

        # Card 3: Manutenção e Backup
        maint_card = self._section(
            parent,
            "Manutenção & Backup",
            "Exporte/importe suas configurações e playlists salvas de Sync, ou limpe o cache de capas.",
        )
        maint_card.grid(row=2, column=0, sticky="ew")
        mtbody = maint_card._body

        mt_btns = ctk.CTkFrame(mtbody, fg_color="transparent")
        mt_btns.grid(row=0, column=0, sticky="w", pady=(0, 8))
        ctk.CTkButton(
            mt_btns, text="Exportar backup (.json)", width=165, height=32, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, command=self._on_export_backup,
        ).grid(row=0, column=0, padx=(0, 8))
        ctk.CTkButton(
            mt_btns, text="Importar backup (.json)", width=165, height=32, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, command=self._on_import_backup,
        ).grid(row=0, column=1, padx=(0, 8))
        ctk.CTkButton(
            mt_btns, text="Limpar cache de capas", width=155, height=32, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, command=self._on_clear_cover_cache,
        ).grid(row=0, column=2)

        self._cache_stats_label = ctk.CTkLabel(
            mtbody, text="", font=ctk.CTkFont(size=11), text_color=TEXT_MUTED, anchor="w"
        )
        self._cache_stats_label.grid(row=1, column=0, sticky="w")
        self._refresh_cache_stats()

    def _refresh_cache_stats(self) -> None:
        if not hasattr(self, "_cache_stats_label"):
            return
        count, mb = self._disk_cover_cache.get_stats()
        self._cache_stats_label.configure(
            text=f"Cache de capas em disco: {count} miniatura(s) · {mb:.2f} MB"
        )

    def _on_clear_cover_cache(self) -> None:
        removed = self._disk_cover_cache.clear()
        self._cover_cache.clear()
        self._refresh_cache_stats()
        self._show_toast(f"✓ Cache limpo ({removed} arquivo(s) removido(s))")

    def _on_export_backup(self) -> None:
        self._persist_settings()
        path = filedialog.asksaveasfilename(
            title="Exportar backup do BeatSync",
            defaultextension=".json",
            initialfile="beatsync-backup.json",
            filetypes=[("Backup JSON", "*.json")],
        )
        if not path:
            return
        payload = {
            "settings": load_settings(),
            "saved_playlists": load_saved_playlists(),
            "history": load_history(),
        }
        try:
            Path(path).write_text(json.dumps(payload, indent=2, ensure_ascii=False), encoding="utf-8")
            self._show_toast("✓ Backup exportado com sucesso")
        except OSError as exc:
            messagebox.showerror("Erro ao exportar backup", str(exc))

    def _on_import_backup(self) -> None:
        path = filedialog.askopenfilename(
            title="Importar backup do BeatSync",
            filetypes=[("Backup JSON", "*.json"), ("Todos", "*.*")],
        )
        if not path:
            return
        try:
            data = json.loads(Path(path).read_text(encoding="utf-8"))
            if not isinstance(data, dict):
                raise ValueError("Formato de backup inválido.")
            if isinstance(data.get("settings"), dict):
                save_settings(data["settings"])
            if isinstance(data.get("saved_playlists"), list):
                SYNC_FILE.write_text(
                    json.dumps(data["saved_playlists"], indent=2, ensure_ascii=False), encoding="utf-8"
                )
            if isinstance(data.get("history"), list):
                HISTORY_FILE.write_text(
                    json.dumps(data["history"], indent=2, ensure_ascii=False), encoding="utf-8"
                )
            self._refresh_sync_ui()
            self._refresh_history_ui()
            self._show_toast("✓ Backup restaurado! Reinicie para aplicar todas as configurações.")
        except Exception as exc:
            messagebox.showerror("Erro ao importar backup", str(exc))

    def _pick_meta_folder(self) -> None:
        path = filedialog.askdirectory(
            title="Escolher pasta com músicas para corrigir tags/capas",
            initialdir=self._meta_folder_var.get().strip() or DEFAULT_OUTPUT,
        )
        if path:
            self._meta_folder_var.set(path)

    def _on_fix_folder_tags(self) -> None:
        if self._is_downloading:
            messagebox.showinfo("Aguarde", "Aguarde a operação atual terminar.")
            return
        folder = Path(self._meta_folder_var.get().strip())
        if not folder.is_dir():
            messagebox.showwarning("Pasta inválida", "Escolha uma pasta existente com arquivos de áudio.")
            return
        opt_cover = self._meta_pioneer_cover_var.get()
        self._cancel_event.clear()
        self._set_busy(True)
        self._overall_progress.set(0)
        self._overall_label.configure(text="Corrigindo tags e capas...")
        self._set_status(f"Corrigindo metadados em {folder.name}...")

        def worker() -> None:
            if not self._ensure_spotdl(show_error=False, update_status=False):
                self._progress_queue.put({"type": "download_error", "message": "[Tags] Falha ao inicializar SpotDL."})
                self._progress_queue.put({"type": "tools_done", "fixed": 0, "failed": 1})
                return
            def on_step(done: int, total: int, fname: str) -> None:
                self._progress_queue.put({
                    "type": "tools_progress", "done": done, "total": total, "name": fname,
                })

            try:
                fixed, failed = fix_folder_metadata(
                    folder=folder,
                    optimize_pioneer_cover=opt_cover,
                    progress_cb=on_step,
                    cancel_event=self._cancel_event,
                )
                self._progress_queue.put({"type": "tools_done", "fixed": fixed, "failed": failed})
            except Exception as exc:
                self._progress_queue.put({"type": "download_error", "message": f"[Tags] {exc}"})
                self._progress_queue.put({"type": "tools_done", "fixed": 0, "failed": 1})

        threading.Thread(target=worker, daemon=True).start()

    def _on_load_spotify_account(self, query_key: str) -> None:
        if self._is_downloading:
            messagebox.showinfo("Aguarde", "Aguarde a operação atual terminar.")
            return
        self._switch_page("Download")
        self._set_busy(True)
        self._start_indeterminate_progress()
        label = "Músicas Curtidas" if query_key == "saved" else "Suas Playlists"
        self._overall_label.configure(text=f"Conectando conta Spotify ({label})...")
        self._set_status(f"Autenticando no Spotify ({label})...")

        def worker() -> None:
            try:
                settings = self._build_downloader_settings()
                with self._spotdl_lock:
                    self._spotdl = Spotdl(
                        client_id=DEFAULT_CONFIG["client_id"],
                        client_secret=DEFAULT_CONFIG["client_secret"],
                        user_auth=True,
                        headless=False,
                        downloader_settings=settings,
                    )
                    self._spotdl.downloader.progress_handler = ProgressHandler(
                        simple_tui=True, update_callback=self._on_progress_update, web_ui=True,
                    )
                st = self._spotdl.downloader.settings
                songs = get_simple_songs(
                    [query_key],
                    use_ytm_data=st["ytm_data"],
                    playlist_numbering=st["playlist_numbering"],
                    album_type=st["album_type"],
                    playlist_retain_track_cover=st["playlist_retain_track_cover"],
                )
                if not songs:
                    self._progress_queue.put({"type": "search_error", "message": f"Nenhuma faixa encontrada em {label}."})
                else:
                    self._progress_queue.put({"type": "songs", "songs": songs})
                    self._progress_queue.put({"type": "status", "message": f"{len(songs)} música(s) carregada(s) de {label}"})
            except Exception as exc:
                self._progress_queue.put({"type": "search_error", "message": str(exc)})
            finally:
                self._progress_queue.put({"type": "idle"})

        threading.Thread(target=worker, daemon=True).start()

    # --- Página Biblioteca (Músicas & Pastas Baixadas) ---

    def _build_library_tab(self, parent: ctk.CTkFrame) -> None:
        parent.grid_columnconfigure(0, weight=1)
        parent.grid_rowconfigure(1, weight=1)

        self._lib_selected_folder: str = "__ALL__"
        self._lib_search_var = tk.StringVar(value="")
        self._lib_folders_data: List[Tuple[str, Path, List[Path], int]] = []
        self._lib_track_vars: Dict[Path, tk.BooleanVar] = {}

        top = ctk.CTkFrame(parent, fg_color=BG_CARD, corner_radius=12, border_width=1, border_color=BORDER_SUBTLE)
        top.grid(row=0, column=0, sticky="ew", pady=(0, 10))
        top.grid_columnconfigure(0, weight=1)

        hdr = ctk.CTkFrame(top, fg_color="transparent")
        hdr.grid(row=0, column=0, sticky="ew", padx=14, pady=10)
        hdr.grid_columnconfigure(0, weight=1)

        title_col = ctk.CTkFrame(hdr, fg_color="transparent")
        title_col.grid(row=0, column=0, sticky="w")
        ctk.CTkLabel(
            title_col, text="Biblioteca Baixada (Pastas & Músicas)",
            font=ctk.CTkFont(size=15, weight="bold"), text_color=TEXT_PRIMARY,
        ).grid(row=0, column=0, sticky="w")
        self._lib_summary_lbl = ctk.CTkLabel(
            title_col, text="Escaneando pasta de destino...",
            font=ctk.CTkFont(size=11), text_color=TEXT_MUTED,
        )
        self._lib_summary_lbl.grid(row=1, column=0, sticky="w")

        hdr_btns = ctk.CTkFrame(hdr, fg_color="transparent")
        hdr_btns.grid(row=0, column=1, sticky="e")
        ctk.CTkButton(
            hdr_btns, text=" Atualizar", image=ui_icon("sync", 14), compound="left",
            height=30, width=96, corner_radius=8, fg_color="transparent",
            border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            font=ctk.CTkFont(size=11, weight="bold"), command=self._refresh_library_tab,
        ).grid(row=0, column=0, padx=(0, 6))
        ctk.CTkButton(
            hdr_btns, text=" Abrir pasta", image=ui_icon("folder", 14), compound="left",
            height=30, width=106, corner_radius=8, fg_color="transparent",
            border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            font=ctk.CTkFont(size=11, weight="bold"), command=self._open_output_folder,
        ).grid(row=0, column=1)

        body = ctk.CTkFrame(parent, fg_color="transparent")
        body.grid(row=1, column=0, sticky="nsew")
        body.grid_columnconfigure(0, weight=1, minsize=250)
        body.grid_columnconfigure(1, weight=3)
        body.grid_rowconfigure(0, weight=1)

        # Painel esquerdo: Pastas / Playlists
        left_card = ctk.CTkFrame(body, fg_color=BG_CARD, corner_radius=12, border_width=1, border_color=BORDER_SUBTLE)
        left_card.grid(row=0, column=0, sticky="nsew", padx=(0, 10))
        left_card.grid_columnconfigure(0, weight=1)
        left_card.grid_rowconfigure(1, weight=1)
        ctk.CTkLabel(
            left_card, text="Pastas & Playlists", font=ctk.CTkFont(size=13, weight="bold"),
            text_color=TEXT_PRIMARY, anchor="w",
        ).grid(row=0, column=0, sticky="ew", padx=12, pady=(10, 6))
        self._lib_folders_list = ctk.CTkScrollableFrame(left_card, label_text="", fg_color="transparent")
        self._lib_folders_list.grid(row=1, column=0, sticky="nsew", padx=6, pady=(0, 8))
        self._lib_folders_list.grid_columnconfigure(0, weight=1)

        # Painel direito: Músicas da pasta
        right_card = ctk.CTkFrame(body, fg_color=BG_CARD, corner_radius=12, border_width=1, border_color=BORDER_SUBTLE)
        right_card.grid(row=0, column=1, sticky="nsew")
        right_card.grid_columnconfigure(0, weight=1)
        right_card.grid_rowconfigure(2, weight=1)

        rtop = ctk.CTkFrame(right_card, fg_color="transparent")
        rtop.grid(row=0, column=0, sticky="ew", padx=12, pady=(10, 6))
        rtop.grid_columnconfigure(0, weight=1)
        self._lib_folder_title = ctk.CTkLabel(
            rtop, text="Todas as Músicas", font=ctk.CTkFont(size=14, weight="bold"),
            text_color=TEXT_PRIMARY, anchor="w",
        )
        self._lib_folder_title.grid(row=0, column=0, sticky="w")
        self._lib_delete_folder_btn = ctk.CTkButton(
            rtop, text="Apagar pasta inteira", height=28, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=ERROR_RED,
            text_color=ERROR_RED, hover_color="#3B1518",
            font=ctk.CTkFont(size=11, weight="bold"),
            command=self._delete_selected_library_folder,
        )
        self._lib_delete_folder_btn.grid(row=0, column=1, sticky="e")

        rbar = ctk.CTkFrame(right_card, fg_color="transparent")
        rbar.grid(row=1, column=0, sticky="ew", padx=12, pady=(0, 6))
        rbar.grid_columnconfigure(0, weight=1)
        search_entry = ctk.CTkEntry(
            rbar, textvariable=self._lib_search_var, height=30, corner_radius=8,
            fg_color=BG_CARD_ALT, border_color=BORDER_SUBTLE,
            placeholder_text="Filtrar músicas baixadas...",
        )
        search_entry.grid(row=0, column=0, sticky="ew", padx=(0, 8))
        self._lib_search_var.trace_add("write", lambda *_: self._render_library_tracks())

        ctk.CTkButton(
            rbar, text="Todas", width=62, height=28, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, font=ctk.CTkFont(size=11),
            command=lambda: self._toggle_all_library_tracks(True),
        ).grid(row=0, column=1, padx=(0, 4))
        ctk.CTkButton(
            rbar, text="Nenhuma", width=72, height=28, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, font=ctk.CTkFont(size=11),
            command=lambda: self._toggle_all_library_tracks(False),
        ).grid(row=0, column=2, padx=(0, 6))
        self._lib_delete_sel_btn = ctk.CTkButton(
            rbar, text="Apagar selecionadas (0)", height=28, corner_radius=8,
            fg_color=ERROR_RED, hover_color="#B91C1C", text_color="#FFFFFF",
            font=ctk.CTkFont(size=11, weight="bold"), state="disabled",
            command=self._delete_selected_library_tracks,
        )
        self._lib_delete_sel_btn.grid(row=0, column=3)

        self._lib_tracks_list = ctk.CTkScrollableFrame(right_card, label_text="", fg_color="transparent")
        self._lib_tracks_list.grid(row=2, column=0, sticky="nsew", padx=8, pady=(0, 8))
        self._lib_tracks_list.grid_columnconfigure(0, weight=1)

        self._refresh_library_tab()

    def _refresh_library_tab(self) -> None:
        if not hasattr(self, "_lib_folders_list"):
            return
        audio_exts = {".mp3", ".m4a", ".flac", ".ogg", ".opus", ".wav"}
        root_dir = Path(self._output_dir.get().strip() or ".").expanduser()
        folders_map: Dict[str, Tuple[Path, List[Path], int]] = {}
        all_files: List[Path] = []
        total_bytes = 0

        if root_dir.exists() and root_dir.is_dir():
            for dirpath, _dirnames, filenames in os.walk(root_dir):
                cur = Path(dirpath)
                audio_in_dir = [
                    cur / fn for fn in sorted(filenames)
                    if Path(fn).suffix.lower() in audio_exts
                ]
                if not audio_in_dir:
                    continue
                sz = 0
                for p in audio_in_dir:
                    try:
                        sz += p.stat().st_size
                    except OSError:
                        pass
                rel = str(cur.relative_to(root_dir)) if cur != root_dir else "(Raiz)"
                folders_map[rel] = (cur, audio_in_dir, sz)
                all_files.extend(audio_in_dir)
                total_bytes += sz

        self._lib_folders_data = [
            (name, path, files, sz)
            for name, (path, files, sz) in sorted(folders_map.items(), key=lambda x: x[0].lower())
        ]
        total_mb = total_bytes / (1024 * 1024)
        self._lib_summary_lbl.configure(
            text=f"{len(all_files)} música(s) em {len(self._lib_folders_data)} pasta(s) · {total_mb:.1f} MB ({root_dir})"
        )

        if self._lib_selected_folder != "__ALL__" and self._lib_selected_folder not in folders_map:
            self._lib_selected_folder = "__ALL__"

        for w in self._lib_folders_list.winfo_children():
            w.destroy()

        def make_folder_row(row_idx: int, key: str, label: str, count: int, sz_bytes: int, deletable: bool) -> None:
            selected = self._lib_selected_folder == key
            row = ctk.CTkFrame(
                self._lib_folders_list,
                fg_color=BG_NAV_ACTIVE if selected else BG_CARD_ALT,
                corner_radius=8,
                border_width=1,
                border_color=SPOTIFY_GREEN if selected else BORDER_SUBTLE,
            )
            row.grid(row=row_idx, column=0, sticky="ew", pady=3, padx=2)
            row.grid_columnconfigure(0, weight=1)

            mb = sz_bytes / (1024 * 1024)
            btn = ctk.CTkButton(
                row,
                text=f"{label}\n{count} música(s) · {mb:.1f} MB",
                anchor="w",
                fg_color="transparent",
                hover_color=BG_NAV_HOVER,
                text_color=SPOTIFY_GREEN if selected else TEXT_PRIMARY,
                font=ctk.CTkFont(size=11, weight="bold" if selected else "normal"),
                height=44,
                command=lambda k=key: self._select_library_folder(k),
            )
            btn.grid(row=0, column=0, sticky="ew", padx=(4, 2), pady=2)
            if deletable:
                ctk.CTkButton(
                    row, text="X", width=28, height=28, corner_radius=6,
                    fg_color="transparent", hover_color="#3B1518",
                    text_color=ERROR_RED, font=ctk.CTkFont(size=11, weight="bold"),
                    command=lambda k=key: self._delete_library_folder_by_key(k),
                ).grid(row=0, column=1, padx=(0, 6))

        make_folder_row(0, "__ALL__", "Todas as Músicas", len(all_files), total_bytes, False)
        for i, (name, _p, files, sz) in enumerate(self._lib_folders_data, start=1):
            make_folder_row(i, name, name, len(files), sz, name != "(Raiz)")

        self._render_library_tracks()

    def _select_library_folder(self, key: str) -> None:
        self._lib_selected_folder = key
        self._refresh_library_tab()

    def _get_visible_library_tracks(self) -> List[Path]:
        if self._lib_selected_folder == "__ALL__":
            files = [f for _n, _p, fl, _s in self._lib_folders_data for f in fl]
        else:
            files = []
            for name, _p, fl, _s in self._lib_folders_data:
                if name == self._lib_selected_folder:
                    files = list(fl)
                    break
        q = self._lib_search_var.get().strip().lower()
        if q:
            files = [f for f in files if q in f.name.lower() or q in f.parent.name.lower()]
        return files

    def _update_library_sel_count(self) -> None:
        n = sum(1 for v in self._lib_track_vars.values() if v.get())
        self._lib_delete_sel_btn.configure(
            text=f"Apagar selecionadas ({n})",
            state="normal" if n > 0 else "disabled",
        )

    def _toggle_all_library_tracks(self, checked: bool) -> None:
        for v in self._lib_track_vars.values():
            v.set(checked)
        self._update_library_sel_count()

    def _render_library_tracks(self) -> None:
        if not hasattr(self, "_lib_tracks_list"):
            return
        for w in self._lib_tracks_list.winfo_children():
            w.destroy()
        self._lib_track_vars.clear()

        can_del_folder = self._lib_selected_folder not in ("__ALL__", "(Raiz)")
        self._lib_delete_folder_btn.configure(state="normal" if can_del_folder else "disabled")
        self._lib_folder_title.configure(
            text="Todas as Músicas" if self._lib_selected_folder == "__ALL__" else self._lib_selected_folder
        )

        files = self._get_visible_library_tracks()
        if not files:
            ctk.CTkLabel(
                self._lib_tracks_list, text="Nenhuma música baixada encontrada.",
                font=ctk.CTkFont(size=12), text_color=TEXT_MUTED,
            ).grid(row=0, column=0, pady=30)
            self._update_library_sel_count()
            return

        for idx, fpath in enumerate(files[:300]):
            var = tk.BooleanVar(value=False)
            self._lib_track_vars[fpath] = var
            row = ctk.CTkFrame(self._lib_tracks_list, fg_color=BG_CARD_ALT, corner_radius=8)
            row.grid(row=idx, column=0, sticky="ew", pady=2, padx=2)
            row.grid_columnconfigure(1, weight=1)

            cb = ctk.CTkCheckBox(
                row, text="", variable=var, width=22,
                command=self._update_library_sel_count,
            )
            cb.grid(row=0, column=0, padx=(8, 4), pady=6)

            try:
                mb = fpath.stat().st_size / (1024 * 1024)
            except OSError:
                mb = 0.0
            sub = f"{fpath.parent.name} · {mb:.1f} MB"
            info = ctk.CTkFrame(row, fg_color="transparent")
            info.grid(row=0, column=1, sticky="ew", pady=4)
            ctk.CTkLabel(
                info, text=fpath.stem, anchor="w",
                font=ctk.CTkFont(size=12, weight="bold"), text_color=TEXT_PRIMARY,
            ).grid(row=0, column=0, sticky="w")
            ctk.CTkLabel(
                info, text=sub, anchor="w",
                font=ctk.CTkFont(size=10), text_color=TEXT_MUTED,
            ).grid(row=1, column=0, sticky="w")

            ctk.CTkButton(
                row, text="Tocar", width=56, height=26, corner_radius=6,
                fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
                text_color="#000000", font=ctk.CTkFont(size=11, weight="bold"),
                command=lambda p=fpath: open_file_default(str(p)),
            ).grid(row=0, column=2, padx=(4, 4))
            ctk.CTkButton(
                row, text="Apagar", width=62, height=26, corner_radius=6,
                fg_color="transparent", border_width=1, border_color=ERROR_RED,
                text_color=ERROR_RED, hover_color="#3B1518",
                font=ctk.CTkFont(size=11, weight="bold"),
                command=lambda p=fpath: self._delete_library_files([p]),
            ).grid(row=0, column=3, padx=(0, 8))

        if len(files) > 300:
            ctk.CTkLabel(
                self._lib_tracks_list,
                text=f"Mostrando 300 de {len(files)} músicas. Use o filtro acima para refinar.",
                font=ctk.CTkFont(size=11), text_color=TEXT_MUTED,
            ).grid(row=301, column=0, pady=8)

        self._update_library_sel_count()

    def _delete_library_files(self, paths: List[Path]) -> None:
        if not paths:
            return
        msg = (
            f"Apagar permanentemente '{paths[0].name}' do computador?"
            if len(paths) == 1
            else f"Apagar permanentemente {len(paths)} música(s) selecionada(s) do computador?"
        )
        if not messagebox.askyesno("Confirmar exclusão", msg):
            return
        removed = 0
        for p in paths:
            try:
                p.unlink(missing_ok=True)
                lrc = p.with_suffix(".lrc")
                if lrc.exists():
                    lrc.unlink(missing_ok=True)
                removed += 1
            except OSError:
                pass
        self._show_toast(f"{removed} música(s) apagada(s).", tone="ok")
        self._refresh_library_tab()

    def _delete_selected_library_tracks(self) -> None:
        targets = [p for p, v in self._lib_track_vars.items() if v.get()]
        self._delete_library_files(targets)

    def _delete_selected_library_folder(self) -> None:
        if self._lib_selected_folder not in ("__ALL__", "(Raiz)"):
            self._delete_library_folder_by_key(self._lib_selected_folder)

    def _delete_library_folder_by_key(self, folder_key: str) -> None:
        target = next((item for item in self._lib_folders_data if item[0] == folder_key), None)
        if not target:
            return
        name, fpath, files, _sz = target
        if not messagebox.askyesno(
            "Apagar pasta inteira",
            f"Apagar permanentemente a pasta '{name}' e todas as {len(files)} música(s) dentro dela?\n\n{fpath}",
        ):
            return
        try:
            shutil.rmtree(fpath)
            self._show_toast(f"Pasta '{name}' apagada ({len(files)} músicas).", tone="ok")
        except Exception as exc:
            messagebox.showerror("Erro ao apagar pasta", str(exc))
        self._refresh_library_tab()

    # --- Página Histórico ---

    def _build_history_tab(self, parent: ctk.CTkFrame) -> None:
        parent.grid_columnconfigure(0, weight=1)
        parent.grid_rowconfigure(0, weight=1)

        h_card = self._section(parent, "Histórico de buscas", "Reutilize ou busque novamente playlists recentes.")
        h_card.grid(row=0, column=0, sticky="nsew")
        hbody = h_card._body
        hbody.grid_rowconfigure(1, weight=1)

        top = ctk.CTkFrame(hbody, fg_color="transparent")
        top.grid(row=0, column=0, sticky="ew", pady=(0, 8))
        top.grid_columnconfigure(0, weight=1)
        hist_filter = ctk.CTkEntry(
            top, textvariable=self._history_filter, height=30, corner_radius=8,
            fg_color=BG_CARD_ALT, border_color=BORDER_SUBTLE,
            placeholder_text="Filtrar histórico por nome ou link...",
        )
        hist_filter.grid(row=0, column=0, sticky="ew", padx=(0, 8))
        self._history_filter.trace_add("write", lambda *_: self._schedule_history_filter())
        clr_h_btn = ctk.CTkButton(
            top, text="Limpar histórico", width=120, height=28, font=ctk.CTkFont(size=11),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, command=self._on_clear_history,
        )
        clr_h_btn.grid(row=0, column=1, sticky="e")
        add_tooltip(clr_h_btn, "Apaga todas as entradas do histórico de buscas.")

        self._history_list = ctk.CTkScrollableFrame(hbody, label_text="", fg_color="transparent")
        self._history_list.grid(row=1, column=0, sticky="nsew")
        self._history_list.grid_columnconfigure(0, weight=1)
        self._refresh_history_ui()

    # --- Página Configurações ---

    def _build_settings_tab(self, parent: ctk.CTkFrame) -> None:
        parent.grid_columnconfigure(0, weight=1)
        parent.grid_rowconfigure(1, weight=1)

        # Cabeçalho + barra de filtro por categoria (fixa no topo)
        hdr = ctk.CTkFrame(parent, fg_color="transparent")
        hdr.grid(row=0, column=0, sticky="ew", padx=2, pady=(0, 10))
        hdr.grid_columnconfigure(0, weight=1)

        title_row = ctk.CTkFrame(hdr, fg_color="transparent")
        title_row.grid(row=0, column=0, sticky="ew", pady=(0, 8))
        title_row.grid_columnconfigure(0, weight=1)
        ctk.CTkLabel(
            title_row,
            text="Configurações",
            font=ctk.CTkFont(size=18, weight="bold"),
            text_color=TEXT_PRIMARY,
            anchor="w",
        ).grid(row=0, column=0, sticky="w")
        ctk.CTkButton(
            title_row,
            text="Salvar e aplicar",
            height=30,
            corner_radius=15,
            fg_color=SPOTIFY_GREEN,
            hover_color=SPOTIFY_GREEN_HOVER,
            text_color="#000000",
            font=ctk.CTkFont(size=11, weight="bold"),
            command=self._apply_settings,
        ).grid(row=0, column=1, sticky="e")

        cat_bar = ctk.CTkFrame(hdr, fg_color="transparent")
        cat_bar.grid(row=1, column=0, sticky="w")
        self._settings_cat_btns: dict[str, ctk.CTkButton] = {}
        self._settings_sections: list[tuple[str, ctk.CTkFrame]] = []
        cat_defs = [
            ("all", "Todas"),
            ("audio", "Áudio & Download"),
            ("storage", "Armazenamento"),
            ("accounts", "Contas & API"),
            ("system", "Sistema & OTA"),
        ]

        def _select_settings_cat(cat_key: str) -> None:
            for k, b in self._settings_cat_btns.items():
                active = k == cat_key
                b.configure(
                    fg_color=SPOTIFY_GREEN if active else BG_CARD_ALT,
                    text_color="#000000" if active else TEXT_PRIMARY,
                    hover_color=SPOTIFY_GREEN_HOVER if active else BORDER_SUBTLE,
                )
            for sec_cat, frame in self._settings_sections:
                if cat_key == "all" or sec_cat == cat_key:
                    frame.grid()
                else:
                    frame.grid_remove()

        for idx, (ck, clabel) in enumerate(cat_defs):
            active = ck == "all"
            cb = ctk.CTkButton(
                cat_bar,
                text=clabel,
                height=28,
                corner_radius=14,
                font=ctk.CTkFont(size=11, weight="bold"),
                fg_color=SPOTIFY_GREEN if active else BG_CARD_ALT,
                hover_color=SPOTIFY_GREEN_HOVER if active else BORDER_SUBTLE,
                text_color="#000000" if active else TEXT_PRIMARY,
                command=lambda k=ck: _select_settings_cat(k),
            )
            cb.grid(row=0, column=idx, padx=(0, 6))
            self._settings_cat_btns[ck] = cb

        scroll = ctk.CTkScrollableFrame(parent, label_text="", fg_color="transparent")
        scroll.grid(row=1, column=0, sticky="nsew")
        scroll.grid_columnconfigure(0, weight=1)

        presets_card = self._section(
            scroll,
            "Perfis rápidos (Presets)",
            "Aplique um conjunto pronto de configurações com 1 clique.",
        )
        presets_card.grid(row=0, column=0, sticky="ew", pady=(0, 10))
        self._settings_sections.append(("audio", presets_card))
        p_row = ctk.CTkFrame(presets_card._body, fg_color="transparent")
        p_row.grid(row=0, column=0, sticky="ew")
        for idx, preset_name in enumerate(PRESETS):
            btn = ctk.CTkButton(
                p_row, text=preset_name, height=32, corner_radius=8,
                font=ctk.CTkFont(size=11, weight="bold"),
                fg_color=BG_CARD_ALT, hover_color=SPOTIFY_GREEN, text_color=TEXT_PRIMARY,
                command=lambda n=preset_name: self._apply_preset(n),
            )
            btn.grid(row=0, column=idx, padx=(0, 8), pady=2)
            add_tooltip(btn, f"Aplica automaticamente o perfil '{preset_name}'.")

        storage = self._section(scroll, "Armazenamento e Nome dos Arquivos", "Onde e como salvar as músicas.")
        storage.grid(row=1, column=0, sticky="ew", pady=(0, 10))
        self._settings_sections.append(("storage", storage))
        sbody = storage._body
        dir_frame = ctk.CTkFrame(sbody, fg_color="transparent")
        dir_frame.grid(row=0, column=0, sticky="ew", pady=(0, 8))
        dir_frame.grid_columnconfigure(0, weight=1)
        ctk.CTkEntry(
            dir_frame, textvariable=self._output_dir, fg_color=BG_CARD_ALT, border_color=BORDER_SUBTLE
        ).grid(row=0, column=0, sticky="ew", padx=(0, 8))
        ctk.CTkButton(dir_frame, text="Escolher", width=80, command=self._pick_output_dir).grid(row=0, column=1, padx=(0, 6))
        ctk.CTkButton(dir_frame, text="Abrir", width=70, command=self._open_output_folder).grid(row=0, column=2)

        layout_grid = ctk.CTkFrame(sbody, fg_color="transparent")
        layout_grid.grid(row=1, column=0, sticky="ew", pady=(0, 6))
        ctk.CTkLabel(layout_grid, text="Estrutura de pastas:", font=ctk.CTkFont(size=12)).grid(
            row=0, column=0, sticky="w", padx=(0, 8), pady=2
        )
        ctk.CTkOptionMenu(
            layout_grid, variable=self._output_layout, values=FOLDER_LAYOUTS, width=240,
            command=lambda _c: self._on_quick_options_change(),
        ).grid(row=0, column=1, sticky="w", pady=2)

        ctk.CTkLabel(layout_grid, text="Ordem do nome:", font=ctk.CTkFont(size=12)).grid(
            row=1, column=0, sticky="w", padx=(0, 8), pady=(6, 2)
        )
        ctk.CTkOptionMenu(
            layout_grid, variable=self._name_format, values=NAME_FORMATS, width=240,
            command=lambda _c: self._on_quick_options_change(),
        ).grid(row=1, column=1, sticky="w", pady=(6, 2))

        ctk.CTkLabel(layout_grid, text="Padronização de títulos:", font=ctk.CTkFont(size=12)).grid(
            row=2, column=0, sticky="w", padx=(0, 8), pady=(6, 2)
        )
        ctk.CTkOptionMenu(
            layout_grid, variable=self._title_case, values=TITLE_CASE_MODES, width=240,
            command=lambda _c: self._on_title_case_change(),
        ).grid(row=2, column=1, sticky="w", pady=(6, 2))

        ctk.CTkCheckBox(
            sbody, text="Adicionar número da faixa no início do nome (ex: 01. Música - Artista)",
            variable=self._playlist_numbering, command=self._on_quick_options_change,
        ).grid(row=2, column=0, sticky="w", pady=(6, 4))

        ctk.CTkCheckBox(
            sbody, text="Nomes seguros para Pioneer / FAT32 (somente ASCII, sem acentos/emojis)",
            variable=self._restrict_filenames, command=self._on_quick_options_change,
        ).grid(row=3, column=0, sticky="w", pady=(2, 8))

        self._layout_preview = ctk.CTkLabel(
            sbody, text="", font=ctk.CTkFont(size=11), text_color=TEXT_MUTED,
            wraplength=680, justify="left", anchor="w",
        )
        self._layout_preview.grid(row=4, column=0, sticky="ew")
        self._output_dir.trace_add("write", lambda *_: (self._update_layout_preview(), self._update_config_summary()))
        self._update_layout_preview()

        audio = self._section(scroll, "Download, Áudio e Pioneer Pro", "Qualidade, normalização, capas e letras.")
        audio.grid(row=2, column=0, sticky="ew", pady=(0, 10))
        self._settings_sections.append(("audio", audio))
        abody = audio._body

        mode_row = ctk.CTkFrame(abody, fg_color="transparent")
        mode_row.grid(row=0, column=0, sticky="ew", pady=(0, 8))
        ctk.CTkLabel(mode_row, text="Ordem de Download:", font=ctk.CTkFont(size=12)).grid(
            row=0, column=0, padx=(0, 8), sticky="w"
        )
        ctk.CTkOptionMenu(
            mode_row, variable=self._download_mode, values=DOWNLOAD_MODES, width=280,
            command=lambda _c: self._on_quick_options_change(),
        ).grid(row=0, column=1, sticky="w")

        fmt_row = ctk.CTkFrame(abody, fg_color="transparent")
        fmt_row.grid(row=1, column=0, sticky="w", pady=(0, 8))
        ctk.CTkLabel(fmt_row, text="Formato / Bitrate:", font=ctk.CTkFont(size=12)).grid(
            row=0, column=0, padx=(0, 8), sticky="w"
        )
        ctk.CTkOptionMenu(
            fmt_row, variable=self._format, values=FORMATS, width=100,
            command=lambda _c: self._on_format_or_bitrate_change(),
        ).grid(row=0, column=1, padx=(0, 8))
        ctk.CTkOptionMenu(
            fmt_row, variable=self._bitrate, values=BITRATES, width=110,
            command=lambda _c: self._on_format_or_bitrate_change(),
        ).grid(row=0, column=2)

        self._thread_row = ctk.CTkFrame(abody, fg_color="transparent")
        self._thread_row.grid(row=2, column=0, sticky="ew", pady=(0, 6))
        ctk.CTkLabel(self._thread_row, text="Simultâneos:", font=ctk.CTkFont(size=12)).grid(
            row=0, column=0, padx=(0, 8), sticky="w"
        )
        ctk.CTkSlider(self._thread_row, from_=1, to=12, number_of_steps=11, variable=self._threads, width=200).grid(
            row=0, column=1
        )
        self._threads_label = ctk.CTkLabel(self._thread_row, text=f"{self._threads.get()} faixas simultâneas")
        self._threads_label.grid(row=0, column=2, padx=12)
        self._threads.trace_add("write", self._update_threads_label)

        over_row = ctk.CTkFrame(abody, fg_color="transparent")
        over_row.grid(row=3, column=0, sticky="w", pady=(4, 8))
        ctk.CTkLabel(over_row, text="Se arquivo existir:", font=ctk.CTkFont(size=12)).grid(
            row=0, column=0, padx=(0, 8), sticky="w"
        )
        ctk.CTkOptionMenu(over_row, variable=self._overwrite, values=OVERWRITE_MODES, width=160).grid(
            row=0, column=1, sticky="w"
        )
        self._update_threads_visibility()

        ctk.CTkCheckBox(
            abody, text="Normalizar volume para som automotivo (-14 LUFS via FFmpeg em passada única)",
            variable=self._normalize_volume, command=self._on_quick_options_change,
        ).grid(row=4, column=0, sticky="w", pady=(2, 4))
        ctk.CTkCheckBox(
            abody, text="Embutir capa do álbum na música (desmarque para ignorar capas)",
            variable=self._embed_cover, command=self._on_quick_options_change,
        ).grid(row=5, column=0, sticky="w", pady=(2, 4))
        ctk.CTkCheckBox(
            abody, text="Otimizar capa para Pioneer (JPEG 500×500 baseline — evita capa invisível no rádio)",
            variable=self._pioneer_cover, command=self._on_quick_options_change,
        ).grid(row=6, column=0, sticky="w", pady=(2, 4))
        ctk.CTkCheckBox(
            abody, text="Baixar letras sincronizadas (.lrc)",
            variable=self._generate_lrc, command=self._on_quick_options_change,
        ).grid(row=7, column=0, sticky="w", pady=(2, 4))
        ctk.CTkCheckBox(
            abody, text="SponsorBlock: cortar intros faladas, aplausos e trechos sem música",
            variable=self._sponsor_block, command=self._on_quick_options_change,
        ).grid(row=8, column=0, sticky="w", pady=(2, 4))
        ctk.CTkCheckBox(
            abody, text="Pular músicas explícitas (modo família / som ambiente)",
            variable=self._skip_explicit, command=self._on_quick_options_change,
        ).grid(row=9, column=0, sticky="w", pady=(2, 4))
        ctk.CTkCheckBox(
            abody, text="Usar arquivo de controle (nunca baixar de novo músicas já baixadas antes)",
            variable=self._use_archive, command=self._on_quick_options_change,
        ).grid(row=10, column=0, sticky="w", pady=(2, 4))
        ctk.CTkCheckBox(
            abody, text="Limpar títulos do YouTube (remove artista duplicado, '(Vídeo Oficial)', #hashtags e emojis)",
            variable=self._clean_yt_titles, command=self._on_quick_options_change,
        ).grid(row=11, column=0, sticky="w", pady=(2, 4))
        ctk.CTkCheckBox(
            abody,
            text="Motor Nativo BeatSyncYtdl Turbo (Anti-Bloqueio, 4x Range, Art Tracks, sem Deno)",
            variable=self._use_turbo_engine,
            command=self._on_quick_options_change,
            font=ctk.CTkFont(size=12, weight="bold"),
        ).grid(row=12, column=0, sticky="w", pady=(2, 8))

        extra_row = ctk.CTkFrame(abody, fg_color="transparent")
        extra_row.grid(row=13, column=0, sticky="ew", pady=(0, 2))
        ctk.CTkLabel(extra_row, text="Fontes de áudio:", font=ctk.CTkFont(size=12)).grid(
            row=0, column=0, padx=(0, 8), sticky="w"
        )
        ctk.CTkOptionMenu(
            extra_row, variable=self._audio_provider_preset,
            values=list(AUDIO_PROVIDER_PRESETS.keys()), width=250,
            command=lambda _c: self._on_quick_options_change(),
        ).grid(row=0, column=1, padx=(0, 14), sticky="w")

        ctk.CTkLabel(extra_row, text="Álbuns (Artista):", font=ctk.CTkFont(size=12)).grid(
            row=0, column=2, padx=(0, 8), sticky="w"
        )
        ctk.CTkOptionMenu(
            extra_row, variable=self._album_type_label,
            values=list(ALBUM_TYPE_OPTIONS.keys()), width=140,
            command=lambda _c: self._on_quick_options_change(),
        ).grid(row=0, column=3, sticky="w")

        premium = self._section(
            scroll,
            "YouTube / YouTube Music (Cookies)",
            "Use cookies do navegador ou um arquivo cookies.txt para autenticação e qualidade até 256 kbps.",
        )
        premium.grid(row=3, column=0, sticky="ew", pady=(0, 10))
        self._settings_sections.append(("accounts", premium))
        pbody = premium._body
        browser_row = ctk.CTkFrame(pbody, fg_color="transparent")
        browser_row.grid(row=0, column=0, sticky="w", pady=(0, 8))
        ctk.CTkLabel(browser_row, text="Cookies do navegador:", font=ctk.CTkFont(size=12)).grid(
            row=0, column=0, padx=(0, 8)
        )
        ctk.CTkOptionMenu(
            browser_row, variable=self._cookies_browser, values=list(COOKIES_BROWSERS.keys()),
            width=220, command=lambda _c: self._on_quick_options_change(),
        ).grid(row=0, column=1)

        cookie_frame = ctk.CTkFrame(pbody, fg_color="transparent")
        cookie_frame.grid(row=1, column=0, sticky="ew")
        cookie_frame.grid_columnconfigure(0, weight=1)
        ctk.CTkEntry(
            cookie_frame, textvariable=self._cookie_file, placeholder_text="cookies.txt",
            fg_color=BG_CARD_ALT, border_color=BORDER_SUBTLE,
        ).grid(row=0, column=0, sticky="ew", padx=(0, 8))
        ctk.CTkButton(cookie_frame, text="...", width=40, command=self._pick_cookie_file).grid(row=0, column=1, padx=(0, 6))
        ctk.CTkButton(cookie_frame, text="Preset HQ", width=90, command=self._apply_hq_preset).grid(row=0, column=2)

        behavior = self._section(scroll, "Comportamento, Aparência e Sistema")
        behavior.grid(row=4, column=0, sticky="ew", pady=(0, 10))
        self._settings_sections.append(("system", behavior))
        bbody = behavior._body

        ctk.CTkCheckBox(
            bbody, text="Detectar automaticamente links do Spotify copiados na área de transferência",
            variable=self._clipboard_watch, command=self._persist_settings,
        ).grid(row=0, column=0, sticky="w", pady=(0, 4))
        ctk.CTkCheckBox(
            bbody, text="Tocar aviso sonoro ao concluir download",
            variable=self._sound_on_finish, command=self._persist_settings,
        ).grid(row=1, column=0, sticky="w", pady=(2, 4))
        ctk.CTkCheckBox(
            bbody, text="Abrir pasta de destino automaticamente ao concluir",
            variable=self._open_folder_on_finish, command=self._persist_settings,
        ).grid(row=2, column=0, sticky="w", pady=(2, 4))
        ctk.CTkCheckBox(
            bbody, text="Suspender PC automaticamente ao concluir (contagem regressiva de 30s)",
            variable=self._sleep_on_finish, command=self._persist_settings,
        ).grid(row=3, column=0, sticky="w", pady=(2, 10))

        theme_row = ctk.CTkFrame(bbody, fg_color="transparent")
        theme_row.grid(row=4, column=0, sticky="w", pady=(0, 8))
        ctk.CTkLabel(theme_row, text="Tema:", font=ctk.CTkFont(size=12)).grid(row=0, column=0, padx=(0, 8))
        ctk.CTkOptionMenu(
            theme_row, variable=self._appearance, values=THEMES, width=110,
            command=self._on_theme_change,
        ).grid(row=0, column=1, padx=(0, 12))
        ctk.CTkButton(
            theme_row, text="Instalar FFmpeg", width=115, fg_color="transparent",
            border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            command=lambda: self._install_dependencies_async(install_ffmpeg=True),
        ).grid(row=0, column=2, padx=(0, 6))
        ctk.CTkButton(
            theme_row, text="Instalar Deno", width=104, fg_color="transparent",
            border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            command=lambda: self._install_dependencies_async(install_deno=True),
        ).grid(row=0, column=3, padx=(0, 6))
        ctk.CTkButton(
            theme_row, text="Atualizar yt-dlp", width=116, fg_color="transparent",
            border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            command=self._update_ytdlp_async,
        ).grid(row=0, column=4)

        ver_text = (
            f"Versões — spotDL: {get_package_version('spotdl')}  ·  "
            f"yt-dlp: {get_package_version('yt-dlp')}  ·  "
            f"FFmpeg: {'OK' if check_ffmpeg_available() else 'não encontrado'}"
        )
        ctk.CTkLabel(bbody, text=ver_text, font=ctk.CTkFont(size=11), text_color=TEXT_MUTED, anchor="w").grid(
            row=5, column=0, sticky="w"
        )

        backup_sec = self._section(
            scroll,
            "Backup & Diagnóstico (Compatível com BeatSync Android)",
            "Exporte ou importe suas playlists Sync e configurações em JSON — funciona entre PC e Android.",
        )
        backup_sec.grid(row=5, column=0, sticky="ew", pady=(0, 10))
        self._settings_sections.append(("system", backup_sec))
        bk_body = backup_sec._body
        bk_row = ctk.CTkFrame(bk_body, fg_color="transparent")
        bk_row.grid(row=0, column=0, sticky="w")
        ctk.CTkButton(
            bk_row, text=" Exportar Backup (.json)", image=ui_icon("upload", 14), compound="left", width=180, height=32, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            command=self._export_backup_json,
        ).grid(row=0, column=0, padx=(0, 8))
        ctk.CTkButton(
            bk_row, text=" Importar Backup (.json)", image=ui_icon("download", 14), compound="left", width=180, height=32, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            command=self._import_backup_json,
        ).grid(row=0, column=1, padx=(0, 8))
        ctk.CTkButton(
            bk_row, text=" Central de Logs & Benchmark", image=ui_icon("bolt", 14, SPOTIFY_GREEN, SPOTIFY_GREEN), compound="left", width=205, height=32, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=SPOTIFY_GREEN, text_color=SPOTIFY_GREEN,
            command=self._open_diagnostics_window,
        ).grid(row=0, column=2)

        sp_api_sec = self._section(
            scroll,
            "API Oficial do Spotify (Opcional — Requer Spotify Premium)",
            "YouTube Music e Deezer já funcionam grátis sem chave. Ative abaixo somente se quiser usar seu próprio Client ID e Secret.",
        )
        sp_api_sec.grid(row=6, column=0, sticky="ew", pady=(0, 10))
        self._settings_sections.append(("accounts", sp_api_sec))
        sp_body = sp_api_sec._body
        sp_body.grid_columnconfigure(0, weight=1)

        sp_fields_wrap = ctk.CTkFrame(sp_body, fg_color="transparent")
        sp_fields_wrap.grid_columnconfigure(0, weight=1)

        def _toggle_sp_fields() -> None:
            self._persist_settings()
            if self._spotify_api_enabled.get():
                sp_fields_wrap.grid(row=1, column=0, sticky="ew", pady=(6, 0))
            else:
                sp_fields_wrap.grid_remove()

        sp_top = ctk.CTkFrame(sp_body, fg_color="transparent")
        sp_top.grid(row=0, column=0, sticky="ew")
        sp_top.grid_columnconfigure(0, weight=1)
        ctk.CTkCheckBox(
            sp_top,
            text="Ativar aba Spotify com credenciais próprias",
            variable=self._spotify_api_enabled,
            command=_toggle_sp_fields,
        ).grid(row=0, column=0, sticky="w")
        ctk.CTkButton(
            sp_top,
            text="Como criar? (Tutorial)",
            height=26,
            corner_radius=8,
            fg_color="transparent",
            border_width=1,
            border_color=BORDER_SUBTLE,
            text_color=SPOTIFY_GREEN,
            font=ctk.CTkFont(size=11, weight="bold"),
            command=self._open_spotify_api_tutorial_modal,
        ).grid(row=0, column=1, sticky="e")

        sp_grid = ctk.CTkFrame(sp_fields_wrap, fg_color="transparent")
        sp_grid.grid(row=0, column=0, sticky="ew")
        sp_grid.grid_columnconfigure(1, weight=1)
        ctk.CTkLabel(sp_grid, text="Client ID:", font=ctk.CTkFont(size=12)).grid(row=0, column=0, padx=(0, 8), pady=3, sticky="w")
        ctk.CTkEntry(
            sp_grid, textvariable=self._spotify_client_id, placeholder_text="Cole o Spotify Client ID",
            fg_color=BG_CARD_ALT, border_color=BORDER_SUBTLE,
        ).grid(row=0, column=1, sticky="ew", pady=3)
        ctk.CTkLabel(sp_grid, text="Client Secret:", font=ctk.CTkFont(size=12)).grid(row=1, column=0, padx=(0, 8), pady=3, sticky="w")
        ctk.CTkEntry(
            sp_grid, textvariable=self._spotify_client_secret, placeholder_text="Cole o Spotify Client Secret",
            show="•", fg_color=BG_CARD_ALT, border_color=BORDER_SUBTLE,
        ).grid(row=1, column=1, sticky="ew", pady=3)
        ctk.CTkButton(
            sp_fields_wrap,
            text="Testar e Salvar Credenciais Spotify",
            height=30,
            corner_radius=8,
            fg_color=SPOTIFY_GREEN,
            hover_color=SPOTIFY_GREEN_HOVER,
            text_color="#000000",
            font=ctk.CTkFont(size=11, weight="bold"),
            command=self._test_spotify_api_credentials,
        ).grid(row=1, column=0, sticky="w", pady=(8, 0))
        if self._spotify_api_enabled.get():
            sp_fields_wrap.grid(row=1, column=0, sticky="ew", pady=(6, 0))

        ota_sec = self._section(
            scroll,
            f"Atualização Automática (OTA)  ·  v{APP_VERSION}",
            "Verifica novas versões, valida integridade SHA-256 e atualiza o BeatSync automaticamente.",
        )
        ota_sec.grid(row=7, column=0, sticky="ew", pady=(0, 10))
        self._settings_sections.append(("system", ota_sec))
        ota_body = ota_sec._body
        ota_body.grid_columnconfigure(0, weight=1)

        ota_actions = ctk.CTkFrame(ota_body, fg_color="transparent")
        ota_actions.grid(row=0, column=0, sticky="ew", pady=(0, 6))
        ctk.CTkButton(
            ota_actions,
            text=" Verificar Atualização",
            image=ui_icon("sync", 14),
            compound="left",
            height=30,
            corner_radius=8,
            fg_color="transparent",
            border_width=1,
            border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY,
            font=ctk.CTkFont(size=11, weight="bold"),
            command=lambda: self._check_desktop_update(silent=False),
        ).grid(row=0, column=0, padx=(0, 8))
        self._ota_install_btn = ctk.CTkButton(
            ota_actions,
            text=" Baixar e Instalar",
            image=ui_icon("download", 14, "#000000", "#000000"),
            compound="left",
            height=30,
            corner_radius=8,
            fg_color=SPOTIFY_GREEN,
            hover_color=SPOTIFY_GREEN_HOVER,
            text_color="#000000",
            font=ctk.CTkFont(size=11, weight="bold"),
            state="normal" if self._available_desktop_update else "disabled",
            command=self._install_desktop_update,
        )
        self._ota_install_btn.grid(row=0, column=1, padx=(0, 8))

        ota_adv_visible = [False]
        ota_grid = ctk.CTkFrame(ota_body, fg_color="transparent")
        ota_grid.grid_columnconfigure(1, weight=1)
        ctk.CTkLabel(ota_grid, text="URL do Servidor:", font=ctk.CTkFont(size=12)).grid(
            row=0, column=0, padx=(0, 8), pady=3, sticky="w"
        )
        ctk.CTkEntry(
            ota_grid,
            textvariable=self._update_server_url,
            placeholder_text="https://beatsync.brunodev.com.br/dl",
            fg_color=BG_CARD_ALT,
            border_color=BORDER_SUBTLE,
        ).grid(row=0, column=1, sticky="ew", pady=3)
        ctk.CTkLabel(ota_grid, text="Token (opcional):", font=ctk.CTkFont(size=12)).grid(
            row=1, column=0, padx=(0, 8), pady=3, sticky="w"
        )
        ctk.CTkEntry(
            ota_grid,
            textvariable=self._update_auth_token,
            placeholder_text="Bearer token (se o servidor exigir)",
            show="•",
            fg_color=BG_CARD_ALT,
            border_color=BORDER_SUBTLE,
        ).grid(row=1, column=1, sticky="ew", pady=3)

        def _toggle_ota_adv() -> None:
            ota_adv_visible[0] = not ota_adv_visible[0]
            if ota_adv_visible[0]:
                ota_grid.grid(row=2, column=0, sticky="ew", pady=(6, 0))
                ota_adv_btn.configure(text="Ocultar servidor avançado")
            else:
                ota_grid.grid_remove()
                ota_adv_btn.configure(text="Servidor avançado")

        ota_adv_btn = ctk.CTkButton(
            ota_actions,
            text="Servidor avançado",
            height=30,
            corner_radius=8,
            fg_color="transparent",
            hover_color=BG_CARD_ALT,
            text_color=TEXT_MUTED,
            font=ctk.CTkFont(size=11),
            command=_toggle_ota_adv,
        )
        ota_adv_btn.grid(row=0, column=2)

        init_ota_msg = (
            f"Nova versão v{self._available_desktop_update.version} disponível!"
            if self._available_desktop_update
            else f"Versão instalada: v{APP_VERSION}"
        )
        self._ota_status_label = ctk.CTkLabel(
            ota_body,
            text=init_ota_msg,
            font=ctk.CTkFont(size=11),
            text_color=SPOTIFY_GREEN if self._available_desktop_update else TEXT_MUTED,
            anchor="w",
        )
        self._ota_status_label.grid(row=1, column=0, sticky="w", pady=(2, 0))

    # --- Ações de Configuração ---

    def _set_ota_status(self, text: str, highlight: bool = False) -> None:
        if self._ota_status_label is not None and self._ota_status_label.winfo_exists():
            self._ota_status_label.configure(
                text=text,
                text_color=SPOTIFY_GREEN if highlight else TEXT_MUTED,
            )
        if self._ota_install_btn is not None and self._ota_install_btn.winfo_exists():
            self._ota_install_btn.configure(
                state="normal" if (self._available_desktop_update and not self._update_busy) else "disabled"
            )

    def _check_desktop_update(self, silent: bool = False) -> None:
        if self._update_busy:
            return
        url = self._update_server_url.get().strip()
        tok = self._update_auth_token.get().strip()
        if not url:
            if not silent:
                self._set_ota_status("Configure a URL do servidor de atualizações.")
                self._show_toast("Informe a URL do servidor OTA primeiro.", tone="warn")
            return
        self._persist_settings()
        if not silent:
            self._set_ota_status("Verificando atualizações...")

        def worker() -> None:
            rel, err = check_desktop_update(url, tok)

            def done() -> None:
                if self._is_closing:
                    return
                if err:
                    if not silent:
                        self._set_ota_status(f"Falha ao verificar: {err}")
                        self._show_toast(f"Erro OTA: {err}", tone="error")
                    return
                if rel:
                    self._available_desktop_update = rel
                    self._set_ota_status(f"Nova versão v{rel.version} disponível! Clique em Baixar e Instalar.", highlight=True)
                    self._show_toast(f"Nova versão v{rel.version} disponível!", tone="ok")
                    if silent and messagebox.askyesno(
                        "Atualização disponível",
                        f"Uma nova versão do BeatSync (v{rel.version}) está disponível!\n"
                        f"Versão atual: v{APP_VERSION}\n\nDeseja baixar e atualizar agora?",
                    ):
                        self._install_desktop_update()
                else:
                    self._available_desktop_update = None
                    if not silent:
                        self._set_ota_status(f"Você já está na versão mais recente (v{APP_VERSION}).")
                        self._show_toast("BeatSync já está atualizado!", tone="ok")

            self.after(0, done)

        threading.Thread(target=worker, daemon=True, name="beatsync-ota-check").start()

    def _install_desktop_update(self) -> None:
        rel = self._available_desktop_update
        if not rel or self._update_busy:
            return
        url = self._update_server_url.get().strip()
        tok = self._update_auth_token.get().strip()
        self._update_busy = True
        self._set_ota_status(f"Baixando v{rel.version} (0%)...", highlight=True)
        self._set_status(f"Baixando atualização v{rel.version}...")

        def on_prog(pct: int) -> None:
            self.after(0, lambda p=pct: (
                self._set_ota_status(f"Baixando v{rel.version}... {p}%", highlight=True),
                self._set_status(f"Baixando atualização v{rel.version}... {p}%"),
            ))

        def worker() -> None:
            ok, msg = download_and_apply_desktop_update(url, tok, rel, on_progress=on_prog)

            def done() -> None:
                self._update_busy = False
                self._set_ota_status(msg, highlight=ok)
                self._set_status(msg)
                if ok:
                    self._show_toast(msg, tone="ok")
                    self.after(600, lambda: (self._on_close(), os._exit(0)))
                else:
                    messagebox.showerror("Atualização", msg)

            self.after(0, done)

        threading.Thread(target=worker, daemon=True, name="beatsync-ota-install").start()

    def _apply_preset(self, preset_name: str) -> None:
        cfg = PRESETS.get(preset_name)
        if not cfg:
            return
        self._format.set(cfg["format"])
        self._bitrate.set(cfg["bitrate"])
        self._download_mode.set(cfg["download_mode"])
        self._output_layout.set(cfg["output_layout"])
        self._name_format.set(cfg["name_format"])
        self._playlist_numbering.set(cfg["playlist_numbering"])
        self._restrict_filenames.set(cfg["restrict_filenames"])
        self._pioneer_cover.set(cfg["pioneer_cover"])
        self._normalize_volume.set(cfg["normalize_volume"])
        self._overwrite.set(cfg["overwrite"])
        self._on_quick_options_change()
        self._update_selection_label()
        self._set_status(f"Preset '{preset_name}' aplicado")
        self._show_toast(f"✓ Preset '{preset_name}' aplicado")

    def _on_format_or_bitrate_change(self) -> None:
        self._update_config_summary()
        self._update_layout_preview()
        self._update_selection_label()

    def _test_spotify_api_credentials(self) -> None:
        self._persist_settings()
        cid = self._spotify_client_id.get().strip()
        csec = self._spotify_client_secret.get().strip()
        self._show_toast("Testando conexão com a API do Spotify...")

        def _bg() -> None:
            ok, msg = SPOTIFY_API.test_credentials(cid, csec)
            self.after(0, lambda: self._show_toast(msg, tone="ok" if ok else "error"))

        threading.Thread(target=_bg, daemon=True).start()

    def _open_spotify_api_tutorial_modal(self) -> None:
        win = ctk.CTkToplevel(self)
        win.title("Tutorial — Criar App no Spotify Developer")
        win.geometry("540x420")
        win.resizable(False, False)
        win.configure(fg_color=BG_MAIN)
        win.transient(self)
        win.grab_set()

        card = ctk.CTkFrame(win, fg_color=BG_CARD, corner_radius=14, border_width=1, border_color=BORDER_SUBTLE)
        card.pack(fill="both", expand=True, padx=16, pady=16)

        ctk.CTkLabel(
            card, text="Tutorial rápido (grátis · 1 minuto)",
            font=ctk.CTkFont(size=11, weight="bold"), text_color=SPOTIFY_GREEN, anchor="w",
        ).pack(fill="x", padx=18, pady=(16, 2))
        ctk.CTkLabel(
            card, text="Como criar Client ID e Client Secret no Spotify",
            font=ctk.CTkFont(size=16, weight="bold"), text_color=TEXT_PRIMARY, anchor="w",
        ).pack(fill="x", padx=18, pady=(0, 12))

        steps_text = (
            "1. Acesse https://developer.spotify.com/dashboard e entre com sua conta Spotify (gratuita ou Premium).\n\n"
            "2. Clique em 'Create app' e preencha:\n"
            "   • App name: BeatSync\n"
            "   • App description: Busca de catálogo musical\n"
            "   • Redirect URIs: http://127.0.0.1:8888/callback (clique em Add)\n"
            "   • Em APIs/SDKs, marque a opção 'Web API'\n\n"
            "3. Aceite os termos e clique em 'Save'.\n\n"
            "4. Clique em 'Settings' no app criado, copie o Client ID e clique em 'View client secret' para copiar o Client Secret.\n\n"
            "5. Cole ambos aqui no BeatSync e clique em 'Testar e Salvar'."
        )
        ctk.CTkLabel(
            card, text=steps_text, font=ctk.CTkFont(size=12), text_color=TEXT_MUTED,
            justify="left", anchor="w", wraplength=470,
        ).pack(fill="both", expand=True, padx=18, pady=(0, 14))

        btn_row = ctk.CTkFrame(card, fg_color="transparent")
        btn_row.pack(fill="x", padx=18, pady=(0, 16))
        ctk.CTkButton(
            btn_row, text="Abrir Spotify Developer", height=34, corner_radius=8,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
            text_color="#000000", font=ctk.CTkFont(size=12, weight="bold"),
            command=lambda: open_url_safe("https://developer.spotify.com/dashboard"),
        ).pack(side="left")
        ctk.CTkButton(
            btn_row, text="Fechar", height=34, width=90, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, font=ctk.CTkFont(size=12),
            command=win.destroy,
        ).pack(side="right")

    def _apply_settings(self) -> None:
        self._persist_settings()
        self._update_config_summary()
        self._update_system_badges()
        self._refresh_catalog_source_buttons()
        self._update_selection_label()
        if self._is_downloading:
            self._show_toast("Configurações salvas (aplicam no próximo download)", tone="warn")
            return
        threading.Thread(
            target=lambda: self._ensure_spotdl(show_error=False, update_status=False),
            daemon=True,
        ).start()
        self._show_toast("✓ Configurações salvas e aplicadas")

    def _on_theme_change(self, choice: str) -> None:
        ctk.set_appearance_mode(choice)
        self._persist_settings()

    def _apply_hq_preset(self) -> None:
        self._apply_preset("YT Music HQ (Cookies)")
        messagebox.showinfo(
            "Preset HQ",
            "Formato M4A + bitrate disable selecionados.\n"
            "Selecione o arquivo cookies.txt e clique em Salvar e aplicar.",
        )

    def _pick_cookie_file(self) -> None:
        path = filedialog.askopenfilename(
            title="Selecionar cookies.txt",
            filetypes=[("Cookies", "*.txt"), ("Todos", "*.*")],
        )
        if path:
            self._cookie_file.set(path)

    def _paste_from_clipboard(self) -> None:
        try:
            text = self.clipboard_get().strip()
        except tk.TclError:
            messagebox.showinfo("Área de transferência", "Nenhum texto encontrado na área de transferência.")
            return
        if not text:
            return
        current = self._query_text.get("1.0", "end").strip()
        merged = f"{current}\n{text}" if current else text
        self._query_text.delete("1.0", "end")
        self._query_text.insert("1.0", merged)
        self._update_sync_button_state()

    def _open_output_folder(self) -> None:
        raw = self._output_dir.get().strip() or DEFAULT_OUTPUT
        path = Path(raw)
        try:
            path.mkdir(parents=True, exist_ok=True)
            open_file_default(path)
        except OSError as exc:
            messagebox.showerror(
                "Pasta inacessível",
                f"Não foi possível abrir a pasta:\n{path}\n\n"
                f"Verifique se o drive/pendrive está conectado.\nDetalhe: {exc}",
            )

    def _log_error(self, message: str) -> None:
        clean_msg = re.sub(r"\x1b\[[0-9;]*m", "", str(message))
        self._error_log.configure(state="normal")
        self._error_log.insert("end", clean_msg + "\n")
        self._error_log.see("end")
        self._error_log.configure(state="disabled")
        if not self._show_log.get():
            self._show_log.set(True)
            self._toggle_log()

    def _clear_error_log(self) -> None:
        self._error_log.configure(state="normal")
        self._error_log.delete("1.0", "end")
        self._error_log.configure(state="disabled")

    def _copy_error_log(self) -> None:
        content = self._error_log.get("1.0", "end").strip()
        if not content:
            messagebox.showinfo("Log vazio", "Não há mensagens no log para copiar.")
            return
        self.clipboard_clear()
        self.clipboard_append(content)
        self._set_status("Log copiado para a área de transferência")
        self._show_toast("✓ Log copiado para a área de transferência")

    def _export_error_log(self) -> None:
        content = self._error_log.get("1.0", "end").strip()
        if not content:
            messagebox.showinfo("Log vazio", "Não há mensagens no log para exportar.")
            return
        path = filedialog.asksaveasfilename(
            title="Exportar log de erros",
            defaultextension=".txt",
            initialfile="spotdl-gui-log.txt",
            filetypes=[("Texto", "*.txt"), ("Todos", "*.*")],
        )
        if path:
            try:
                Path(path).write_text(content + "\n", encoding="utf-8")
                self._set_status(f"Log exportado para {Path(path).name}")
            except OSError as exc:
                messagebox.showerror("Erro ao exportar", str(exc))

    # --- Fila de Playlists e Sync ---

    def _update_queue_nav_badge(self) -> None:
        btn = self._nav_buttons.get("Fila & Sync")
        if btn:
            count = len(self._playlist_queue)
            btn.configure(text=f"  Fila & Sync ({count})" if count else "  Fila & Sync")

    def _add_current_to_queue(self) -> None:
        queries = self._get_queries()
        if not queries:
            messagebox.showwarning("Entrada vazia", "Cole ao menos uma URL antes de adicionar à fila.")
            return
        added = 0
        for q in queries:
            norm = normalize_query(q)
            if norm and norm not in self._playlist_queue:
                self._playlist_queue.append(norm)
                added += 1
        self._refresh_queue_ui()
        self._set_status(f"{added} item(ns) adicionado(s) à fila ({len(self._playlist_queue)} total)")
        self._show_toast(f"✓ {added} playlist(s) adicionada(s) à fila")

    def _add_entry_to_queue(self) -> None:
        val = normalize_query(self._queue_entry.get().strip())
        if not val:
            return
        if val not in self._playlist_queue:
            self._playlist_queue.append(val)
        self._queue_entry.delete(0, "end")
        self._refresh_queue_ui()

    def _remove_from_queue(self, index: int) -> None:
        if 0 <= index < len(self._playlist_queue):
            self._playlist_queue.pop(index)
            self._refresh_queue_ui()

    def _clear_playlist_queue(self) -> None:
        self._playlist_queue.clear()
        self._running_queue = False
        self._refresh_queue_ui()

    def _refresh_queue_ui(self) -> None:
        self._update_queue_nav_badge()
        if not self._page_built.get("Fila & Sync") or not hasattr(self, "_queue_list"):
            self._queue_dirty = True
            return
        for w in self._queue_list.winfo_children():
            w.destroy()
        if not self._playlist_queue:
            ctk.CTkLabel(self._queue_list, text="Fila vazia.", text_color=TEXT_MUTED).grid(
                row=0, column=0, padx=8, pady=12
            )
            return
        for idx, url in enumerate(self._playlist_queue):
            frame = ctk.CTkFrame(self._queue_list, fg_color=BG_ROW, corner_radius=8)
            frame.grid(row=idx, column=0, sticky="ew", pady=3, padx=2)
            frame.grid_columnconfigure(0, weight=1)
            ctk.CTkLabel(frame, text=f"{idx + 1}.  {url}", anchor="w", font=ctk.CTkFont(size=12)).grid(
                row=0, column=0, sticky="ew", padx=12, pady=8
            )
            ctk.CTkButton(
                frame, text="✕", width=30, height=26, fg_color="transparent",
                border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_MUTED,
                command=lambda i=idx: self._remove_from_queue(i),
            ).grid(row=0, column=1, padx=8, pady=6)

    def _start_playlist_queue(self) -> None:
        if self._is_downloading:
            messagebox.showinfo("Aguarde", "Já há um download em andamento.")
            return
        if not self._playlist_queue:
            messagebox.showwarning("Fila vazia", "Adicione playlists à fila primeiro.")
            return
        self._running_queue = True
        self._switch_page("Download")
        self._process_next_in_queue()

    def _process_next_in_queue(self) -> None:
        if not self._running_queue:
            return
        if not self._playlist_queue:
            self._running_queue = False
            self._refresh_queue_ui()
            self._set_status("Fila de playlists concluída!")
            if self._sound_on_finish.get():
                play_completion_sound()
            if self._sleep_on_finish.get():
                self._schedule_sleep_countdown()
            else:
                messagebox.showinfo("Fila concluída", "Todas as playlists da fila foram processadas.")
            return
        next_url = self._playlist_queue.pop(0)
        self._refresh_queue_ui()
        self._query_text.delete("1.0", "end")
        self._query_text.insert("1.0", next_url)
        self._pending_download = True
        self._pending_sync_only_new = False
        self._on_search()

    def _is_current_url_saved_sync(self) -> bool:
        queries = self._get_queries()
        if not queries:
            return False
        norm = normalize_query(queries[0])
        if not norm:
            return False
        return any(normalize_query(str(it.get("url", ""))) == norm for it in self._saved_playlists)

    def _update_sync_button_state(self) -> None:
        if not hasattr(self, "_save_sync_btn"):
            return
        if self._is_current_url_saved_sync():
            self._save_sync_btn.configure(
                text="★ Salvo",
                fg_color=("#FEF3C7", "#3B2F0B"),
                hover_color=("#FDE68A", "#524110"),
                border_color=("#D97706", "#F59E0B"),
                text_color=("#B45309", "#FBBF24"),
            )
        else:
            self._save_sync_btn.configure(
                text="☆ Sync",
                fg_color="transparent",
                hover_color=BG_NAV_HOVER,
                border_color=BORDER_SUBTLE,
                text_color=TEXT_PRIMARY,
            )

    def _save_current_as_sync(self) -> None:
        queries = self._get_queries()
        if not queries:
            messagebox.showwarning("Entrada vazia", "Cole a URL da playlist para salvar nos favoritos de Sync.")
            return
        url = normalize_query(queries[0])
        if self._is_current_url_saved_sync():
            delete_saved_playlist(url)
            self._refresh_sync_ui()
            self._set_status("Playlist removida dos favoritos de Sync")
            self._show_toast("Playlist removida dos favoritos de Sync", tone="warn")
            return
        title = self._extract_history_title(self._resolved_songs) if self._resolved_songs else url
        save_playlist_favorite(url, title, len(self._resolved_songs))
        self._refresh_sync_ui()
        self._set_status(f"★ Playlist salva para Sync: {title}")
        self._show_toast(f"★ Salva em Sync: {title[:36]}")

    def _refresh_sync_ui(self) -> None:
        self._saved_playlists = load_saved_playlists()
        self._update_sync_button_state()
        if not self._page_built.get("Fila & Sync") or not hasattr(self, "_sync_list"):
            self._sync_dirty = True
            return
        for w in self._sync_list.winfo_children():
            w.destroy()
        if not self._saved_playlists:
            ctk.CTkLabel(
                self._sync_list,
                text="Nenhuma playlist salva ainda. Use '★ Sync' na aba Download.",
                text_color=TEXT_MUTED,
            ).grid(row=0, column=0, padx=8, pady=12)
            return
        for idx, item in enumerate(self._saved_playlists):
            frame = ctk.CTkFrame(self._sync_list, fg_color=BG_ROW, corner_radius=8)
            frame.grid(row=idx, column=0, sticky="ew", pady=3, padx=2)
            frame.grid_columnconfigure(0, weight=1)
            url = item.get("url", "")
            title = item.get("title", url)
            meta = f"Último sync: {item.get('last_sync', '-')} · {item.get('song_count', '?')} faixa(s)"
            ctk.CTkLabel(frame, text=title, anchor="w", font=ctk.CTkFont(size=12, weight="bold")).grid(
                row=0, column=0, sticky="ew", padx=12, pady=(8, 0)
            )
            ctk.CTkLabel(frame, text=meta, anchor="w", font=ctk.CTkFont(size=11), text_color=TEXT_MUTED).grid(
                row=1, column=0, sticky="ew", padx=12, pady=(0, 8)
            )
            actions = ctk.CTkFrame(frame, fg_color="transparent")
            actions.grid(row=0, column=1, rowspan=2, padx=10, pady=8)
            ctk.CTkButton(
                actions, text="Sincronizar (só novas)", width=148, height=28,
                fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
                command=lambda u=url: self._sync_saved_playlist(u),
            ).grid(row=0, column=0, padx=(0, 6))
            ctk.CTkButton(
                actions, text="✕", width=30, height=28, fg_color="transparent",
                border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_MUTED,
                command=lambda u=url: self._delete_sync_entry(u),
            ).grid(row=0, column=1)

    def _sync_saved_playlist(self, url: str) -> None:
        if self._is_downloading:
            messagebox.showinfo("Aguarde", "Aguarde a operação atual terminar.")
            return
        self._query_text.delete("1.0", "end")
        self._query_text.insert("1.0", url)
        self._update_sync_button_state()
        self._switch_page("Download")
        self._pending_download = True
        self._pending_sync_only_new = True
        self._on_search()

    def _delete_sync_entry(self, url: str) -> None:
        delete_saved_playlist(url)
        self._refresh_sync_ui()

    # --- Exportador para Pendrive Pioneer (FAT32) ---

    def _on_export_usb(self) -> None:
        if self._is_downloading:
            messagebox.showinfo("Aguarde", "Aguarde o download terminar antes de exportar para o pendrive.")
            return

        source_files: List[Path] = []
        for idx, song in enumerate(self._resolved_songs):
            row_id = self._make_row_id(idx, song)
            row = self._song_rows.get(row_id)
            if row and row.get("file_path") and Path(row["file_path"]).is_file():
                source_files.append(Path(row["file_path"]))

        playlist_name = self._extract_history_title(self._resolved_songs) if self._resolved_songs else "Playlist"

        if not source_files:
            src_folder = filedialog.askdirectory(
                title="Escolher pasta com músicas já baixadas para copiar ao pendrive",
                initialdir=self._output_dir.get().strip() or DEFAULT_OUTPUT,
            )
            if not src_folder:
                return
            exts = {".mp3", ".m4a", ".flac", ".ogg", ".opus", ".wav"}
            source_files = sorted(
                [p for p in Path(src_folder).iterdir() if p.is_file() and p.suffix.lower() in exts],
                key=lambda p: p.name.lower(),
            )
            playlist_name = Path(src_folder).name
            if not source_files:
                messagebox.showwarning("Pasta vazia", "Nenhum arquivo de áudio encontrado na pasta selecionada.")
                return

        total_mb = sum(p.stat().st_size for p in source_files if p.is_file()) / (1024 * 1024)
        self._open_usb_export_dialog(source_files, playlist_name, total_mb)

    def _open_usb_export_dialog(self, source_files: List[Path], playlist_name: str, total_mb: float) -> None:
        dlg = ctk.CTkToplevel(self)
        dlg.title("Exportar para Pendrive (Pioneer FAT32)")
        dlg.geometry("520x390")
        dlg.resizable(False, False)
        dlg.transient(self)
        dlg.grab_set()
        dlg.configure(fg_color=BG_MAIN)
        dlg.grid_columnconfigure(0, weight=1)

        card = ctk.CTkFrame(dlg, fg_color=BG_CARD, corner_radius=12, border_width=1, border_color=BORDER_SUBTLE)
        card.grid(row=0, column=0, sticky="nsew", padx=16, pady=16)
        card.grid_columnconfigure(0, weight=1)

        ctk.CTkLabel(
            card, text="Exportar na ordem Pioneer (FAT32)",
            font=ctk.CTkFont(size=15, weight="bold"), text_color=TEXT_PRIMARY, anchor="w",
        ).grid(row=0, column=0, sticky="ew", padx=16, pady=(14, 2))
        ctk.CTkLabel(
            card,
            text=f"{len(source_files)} música(s) prontas · {format_size_mb(total_mb).lstrip('~')} no total",
            font=ctk.CTkFont(size=11), text_color=TEXT_MUTED, anchor="w",
        ).grid(row=1, column=0, sticky="ew", padx=16, pady=(0, 12))

        drives_state: Dict[str, Any] = {"list": [], "manual_dir": ""}
        drive_var = tk.StringVar(value="")

        drive_row = ctk.CTkFrame(card, fg_color="transparent")
        drive_row.grid(row=2, column=0, sticky="ew", padx=16, pady=(0, 8))
        drive_row.grid_columnconfigure(0, weight=1)
        drive_menu = ctk.CTkOptionMenu(drive_row, variable=drive_var, values=["Buscando pendrives..."])
        drive_menu.grid(row=0, column=0, sticky="ew", padx=(0, 6))

        space_label = ctk.CTkLabel(card, text="", font=ctk.CTkFont(size=11), anchor="w")
        space_label.grid(row=3, column=0, sticky="ew", padx=16, pady=(0, 10))

        def _update_space_info(*_args: Any) -> None:
            sel = drive_var.get()
            if drives_state["manual_dir"]:
                try:
                    free_mb = shutil.disk_usage(drives_state["manual_dir"]).free / (1024 * 1024)
                    fits = free_mb >= total_mb
                    space_label.configure(
                        text=f"Destino manual: {drives_state['manual_dir']} · Livre: {format_size_mb(free_mb).lstrip('~')}",
                        text_color=SPOTIFY_GREEN if fits else ERROR_RED,
                    )
                except OSError:
                    space_label.configure(text=f"Destino: {drives_state['manual_dir']}", text_color=TEXT_MUTED)
                return
            for d in drives_state["list"]:
                if sel.startswith(d["root"]):
                    fits = d["free_mb"] >= total_mb
                    fs_part = f" ({d['fs']})" if d["fs"] else ""
                    status = "✓ Cabe com folga" if fits else "⚠ Espaço insuficiente!"
                    space_label.configure(
                        text=f"{d['root']} {d['label']}{fs_part} · Livre: {format_size_mb(d['free_mb']).lstrip('~')} · {status}",
                        text_color=SPOTIFY_GREEN if fits else ERROR_RED,
                    )
                    return
            space_label.configure(
                text="Nenhum pendrive removível detectado. Conecte um pendrive ou escolha outra pasta.",
                text_color=WARN_ORANGE,
            )

        def _refresh_drives() -> None:
            drives_state["manual_dir"] = ""
            found = list_removable_drives()
            drives_state["list"] = found
            if found:
                labels = [
                    f"{d['root']} {d['label']} ({format_size_mb(d['free_mb']).lstrip('~')} livres)"
                    for d in found
                ]
                drive_menu.configure(values=labels)
                drive_var.set(labels[0])
            else:
                drive_menu.configure(values=["Nenhum pendrive detectado"])
                drive_var.set("Nenhum pendrive detectado")
            _update_space_info()

        def _pick_manual_dir() -> None:
            chosen = filedialog.askdirectory(title="Escolher pasta de destino")
            if chosen:
                drives_state["manual_dir"] = chosen
                drive_var.set(chosen)
                _update_space_info()

        ctk.CTkButton(drive_row, text="↻", width=34, command=_refresh_drives).grid(row=0, column=1, padx=(0, 6))
        ctk.CTkButton(
            drive_row, text="Outra pasta", width=88, fg_color="transparent",
            border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            command=_pick_manual_dir,
        ).grid(row=0, column=2)
        drive_menu.configure(command=lambda _v: (drives_state.update({"manual_dir": ""}), _update_space_info()))

        safe_sub = "".join(c for c in playlist_name if c.isalnum() or c in " _-").strip() or "Playlist"
        sub_var = tk.StringVar(value=safe_sub)
        sub_row = ctk.CTkFrame(card, fg_color="transparent")
        sub_row.grid(row=4, column=0, sticky="ew", padx=16, pady=(0, 10))
        sub_row.grid_columnconfigure(1, weight=1)
        ctk.CTkLabel(sub_row, text="Subpasta:", font=ctk.CTkFont(size=12)).grid(row=0, column=0, padx=(0, 8))
        ctk.CTkEntry(sub_row, textvariable=sub_var, fg_color=BG_CARD_ALT, border_color=BORDER_SUBTLE).grid(
            row=0, column=1, sticky="ew"
        )

        m3u_var = tk.BooleanVar(value=True)
        clean_var = tk.BooleanVar(value=False)
        ctk.CTkCheckBox(card, text="Gerar arquivo de playlist (.m3u)", variable=m3u_var).grid(
            row=5, column=0, sticky="w", padx=16, pady=(0, 6)
        )
        ctk.CTkCheckBox(
            card, text="Limpar músicas antigas da subpasta antes de copiar (FAT32 limpo)",
            variable=clean_var,
        ).grid(row=6, column=0, sticky="w", padx=16, pady=(0, 14))

        _refresh_drives()

        def _confirm() -> None:
            if drives_state["manual_dir"]:
                base = Path(drives_state["manual_dir"])
            else:
                sel = drive_var.get()
                matched = next((d["root"] for d in drives_state["list"] if sel.startswith(d["root"])), None)
                if not matched:
                    messagebox.showwarning("Sem destino", "Selecione um pendrive ou escolha uma pasta.", parent=dlg)
                    return
                base = Path(matched)
            sub = sub_var.get().strip()
            dest = (base / sub) if sub else base
            dlg.destroy()
            self._start_usb_export(source_files, dest, m3u_var.get(), clean_var.get(), playlist_name)

        actions = ctk.CTkFrame(card, fg_color="transparent")
        actions.grid(row=7, column=0, sticky="e", padx=16, pady=(0, 14))
        ctk.CTkButton(
            actions, text="Cancelar", width=86, fg_color="transparent",
            border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_MUTED, command=dlg.destroy,
        ).grid(row=0, column=0, padx=(0, 8))
        ctk.CTkButton(
            actions, text="Copiar na ordem Pioneer", width=180,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
            font=ctk.CTkFont(size=12, weight="bold"), command=_confirm,
        ).grid(row=0, column=1)

    def _start_usb_export(
        self,
        source_files: List[Path],
        dest_dir: Path,
        create_m3u: bool,
        clean_dest: bool,
        playlist_name: str,
    ) -> None:
        self._cancel_event.clear()
        self._set_busy(True)
        self._overall_progress.set(0)
        self._overall_label.configure(text=f"Copiando para pendrive: 0/{len(source_files)}")
        self._set_status("Exportando para pendrive (Ordem Pioneer FAT32)...")

        def worker() -> None:
            def on_step(done: int, total: int, fname: str) -> None:
                self._progress_queue.put({
                    "type": "usb_progress", "done": done, "total": total, "name": fname,
                })

            try:
                copied, failed = export_to_usb_pioneer(
                    source_files=source_files,
                    dest_dir=dest_dir,
                    create_m3u=create_m3u,
                    clean_dest=clean_dest,
                    playlist_name=playlist_name,
                    progress_cb=on_step,
                    cancel_event=self._cancel_event,
                )
                self._progress_queue.put({
                    "type": "usb_done", "copied": copied, "failed": failed, "dest": str(dest_dir),
                })
            except Exception as exc:
                self._progress_queue.put({"type": "download_error", "message": f"Erro no pendrive: {exc}"})
                self._progress_queue.put({
                    "type": "usb_done", "copied": 0, "failed": len(source_files), "dest": str(dest_dir),
                })

        threading.Thread(target=worker, daemon=True).start()

    # --- Histórico ---

    def _refresh_history_ui(self) -> None:
        self._history_items = load_history()
        if not self._page_built.get("Histórico") or not hasattr(self, "_history_list") or self._current_page != "Histórico":
            self._history_dirty = True
            return
        for widget in self._history_list.winfo_children():
            widget.destroy()
        term = self._history_filter.get().strip().lower()
        filtered = [
            it for it in self._history_items
            if not term
            or term in str(it.get("title", "")).lower()
            or term in str(it.get("query", "")).lower()
        ]
        if not filtered:
            empty_msg = "Nenhum resultado encontrado no histórico." if term else "Nenhum histórico ainda."
            ctk.CTkLabel(self._history_list, text=empty_msg, text_color=TEXT_MUTED).grid(
                row=0, column=0, padx=8, pady=12
            )
            return
        for idx, item in enumerate(filtered):
            frame = ctk.CTkFrame(self._history_list, fg_color=BG_ROW, corner_radius=8)
            frame.grid(row=idx, column=0, sticky="ew", pady=3, padx=2)
            frame.grid_columnconfigure(0, weight=1)
            query = item.get("query", "")
            raw_title = item.get("title", "").strip()
            title = standardize_title(raw_title, self._title_case.get()) if raw_title else ""
            tracks = item.get("tracks") or []
            dl_count = sum(1 for t in tracks if t.get("downloaded"))
            dl_part = f" · {dl_count} baixada(s)" if tracks else ""
            meta = f"{item.get('date', '')} · {item.get('song_count', '?')} faixa(s){dl_part}"

            info_box = ctk.CTkFrame(frame, fg_color="transparent", cursor="hand2")
            info_box.grid(row=0, column=0, rowspan=2, sticky="ew", padx=12, pady=8)
            info_box.grid_columnconfigure(0, weight=1)

            if title:
                t_lbl = ctk.CTkLabel(
                    info_box, text=title, anchor="w", font=ctk.CTkFont(size=12, weight="bold"), cursor="hand2"
                )
                t_lbl.grid(row=0, column=0, sticky="ew")
                m_lbl = ctk.CTkLabel(
                    info_box, text=f"{query}  ·  {meta}", anchor="w",
                    font=ctk.CTkFont(size=10), text_color=TEXT_MUTED, cursor="hand2",
                )
                m_lbl.grid(row=1, column=0, sticky="ew")
            else:
                t_lbl = ctk.CTkLabel(
                    info_box, text=query, anchor="w", font=ctk.CTkFont(size=12), cursor="hand2"
                )
                t_lbl.grid(row=0, column=0, sticky="ew")
                m_lbl = ctk.CTkLabel(
                    info_box, text=meta, anchor="w", font=ctk.CTkFont(size=11), text_color=TEXT_MUTED, cursor="hand2"
                )
                m_lbl.grid(row=1, column=0, sticky="ew")

            for w in (info_box, t_lbl, m_lbl):
                w.bind("<Button-1>", lambda _e, it=item: self._open_history_tracks_dialog(it))

            actions = ctk.CTkFrame(frame, fg_color="transparent")
            actions.grid(row=0, column=1, rowspan=2, padx=10, pady=8)
            tracks_btn = ctk.CTkButton(
                actions, text="Faixas", width=58, height=28,
                fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
                command=lambda it=item: self._open_history_tracks_dialog(it),
            )
            tracks_btn.grid(row=0, column=0, padx=(0, 4))
            add_tooltip(tracks_btn, "Abre a lista organizada das faixas e quais já foram baixadas.")
            ctk.CTkButton(
                actions, text="Usar", width=52, height=28,
                command=lambda q=query: self._load_history_query(q, auto_search=False),
            ).grid(row=0, column=1, padx=(0, 4))
            ctk.CTkButton(
                actions, text="Buscar", width=62, height=28,
                fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
                command=lambda q=query: self._load_history_query(q, auto_search=True),
            ).grid(row=0, column=2, padx=(0, 4))
            ctk.CTkButton(
                actions, text="✕", width=30, height=28,
                fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_MUTED,
                command=lambda q=query: self._delete_history_entry(q),
            ).grid(row=0, column=3)

    def _open_history_tracks_dialog(self, item: Dict[str, Any]) -> None:
        mode = self._title_case.get()
        raw_title = item.get("title") or item.get("query") or "Playlist"
        title = standardize_title(raw_title, mode)
        output_dir = Path(item.get("output_dir") or self._output_dir.get() or DEFAULT_OUTPUT)
        tracks: List[Dict[str, Any]] = list(item.get("tracks") or [])

        # Para entradas antigas sem tracks salvos, lê os arquivos já baixados na pasta/subpasta
        scanned_files: List[Path] = []
        if not tracks and output_dir.is_dir():
            audio_exts = {".mp3", ".m4a", ".flac", ".ogg", ".opus", ".wav"}
            candidate_dir = output_dir / raw_title
            search_dir = candidate_dir if candidate_dir.is_dir() else output_dir
            scanned_files = sorted(
                [p for p in search_dir.iterdir() if p.is_file() and p.suffix.lower() in audio_exts],
                key=lambda p: p.name.lower(),
            )

        dlg = ctk.CTkToplevel(self)
        dlg.title(f"Faixas — {title}")
        dlg.geometry("700x520")
        dlg.minsize(560, 400)
        dlg.transient(self)
        dlg.configure(fg_color=BG_MAIN)
        dlg.grid_columnconfigure(0, weight=1)
        dlg.grid_rowconfigure(0, weight=1)

        card = ctk.CTkFrame(dlg, fg_color=BG_CARD, corner_radius=12, border_width=1, border_color=BORDER_SUBTLE)
        card.grid(row=0, column=0, sticky="nsew", padx=14, pady=14)
        card.grid_columnconfigure(0, weight=1)
        card.grid_rowconfigure(2, weight=1)

        ctk.CTkLabel(
            card, text=title, font=ctk.CTkFont(size=16, weight="bold"),
            text_color=TEXT_PRIMARY, anchor="w",
        ).grid(row=0, column=0, sticky="ew", padx=16, pady=(14, 2))

        if tracks:
            dl_count = sum(1 for t in tracks if t.get("downloaded"))
            sub_text = f"{dl_count} baixada(s) de {len(tracks)} faixa(s)  ·  {item.get('date', '')}  ·  📁 {output_dir}"
        elif scanned_files:
            sub_text = f"{len(scanned_files)} arquivo(s) encontrado(s) na pasta  ·  📁 {output_dir}"
        else:
            sub_text = f"{item.get('song_count', '?')} faixa(s)  ·  {item.get('date', '')}  ·  Clique em Buscar para carregar"

        ctk.CTkLabel(
            card, text=sub_text, font=ctk.CTkFont(size=11), text_color=TEXT_MUTED, anchor="w",
        ).grid(row=1, column=0, sticky="ew", padx=16, pady=(0, 10))

        lines: List[str] = []
        if tracks:
            for idx, tr in enumerate(tracks, 1):
                mark = "✓" if tr.get("downloaded") else " "
                t_name = standardize_title(str(tr.get("name", "")), mode)
                t_art = standardize_title(str(tr.get("artist", "")), mode)
                dur = format_duration(tr.get("duration"))
                dur_part = f"  [{dur}]" if dur else ""
                lines.append(f"{idx:02d}. [{mark}]  {t_name} — {t_art}{dur_part}")
        elif scanned_files:
            for idx, fp in enumerate(scanned_files, 1):
                clean_stem = re.sub(r"^\s*\d{1,3}\s*[\.\-_]\s*", "", fp.stem).strip()
                lines.append(f"{idx:02d}. [✓]  {standardize_title(clean_stem, mode)}")
        else:
            lines.append("Nenhuma faixa salva ainda para este item antigo.")
            lines.append("Clique em 'Buscar' no histórico para atualizar e registrar a lista de faixas.")

        text_content = "\n".join(lines)
        box = ctk.CTkTextbox(
            card, font=ctk.CTkFont(family="Consolas", size=12),
            fg_color=BG_CARD_ALT, border_width=1, border_color=BORDER_SUBTLE, corner_radius=8,
        )
        box.grid(row=2, column=0, sticky="nsew", padx=16, pady=(0, 12))
        box.insert("1.0", text_content)
        box.configure(state="disabled")

        footer = ctk.CTkFrame(card, fg_color="transparent")
        footer.grid(row=3, column=0, sticky="ew", padx=16, pady=(0, 14))
        footer.grid_columnconfigure(0, weight=1)

        def _copy_list() -> None:
            self.clipboard_clear()
            self.clipboard_append(f"{title}\n" + "=" * len(title) + "\n" + text_content)
            self._show_toast("✓ Lista de faixas copiada")

        def _open_dir() -> None:
            cand = output_dir / raw_title
            target = cand if cand.is_dir() else output_dir
            if target.is_dir():
                open_file_default(target)
            else:
                messagebox.showwarning("Pasta não encontrada", f"A pasta não existe:\n{target}", parent=dlg)

        ctk.CTkButton(
            footer, text="Copiar lista", width=110, height=32,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
            font=ctk.CTkFont(size=12, weight="bold"), command=_copy_list,
        ).grid(row=0, column=1, padx=(0, 8))
        ctk.CTkButton(
            footer, text="Abrir pasta", width=100, height=32,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, command=_open_dir,
        ).grid(row=0, column=2, padx=(0, 8))
        ctk.CTkButton(
            footer, text="Fechar", width=84, height=32,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_MUTED, command=dlg.destroy,
        ).grid(row=0, column=3)

    def _delete_history_entry(self, query: str) -> None:
        delete_history_item(query)
        self._refresh_history_ui()

    def _on_clear_history(self) -> None:
        if not self._history_items:
            return
        if messagebox.askyesno("Limpar histórico", "Deseja apagar todo o histórico de buscas?"):
            clear_history()
            self._refresh_history_ui()

    def _load_history_query(self, query: str, auto_search: bool = False) -> None:
        self._query_text.delete("1.0", "end")
        self._query_text.insert("1.0", query)
        self._update_sync_button_state()
        self._switch_page("Download")
        if auto_search and not self._is_downloading:
            self._on_search()

    def _extract_history_title(self, songs: List[Song]) -> str:
        if not songs:
            return ""
        mode = self._title_case.get()
        first = songs[0]
        list_name = getattr(first, "list_name", None)
        if list_name:
            return standardize_title(str(list_name), mode)
        if len(songs) == 1:
            return standardize_title(f"{first.name} — {first.artist}", mode)
        album = getattr(first, "album_name", None)
        if album and all(getattr(s, "album_name", None) == album for s in songs[:5]):
            return standardize_title(f"{album} — {first.artist}", mode)
        return standardize_title(f"{first.name} (+{len(songs) - 1})", mode)

    def _build_history_tracks_payload(self, songs: List[Song], downloaded_urls: Optional[set] = None) -> List[Dict[str, Any]]:
        dl_set = downloaded_urls or set()
        payload: List[Dict[str, Any]] = []
        for idx, s in enumerate(songs):
            row_id = self._make_row_id(idx, s)
            row = self._song_rows.get(row_id)
            is_dl = (s.url in dl_set) or bool(row and row.get("exists"))
            payload.append(
                {
                    "name": s.name or "",
                    "artist": s.artist or "",
                    "duration": int(s.duration or 0),
                    "downloaded": is_dl,
                }
            )
        return payload

    def _record_history(self, query: str, songs: List[Song], downloaded_urls: Optional[set] = None) -> None:
        append_history(
            {
                "query": normalize_query(query),
                "title": self._extract_history_title(songs),
                "song_count": len(songs),
                "output_dir": self._output_dir.get(),
                "tracks": self._build_history_tracks_payload(songs, downloaded_urls=downloaded_urls),
            }
        )
        self._refresh_history_ui()

    def _on_title_case_change(self) -> None:
        self._persist_settings()
        self._refresh_song_list_display()
        self._refresh_history_ui()
        self._update_hero_card()

    # --- Formatação e Templates ---

    def _update_threads_visibility(self) -> None:
        if not hasattr(self, "_thread_row"):
            return
        if self._is_pioneer_mode():
            self._threads_label.configure(text=f"{self._threads.get()} simultâneos (ordena ao final)")
        else:
            self._threads_label.configure(text=f"{self._threads.get()} simultâneos")

    def _update_threads_label(self, *_args: Any) -> None:
        self._update_threads_visibility()
        self._update_config_summary()
        self._update_layout_preview()

    def _on_quick_options_change(self, *_args: Any) -> None:
        self._persist_settings()
        self._update_config_summary()
        self._update_layout_preview()
        self._update_threads_visibility()
        if not self._is_downloading and self._spotdl is not None:
            threading.Thread(
                target=lambda: self._ensure_spotdl(show_error=False, update_status=False),
                daemon=True,
            ).start()
        self._refresh_song_list_display()

    def _format_song_title_and_sub(self, song: Song, index: int) -> Tuple[str, str]:
        name_mode = self._name_format.get()
        numbering = self._playlist_numbering.get()
        case_mode = self._title_case.get()
        num_str = f"{index + 1:02d}. " if numbering else ""
        s_name = standardize_title(song.name or "", case_mode)
        s_artist = standardize_title(song.artist or "", case_mode)
        if name_mode == "Artista - Música":
            return f"{num_str}{s_artist}", s_name
        if name_mode == "Apenas Música":
            return f"{num_str}{s_name}", ""
        return f"{num_str}{s_name}", s_artist

    def _refresh_song_list_display(self) -> None:
        for idx, song in enumerate(self._resolved_songs):
            row_id = self._make_row_id(idx, song)
            if row_id in self._song_rows:
                title, sub = self._format_song_title_and_sub(song, idx)
                row_data = self._song_rows[row_id]
                row_data["name_label"].configure(text=title)
                row_data["sub_label"].configure(text=sub)
                row_data["frame"]._song_name = f"{title} {sub} {song.name} {song.artist}"
        self._apply_filter()

    def _get_output_template(self) -> str:
        output_path = self._output_dir.get().strip() or DEFAULT_OUTPUT
        folder_mode = self._output_layout.get()
        name_mode = self._name_format.get()
        numbering = self._playlist_numbering.get()

        if folder_mode == "Pasta por playlist":
            folder_prefix = "{list-name}/"
        elif folder_mode == "Pasta por artista":
            folder_prefix = "{artist}/"
        elif folder_mode == "Pasta por álbum":
            folder_prefix = "{artist}/{album}/"
        else:
            folder_prefix = ""

        num_prefix = "{list-position}. " if numbering else ""

        if name_mode == "Música - Artista":
            core_name = "{title} - {artists}"
        elif name_mode == "Apenas Música":
            core_name = "{title}"
        else:
            core_name = "{artists} - {title}"

        suffix = f"{folder_prefix}{num_prefix}{core_name}.{{output-ext}}"
        return str(Path(output_path) / suffix)

    def _update_layout_preview(self) -> None:
        if not hasattr(self, "_layout_preview"):
            return
        output_path = self._output_dir.get().strip() or DEFAULT_OUTPUT
        folder_mode = self._output_layout.get()
        name_mode = self._name_format.get()
        numbering = self._playlist_numbering.get()

        num_ex = "01. " if numbering else ""
        if name_mode == "Música - Artista":
            track_ex = "Bohemian Rhapsody - Queen"
        elif name_mode == "Apenas Música":
            track_ex = "Bohemian Rhapsody"
        else:
            track_ex = "Queen - Bohemian Rhapsody"

        ext = self._format.get()
        if folder_mode == "Pasta por playlist":
            ex_path = Path(output_path) / "Minha Playlist" / f"{num_ex}{track_ex}.{ext}"
            hint = "Subpasta com o nome da playlist."
        elif folder_mode == "Pasta por artista":
            ex_path = Path(output_path) / "Queen" / f"{num_ex}{track_ex}.{ext}"
            hint = "Subpasta com o nome do artista."
        elif folder_mode == "Pasta por álbum":
            ex_path = Path(output_path) / "Queen" / "A Night at the Opera" / f"{num_ex}{track_ex}.{ext}"
            hint = "Subpastas com Artista e Álbum."
        else:
            ex_path = Path(output_path) / f"{num_ex}{track_ex}.{ext}"
            hint = "Todas as músicas direto na pasta de destino."

        pioneer_info = (
            f"✓ Modo Pioneer rápido: {self._threads.get()} downloads simultâneos com ordenação sequencial ao final."
            if self._is_pioneer_mode()
            else f"Modo rápido: {self._threads.get()} downloads simultâneos."
        )
        if self._restrict_filenames.get():
            pioneer_info += " · ASCII/FAT32"
        if self._pioneer_cover.get():
            pioneer_info += " · Capa 500×500"
        if self._normalize_volume.get():
            pioneer_info += " · -14 LUFS"

        self._layout_preview.configure(
            text=f"Exemplo do arquivo:\n{ex_path}\n\n{hint}\n{pioneer_info}"
        )

    def _pick_output_dir(self) -> None:
        path = filedialog.askdirectory(title="Escolher pasta de destino")
        if path:
            self._output_dir.set(path)
            self._update_layout_preview()

    def _get_queries(self) -> List[str]:
        raw = self._query_text.get("1.0", "end").strip()
        return [line.strip() for line in raw.splitlines() if line.strip()]

    # --- SpotDL Setup e Loop de Progresso ---

    def _build_downloader_settings(self, cookie_override: Optional[str] = None) -> Dict[str, Any]:
        threads = max(1, self._threads.get())
        playlist_numbering = self._playlist_numbering.get()
        cookie = cookie_override if cookie_override is not None else (self._cookie_file.get().strip() or None)
        if cookie == "":
            cookie = None

        use_norm = self._normalize_volume.get()
        bitrate = self._bitrate.get()
        if use_norm and bitrate == "disable":
            bitrate = "auto"

        archive_path = str(APP_DATA_DIR / "downloaded_archive.txt") if self._use_archive.get() else None
        providers = AUDIO_PROVIDER_PRESETS.get(
            self._audio_provider_preset.get(), ["youtube-music", "youtube"]
        )
        album_type = ALBUM_TYPE_OPTIONS.get(self._album_type_label.get(), None)
        browser_key = COOKIES_BROWSERS.get(self._cookies_browser.get(), None)
        yt_dlp_args = f"--cookies-from-browser {browser_key}" if browser_key else None

        settings = DOWNLOADER_OPTIONS.copy()
        settings.update(
            {
                "output": self._get_output_template(),
                "format": self._format.get(),
                "bitrate": bitrate,
                "threads": threads,
                "overwrite": self._overwrite.get(),
                "playlist_numbering": playlist_numbering,
                "restrict": "ascii" if self._restrict_filenames.get() else None,
                "generate_lrc": self._generate_lrc.get(),
                "lyrics_providers": DOWNLOADER_OPTIONS["lyrics_providers"] if self._generate_lrc.get() else [],
                "audio_providers": providers,
                "album_type": album_type,
                "sponsor_block": self._sponsor_block.get(),
                "skip_explicit": self._skip_explicit.get(),
                "skip_album_art": not self._embed_cover.get(),
                "archive": archive_path,
                "ffmpeg": resolve_ffmpeg_executable() or "ffmpeg",
                "ffmpeg_args": "-af loudnorm=I=-14:TP=-1.5:LRA=11" if use_norm else None,
                "yt_dlp_args": yt_dlp_args,
                "cookie_file": None if browser_key else cookie,
                "simple_tui": True,
                "log_level": "WARNING",
                "print_errors": True,
            }
        )
        return settings

    def _ensure_spotdl(
        self,
        show_error: bool = True,
        update_status: bool = True,
        cookie_override: Optional[str] = None,
    ) -> bool:
        settings = self._build_downloader_settings(cookie_override=cookie_override)
        with self._spotdl_lock:
            try:
                if self._spotdl is None:
                    self._spotdl = Spotdl(
                        client_id=DEFAULT_CONFIG["client_id"],
                        client_secret=DEFAULT_CONFIG["client_secret"],
                        user_auth=DEFAULT_CONFIG["user_auth"],
                        headless=True,
                        downloader_settings=settings,
                    )
                else:
                    self._spotdl.downloader.settings.update(settings)
                    self._spotdl.downloader.semaphore = asyncio.Semaphore(settings["threads"])
                self._spotdl.downloader.progress_handler = ProgressHandler(
                    simple_tui=True, update_callback=self._on_progress_update, web_ui=True,
                )
                if update_status:
                    self._set_status("Pronto para buscar/baixar")
                return True
            except Exception as exc:
                if show_error:
                    messagebox.showerror("Erro de inicialização", str(exc))
                if update_status:
                    self._set_status(f"Erro: {exc}")
                return False

    def _on_progress_update(self, tracker: SongTracker, message: str) -> None:
        self._progress_queue.put({
            "type": "song", "url": tracker.song.url, "name": tracker.song_name,
            "progress": tracker.progress, "message": message, "path": tracker.path,
        })

    def _poll_progress(self) -> None:
        if self._is_closing:
            return
        while True:
            try:
                update = self._progress_queue.get_nowait()
            except queue.Empty:
                break
            self._handle_progress_update(update)

        if self._is_downloading and self._active_download_songs:
            total_count = len(self._active_download_songs)
            total_pct = sum(self._song_progress.get(s.url, 0) for s in self._active_download_songs)
            avg = total_pct / (total_count * 100)
            pct = int(min(max(avg, 0.0), 1.0) * 100)
            done = sum(1 for s in self._active_download_songs if self._song_progress.get(s.url, 0) >= 100)

            eta_str = ""
            if self._download_start_ts > 0 and avg > 0.04 and avg < 0.999:
                elapsed = time.time() - self._download_start_ts
                remaining = (elapsed / avg) * (1.0 - avg)
                eta_str = f"  ·  {format_eta(remaining)} restantes"

            self._overall_progress.set(min(max(avg, 0.0), 1.0))
            self._overall_label.configure(
                text=f"Progresso: {pct}% ({done}/{total_count}){eta_str}"
            )
            self.title(f"[{pct}%] {APP_TITLE}")

        self._poll_after_id = self.after(100, self._poll_progress)

    def _handle_progress_update(self, update: Dict[str, Any]) -> None:
        kind = update["type"]
        if kind == "status":
            self._set_status(update["message"])
        elif kind == "idle":
            self._stop_indeterminate_progress()
            self._set_busy(False)
            if self._pending_download and not self._populate_batch and self._existing_check_done:
                self._trigger_pending_download()
        elif kind == "existing_batch":
            if update.get("gen") != self._existing_check_gen:
                return
            for row_id, path_str in update.get("found", []):
                if row_id in self._song_rows:
                    self._mark_row_file_available(row_id, Path(path_str), status_text="Já existe ✓")
            self._update_selection_label()
        elif kind == "existing_done":
            if update.get("gen") != self._existing_check_gen:
                return
            self._existing_check_done = True
            self._update_selection_label()
            if self._pending_download and not self._populate_batch and not self._is_downloading:
                self._trigger_pending_download()
        elif kind == "search_error":
            self._stop_indeterminate_progress()
            if not self._running_queue:
                messagebox.showerror("Erro na busca", update["message"])
            self._log_error(f"[Busca] {update['message']}")
            self._pending_download = False
            self._pending_sync_only_new = False
            if self._running_queue:
                self.after(200, self._process_next_in_queue)
        elif kind == "download_error":
            self._log_error(f"[Download] {update['message']}")
        elif kind == "song_status":
            url = update["url"]
            for row_id in self._url_to_row_ids.get(url, []):
                if row_id in self._song_rows:
                    self._set_row_pill(row_id, update["message"], "neutral")
        elif kind == "song_saved":
            url = update["url"]
            path = Path(update["path"])
            self._song_progress[url] = 100
            for row_id in self._url_to_row_ids.get(url, []):
                if row_id in self._song_rows:
                    self._mark_row_file_available(row_id, path, status_text="Salvo ✓")
        elif kind == "song_error":
            url = update["url"]
            self._song_progress[url] = 100
            for row_id in self._url_to_row_ids.get(url, []):
                if row_id in self._song_rows:
                    row = self._song_rows[row_id]
                    row["progress"].grid()
                    row["progress"].set(1.0)
                    self._set_row_pill(row_id, "Erro", "error")
            self._log_error(f"[{update['name']}] {update['error']}")
        elif kind == "songs":
            self._begin_populate_song_list(update["songs"])
            query = "\n".join(self._get_queries())
            self._record_history(query, update["songs"])
        elif kind == "done":
            self._finish_download(update.get("results", []), update.get("cancelled", False))
        elif kind == "tools_progress":
            done, total = update["done"], update["total"]
            pct = done / max(1, total)
            self._overall_progress.set(pct)
            self._overall_label.configure(text=f"Corrigindo tags: {done}/{total} · {update['name']}")
        elif kind == "tools_done":
            self._set_busy(False)
            fixed, failed = update["fixed"], update["failed"]
            self._overall_progress.set(1.0 if fixed else 0)
            self._overall_label.configure(text=f"Tags corrigidas — {fixed} OK, {failed} falha(s)")
            self._set_status(f"Correção de tags finalizada ({fixed} arquivo(s))")
            self._show_toast(f"✓ {fixed} música(s) atualizada(s)!")
            messagebox.showinfo("Tags e Capas", f"Concluído!\n\n{fixed} arquivo(s) atualizado(s), {failed} falha(s).")
        elif kind == "usb_progress":
            done, total = update["done"], update["total"]
            pct = done / max(1, total)
            self._overall_progress.set(pct)
            self._overall_label.configure(text=f"Pendrive: {done}/{total} · {update['name']}")
            self.title(f"[USB {int(pct * 100)}%] {APP_TITLE}")
        elif kind == "usb_done":
            self._set_busy(False)
            self.title(APP_TITLE)
            copied, failed, dest = update["copied"], update["failed"], update["dest"]
            self._overall_progress.set(1.0 if copied else 0)
            self._overall_label.configure(text=f"Pendrive concluído — {copied} copiada(s), {failed} falha(s)")
            self._set_status(f"Exportação para pendrive finalizada ({copied} arquivo(s))")
            if self._sound_on_finish.get():
                play_completion_sound()
            messagebox.showinfo(
                "Pendrive Pioneer pronto",
                f"{copied} música(s) copiadas em ordem para:\n{dest}"
                + (f"\n({failed} falha(s))" if failed else ""),
            )
        elif kind == "deps_done":
            self._set_busy(False)
            self._update_system_badges()
            installed = update.get("installed", [])
            errors = update.get("errors", [])
            if installed:
                self._set_status("Operação concluída com sucesso")
                messagebox.showinfo("Sucesso", "\n".join(installed))
            if errors:
                self._set_status("Erro ao instalar/atualizar")
                self._log_error("[Sistema] " + " | ".join(errors))
                messagebox.showerror("Erro", "\n".join(errors))
        elif kind == "cover_pil":
            cover_url = update["cover_url"]
            pil_image = update["pil"]
            ctk_img = ctk.CTkImage(light_image=pil_image, dark_image=pil_image, size=COVER_SIZE)
            self._put_cover_cache(cover_url, ctk_img)
            if self._hero_cover_url == cover_url:
                hero_img = ctk.CTkImage(light_image=pil_image, dark_image=pil_image, size=HERO_COVER_SIZE)
                self._hero_cover.configure(image=hero_img, text="")
                self._hero_cover.image = hero_img
            waiting_rows = self._cover_pending.pop(cover_url, [])
            for row_id in waiting_rows:
                if row_id in self._song_rows:
                    lbl = self._song_rows[row_id]["cover"]
                    lbl.configure(image=ctk_img, text="")
                    lbl.image = ctk_img
        elif kind == "cover_fail":
            self._cover_pending.pop(update["cover_url"], None)
        else:
            url = update["url"]
            row_ids = self._url_to_row_ids.get(url, [])
            if not row_ids:
                return
            self._song_progress[url] = update["progress"]
            for row_id in row_ids:
                if row_id not in self._song_rows:
                    continue
                row = self._song_rows[row_id]
                row["progress"].grid()
                row["progress"].set(min(max(update["progress"] / 100.0, 0.0), 1.0))
                if update["progress"] >= 100:
                    if update.get("path"):
                        self._mark_row_file_available(row_id, Path(update["path"]), status_text="Salvo ✓")
                    elif update["message"] == "Error":
                        self._set_row_pill(row_id, "Erro", "error")
                        self._log_error(f"[{update['name']}] Falha no download")
                    else:
                        self._set_row_pill(row_id, update["message"], "neutral")
                else:
                    self._set_row_pill(row_id, update["message"], "active")

    def _set_row_pill(self, row_id: str, text: str, tone: str = "neutral") -> None:
        row = self._song_rows.get(row_id)
        if not row:
            return
        pill = row["status"]
        frame = row["frame"]
        if tone == "ok":
            row["has_error"] = False
            pill.configure(text=text, fg_color=("#D5F5E3", "#1A3B28"), text_color=("#157A3D", "#4ADE80"))
            frame.configure(border_width=0)
        elif tone == "error":
            row["has_error"] = True
            pill.configure(text=text, fg_color=("#FADBD8", "#3D1B1B"), text_color=("#B03A2E", "#F87171"))
            frame.configure(border_width=1, border_color=ERROR_RED)
        elif tone == "active":
            row["has_error"] = False
            pill.configure(text=text, fg_color=("#D6EAF8", "#1A2C3D"), text_color=("#1B4F72", "#60A5FA"))
            frame.configure(border_width=1, border_color=SPOTIFY_GREEN)
        else:
            row["has_error"] = False
            pill.configure(text=text, fg_color=BG_CARD_ALT, text_color=TEXT_MUTED)
            frame.configure(border_width=0)

    def _mark_row_file_available(self, row_id: str, file_path: Path, status_text: str) -> None:
        row = self._song_rows.get(row_id)
        if not row:
            return
        row["file_path"] = file_path
        row["exists"] = True
        self._set_row_pill(row_id, status_text, "ok")
        row["play_btn"].grid()
        row["reveal_btn"].grid()

    def _put_cover_cache(self, cover_url: str, image: ctk.CTkImage) -> None:
        self._cover_cache[cover_url] = image
        self._cover_cache.move_to_end(cover_url)
        while len(self._cover_cache) > MAX_COVER_CACHE:
            self._cover_cache.popitem(last=False)

    def _set_status(self, text: str) -> None:
        self._status_label.configure(text=text)
        if self._is_downloading:
            self._status_dot.configure(text_color=SPOTIFY_GREEN)
        elif "Erro" in text or "falha" in text.lower():
            self._status_dot.configure(text_color=ERROR_RED)
        else:
            self._status_dot.configure(text_color="gray55")

    def _set_busy(self, busy: bool) -> None:
        self._is_downloading = busy
        state = "disabled" if busy else "normal"
        for widget in (
            self._search_btn,
            self._download_btn,
            self._clear_btn,
            self._paste_btn,
            self._add_queue_btn,
            self._save_sync_btn,
            self._usb_btn,
            self._retry_btn,
            self._quick_mode_menu,
            self._quick_name_menu,
            self._quick_numbering_cb,
        ):
            widget.configure(state=state)
        self._cancel_btn.configure(state="normal" if busy else "disabled")

    def _load_cover_async(self, row_id: str, song: Song) -> None:
        cover_url = song.cover_url
        if not cover_url:
            return
        if cover_url in self._cover_cache:
            img = self._cover_cache[cover_url]
            self._cover_cache.move_to_end(cover_url)
            if row_id in self._song_rows:
                lbl = self._song_rows[row_id]["cover"]
                lbl.configure(image=img, text="")
                lbl.image = img
            return

        if cover_url in self._cover_pending:
            self._cover_pending[cover_url].append(row_id)
            return

        self._cover_pending[cover_url] = [row_id]

        def worker() -> None:
            if self._is_closing:
                return
            try:
                cached_pil = self._disk_cover_cache.get(cover_url)
                if cached_pil is not None:
                    self._progress_queue.put({"type": "cover_pil", "cover_url": cover_url, "pil": cached_pil})
                    return
                response = self._http_session.get(cover_url, timeout=8)
                response.raise_for_status()
                pil = Image.open(io.BytesIO(response.content)).convert("RGB")
                pil = pil.resize(HERO_COVER_SIZE, Image.Resampling.LANCZOS)
                pil = round_corners(pil, radius=8)
                self._disk_cover_cache.put(cover_url, pil)
                self._progress_queue.put({"type": "cover_pil", "cover_url": cover_url, "pil": pil})
            except (requests.RequestException, OSError):
                self._progress_queue.put({"type": "cover_fail", "cover_url": cover_url})

        try:
            self._cover_executor.submit(worker)
        except RuntimeError:
            self._cover_pending.pop(cover_url, None)

    @staticmethod
    def _make_row_id(idx: int, song: Song) -> str:
        return f"{idx}::{song.url}"

    def _play_row_file(self, row_id: str) -> None:
        row = self._song_rows.get(row_id)
        if not row or not row.get("file_path"):
            return
        path = Path(row["file_path"])
        if path.is_file():
            open_file_default(path)

    def _reveal_row_file(self, row_id: str) -> None:
        row = self._song_rows.get(row_id)
        if not row or not row.get("file_path"):
            return
        path = Path(row["file_path"])
        if path.is_file():
            reveal_in_explorer(path)

    def _bind_row_hover(self, frame: ctk.CTkFrame) -> None:
        def _enter(_e: Any) -> None:
            try:
                frame.configure(fg_color=BG_ROW_HOVER)
            except tk.TclError:
                pass

        def _leave(_e: Any) -> None:
            try:
                frame.configure(fg_color=BG_ROW)
            except tk.TclError:
                pass

        frame.bind("<Enter>", _enter, add="+")
        frame.bind("<Leave>", _leave, add="+")

    def _bind_row_context_menu(self, widgets: Tuple[Any, ...], row_id: str) -> None:
        cb = lambda e, rid=row_id: self._show_row_context_menu(e, rid)
        for w in widgets:
            try:
                w.bind("<Button-3>", cb, add="+")
            except Exception:
                pass

    def _show_row_context_menu(self, event: Any, row_id: str) -> None:
        row = self._song_rows.get(row_id)
        if not row:
            return
        song: Song = row["song"]
        is_dark = ctk.get_appearance_mode().lower() == "dark"
        menu = tk.Menu(
            self,
            tearoff=0,
            bg="#202225" if is_dark else "#ffffff",
            fg="#f2f3f5" if is_dark else "#1e1f22",
            activebackground=SPOTIFY_GREEN,
            activeforeground="white",
            bd=0,
        )
        if row.get("file_path") and Path(row["file_path"]).is_file():
            menu.add_command(
                label="Reproduzir",
                command=lambda: self.after(10, lambda: self._play_row_file(row_id)),
            )
            menu.add_command(
                label="Mostrar no Explorer",
                command=lambda: self.after(10, lambda: self._reveal_row_file(row_id)),
            )
            menu.add_separator()
        if not self._is_downloading:
            menu.add_command(
                label="Baixar só esta música",
                command=lambda: self.after(10, lambda: self._start_download([song])),
            )
        menu.add_command(
            label="Ouvir prévia (Streaming)",
            command=lambda s=song: self.after(10, lambda: self._preview_song_stream(s)),
        )
        if song.url:
            menu.add_command(
                label="Abrir no navegador",
                command=lambda u=song.url: self.after(10, lambda: open_url_safe(u)),
            )
            menu.add_command(
                label="Copiar link",
                command=lambda u=song.url: self.after(
                    10, lambda: (self.clipboard_clear(), self.clipboard_append(u), self._set_status("Link copiado"))
                ),
            )
        menu.add_command(
            label="Copiar nome",
            command=lambda s=song: self.after(
                10,
                lambda: (
                    self.clipboard_clear(),
                    self.clipboard_append(f"{s.name} - {s.artist}"),
                    self._set_status("Nome copiado"),
                ),
            ),
        )
        try:
            menu.tk_popup(event.x_root, event.y_root)
        finally:
            menu.grab_release()

    def _apply_sort_and_filter(self) -> None:
        mode = self._sort_mode.get()
        items = list(self._song_rows.items())
        if mode == "A → Z":
            items.sort(key=lambda kv: (kv[1]["song"].name or "").lower())
        elif mode == "Artista":
            items.sort(key=lambda kv: ((kv[1]["song"].artist or "").lower(), (kv[1]["song"].name or "").lower()))
        elif mode == "Duração":
            items.sort(key=lambda kv: kv[1]["song"].duration or 0)
        elif mode == "Novas primeiro":
            items.sort(key=lambda kv: (1 if kv[1].get("exists") else 0, kv[1].get("orig_idx", 0)))
        else:
            items.sort(key=lambda kv: kv[1].get("orig_idx", 0))

        for pos, (row_id, row) in enumerate(items):
            row["frame"].grid(row=pos, column=0, sticky="ew", pady=2, padx=4)
            self._apply_filter_to_row(row_id)

    def _export_tracklist_txt(self) -> None:
        if not self._resolved_songs:
            messagebox.showinfo("Lista vazia", "Carregue uma playlist antes de exportar o tracklist.")
            return
        title = self._extract_history_title(self._resolved_songs)
        safe = "".join(c for c in title if c.isalnum() or c in " _-").strip() or "tracklist"
        path = filedialog.asksaveasfilename(
            title="Exportar lista de faixas",
            defaultextension=".txt",
            initialfile=f"{safe}.txt",
            filetypes=[("Texto", "*.txt"), ("Todos", "*.*")],
        )
        if not path:
            return
        lines = [f"# {title} ({len(self._resolved_songs)} faixas)", ""]
        for idx, s in enumerate(self._resolved_songs, 1):
            dur = format_duration(s.duration)
            dur_part = f" [{dur}]" if dur else ""
            lines.append(f"{idx:02d}. {s.name} - {s.artist}{dur_part}")
        try:
            Path(path).write_text("\n".join(lines) + "\n", encoding="utf-8")
            self._set_status(f"Tracklist exportado para {Path(path).name}")
        except OSError as exc:
            messagebox.showerror("Erro ao exportar", str(exc))

    def _export_tracklist_m3u(self) -> None:
        if not self._resolved_songs:
            messagebox.showinfo("Lista vazia", "Carregue uma playlist antes de exportar o arquivo .m3u.")
            return
        title = self._extract_history_title(self._resolved_songs)
        safe = "".join(c for c in title if c.isalnum() or c in " _-").strip() or "playlist"
        path = filedialog.asksaveasfilename(
            title="Exportar playlist .m3u",
            defaultextension=".m3u",
            initialfile=f"{safe}.m3u",
            filetypes=[("Playlist M3U", "*.m3u"), ("Todos", "*.*")],
        )
        if not path:
            return
        out_dir = Path(path).parent
        lines = ["#EXTM3U", f"#PLAYLIST:{title}"]
        for idx, s in enumerate(self._resolved_songs, 1):
            dur = int(getattr(s, "duration", 0) or -1)
            artist = s.artist or "Desconhecido"
            lines.append(f"#EXTINF:{dur},{artist} - {s.name}")
            # Usa o caminho real se já baixada, senão nome previsto
            row_ids = self._url_to_row_ids.get(s.url, [])
            fp = None
            for rid in row_ids:
                r = self._song_rows.get(rid)
                if r and r.get("file_path") and Path(r["file_path"]).is_file():
                    fp = Path(r["file_path"])
                    break
            if fp is not None:
                try:
                    rel = os.path.relpath(str(fp), str(out_dir))
                    lines.append(rel.replace("\\", "/"))
                except ValueError:
                    lines.append(str(fp))
            else:
                ext = self._format.get() or "mp3"
                lines.append(f"{idx:02d}. {s.name} - {artist}.{ext}")
        try:
            Path(path).write_text("\n".join(lines) + "\n", encoding="utf-8-sig")
            self._set_status(f"Playlist .m3u exportada para {Path(path).name}")
            self._show_toast(f"✓ Playlist .m3u salva: {Path(path).name}")
        except OSError as exc:
            messagebox.showerror("Erro ao exportar .m3u", str(exc))

    def _preview_song_stream(self, song: Song) -> None:
        vid = extract_video_id_from_url(song.url or "") if is_youtube_song(song) else None
        artist_str = ", ".join(song.artists) if getattr(song, "artists", None) else (song.artist or "")
        self._play_local_preview_by_video(
            title=song.name or "",
            artist=artist_str,
            video_id=vid,
            duration_sec=int(getattr(song, "duration", 0) or 0),
        )

    def _export_backup_json(self) -> None:
        path = filedialog.asksaveasfilename(
            title="Exportar Backup BeatSync (PC + Android)",
            defaultextension=".json",
            initialfile="beatsync_backup.json",
            filetypes=[("Backup JSON", "*.json"), ("Todos", "*.*")],
        )
        if not path:
            return
        try:
            payload = export_beatsync_backup_json(self._current_settings_dict())
            Path(path).write_text(payload, encoding="utf-8")
            self._show_toast(f"✓ Backup exportado: {Path(path).name}")
            self._set_status(f"Backup salvo em {path}")
        except Exception as exc:
            messagebox.showerror("Erro ao exportar backup", str(exc))

    def _import_backup_json(self) -> None:
        path = filedialog.askopenfilename(
            title="Importar Backup BeatSync (.json)",
            filetypes=[("Backup JSON", "*.json"), ("Todos", "*.*")],
        )
        if not path:
            return
        try:
            raw = Path(path).read_text(encoding="utf-8")
            added, new_settings = import_beatsync_backup_json(raw)
            # Aplica configurações importadas na UI
            var_map = {
                "format": self._format,
                "bitrate": self._bitrate,
                "threads": self._threads,
                "overwrite": self._overwrite,
                "name_format": self._name_format,
                "title_case": self._title_case,
                "playlist_numbering": self._playlist_numbering,
                "embed_cover": self._embed_cover,
                "normalize_volume": self._normalize_volume,
                "generate_lrc": self._generate_lrc,
                "sponsor_block": self._sponsor_block,
                "clean_yt_titles": self._clean_yt_titles,
                "use_turbo_engine": self._use_turbo_engine,
            }
            for k, var in var_map.items():
                if k in new_settings:
                    try:
                        var.set(new_settings[k])
                    except Exception:
                        pass
            self._saved_playlists = load_saved_playlists()
            self._sync_dirty = True
            self._update_sync_button_state()
            self._persist_settings()
            self._update_config_summary()
            self._show_toast(f"✓ Backup importado! +{added} playlist(s) Sync.")
            self._set_status(f"Backup importado ({added} novas playlists)")
        except Exception as exc:
            messagebox.showerror("Erro ao importar backup", str(exc))

    def _open_diagnostics_window(self) -> None:
        win = ctk.CTkToplevel(self)
        win.title("BeatSync — Central de Logs & Diagnóstico Completo")
        win.geometry("920x620")
        win.minsize(720, 480)
        win.grid_columnconfigure(0, weight=1)
        win.grid_rowconfigure(2, weight=1)

        header = ctk.CTkFrame(win, fg_color=BG_CARD, corner_radius=10, border_width=1, border_color=BORDER_SUBTLE)
        header.grid(row=0, column=0, sticky="ew", padx=14, pady=(12, 8))
        header.grid_columnconfigure(0, weight=1)

        ctk.CTkLabel(
            header,
            text="Central de Diagnóstico, Telemetria & Benchmark (BeatSyncYtdl)",
            font=ctk.CTkFont(size=15, weight="bold"),
            text_color=TEXT_PRIMARY,
            anchor="w",
        ).grid(row=0, column=0, sticky="w", padx=14, pady=(10, 2))
        ctk.CTkLabel(
            header,
            text="Acompanhe em milissegundos BuscaID, Stream, CDN 4x Range, FFmpeg e proteção Anti-Bloqueio.",
            font=ctk.CTkFont(size=11),
            text_color=TEXT_MUTED,
            anchor="w",
        ).grid(row=1, column=0, sticky="w", padx=14, pady=(0, 10))

        btn_bar = ctk.CTkFrame(win, fg_color="transparent")
        btn_bar.grid(row=1, column=0, sticky="ew", padx=14, pady=(0, 8))

        log_box = ctk.CTkTextbox(
            win,
            font=ctk.CTkFont(family="Consolas", size=11),
            fg_color=BG_CARD_ALT,
            border_width=1,
            border_color=BORDER_SUBTLE,
            wrap="none",
        )
        log_box.grid(row=2, column=0, sticky="nsew", padx=14, pady=(0, 14))

        last_sig = {"val": None}

        def _render_report(force: bool = False) -> None:
            if not win.winfo_exists():
                return
            entries = LOGGER.entries()
            sig = (len(entries), entries[-1].formatted() if entries else "")
            if not force and sig == last_sig["val"]:
                return
            last_sig["val"] = sig
            env = LOGGER.build_env_report(self._current_settings_dict())
            body = (
                "\n".join(e.formatted() for e in entries)
                if entries
                else "(Nenhum evento registrado ainda — faça uma busca, download ou rode o Benchmark)"
            )
            full = f"{env}\n\n=== LOGS CRONOMETRADOS ({len(entries)} entradas) ===\n{body}\n"
            log_box.configure(state="normal")
            log_box.delete("1.0", "end")
            log_box.insert("1.0", full)
            log_box.see("end")
            log_box.configure(state="disabled")

        def _auto_refresh() -> None:
            if not win.winfo_exists():
                return
            _render_report(force=False)
            win.after(600, _auto_refresh)

        bench_btn = ctk.CTkButton(
            btn_bar,
            text=" Testar Benchmark (1 música)",
            image=ui_icon("bolt", 14, "#000000", "#000000"),
            compound="left",
            height=32,
            corner_radius=8,
            fg_color=SPOTIFY_GREEN,
            hover_color=SPOTIFY_GREEN_HOVER,
            text_color="#000000",
            font=ctk.CTkFont(size=12, weight="bold"),
        )

        def _run_bench() -> None:
            bench_btn.configure(state="disabled", text=" Rodando benchmark...")
            def _bg() -> None:
                res = NATIVE_YTDL.run_benchmark(
                    file_format=self._format.get() or "mp3",
                    bitrate=self._bitrate.get() or "192k",
                    normalize_volume=self._normalize_volume.get(),
                )
                def _done() -> None:
                    if win.winfo_exists():
                        bench_btn.configure(state="normal", text=" Testar Benchmark (1 música)")
                        _render_report(force=True)
                    self._show_toast(res)
                self.after(0, _done)
            threading.Thread(target=_bg, daemon=True).start()

        bench_btn.configure(command=_run_bench)
        bench_btn.grid(row=0, column=0, padx=(0, 8))

        def _copy_all() -> None:
            txt = LOGGER.export_full_report(self._current_settings_dict())
            self.clipboard_clear()
            self.clipboard_append(txt)
            self._show_toast("Relatório completo copiado!")

        ctk.CTkButton(
            btn_bar, text=" Copiar Relatório", image=ui_icon("copy", 14), compound="left", height=32, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            command=_copy_all,
        ).grid(row=0, column=1, padx=(0, 8))

        ctk.CTkButton(
            btn_bar, text=" Atualizar", image=ui_icon("refresh", 14), compound="left", height=32, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            command=lambda: _render_report(force=True),
        ).grid(row=0, column=2, padx=(0, 8))

        ctk.CTkButton(
            btn_bar, text=" Limpar Logs", image=ui_icon("trash", 14), compound="left", height=32, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_MUTED,
            command=lambda: (LOGGER.clear(), _render_report(force=True)),
        ).grid(row=0, column=3)

        _render_report(force=True)
        win.after(600, _auto_refresh)
        win.lift()
        win.focus_force()

    def _open_wifi_sync_window(self) -> None:
        win = ctk.CTkToplevel(self)
        win.title("BeatSync — Sync Direto PC <-> Celular (Wi-Fi)")
        win.geometry("760x540")
        win.minsize(640, 460)
        win.grid_columnconfigure(0, weight=1)
        win.grid_rowconfigure(4, weight=1)

        header = ctk.CTkFrame(win, fg_color=BG_CARD, corner_radius=10, border_width=1, border_color=BORDER_SUBTLE)
        header.grid(row=0, column=0, sticky="ew", padx=14, pady=(12, 8))
        header.grid_columnconfigure(0, weight=1)
        ctk.CTkLabel(
            header,
            text="Sync Direto PC <-> Celular pelo Wi-Fi",
            font=ctk.CTkFont(size=15, weight="bold"),
            text_color=TEXT_PRIMARY,
            anchor="w",
        ).grid(row=0, column=0, sticky="w", padx=14, pady=(10, 2))
        ctk.CTkLabel(
            header,
            text="Ligue o Wi-Fi Share no BeatSync Android (aba Offline) e clique em Procurar Celular.",
            font=ctk.CTkFont(size=11),
            text_color=TEXT_MUTED,
            anchor="w",
        ).grid(row=1, column=0, sticky="w", padx=14, pady=(0, 10))

        conn_row = ctk.CTkFrame(win, fg_color="transparent")
        conn_row.grid(row=1, column=0, sticky="ew", padx=14, pady=(0, 8))
        conn_row.grid_columnconfigure(0, weight=1)

        url_var = tk.StringVar(value="")
        url_entry = ctk.CTkEntry(
            conn_row,
            textvariable=url_var,
            height=34,
            placeholder_text="http://192.168.x.x:8765 (ou clique em Procurar Celular)",
            fg_color=BG_CARD_ALT,
            border_color=BORDER_SUBTLE,
        )
        url_entry.grid(row=0, column=0, sticky="ew", padx=(0, 8))

        state_box: Dict[str, Any] = {"url": None, "diff": None, "busy": False}

        status_card = ctk.CTkFrame(win, fg_color=BG_CARD, corner_radius=10, border_width=1, border_color=BORDER_SUBTLE)
        status_card.grid(row=2, column=0, sticky="ew", padx=14, pady=(0, 8))
        status_card.grid_columnconfigure(0, weight=1)

        summary_lbl = ctk.CTkLabel(
            status_card,
            text="Desconectado — clique em 'Procurar Celular' ou informe o endereço do Wi-Fi Share.",
            font=ctk.CTkFont(size=12, weight="bold"),
            text_color=TEXT_MUTED,
            anchor="w",
            justify="left",
        )
        summary_lbl.grid(row=0, column=0, sticky="w", padx=14, pady=(10, 4))

        detail_lbl = ctk.CTkLabel(
            status_card,
            text=f"Pasta do PC: {self._output_dir.get()}",
            font=ctk.CTkFont(size=11),
            text_color=TEXT_MUTED,
            anchor="w",
        )
        detail_lbl.grid(row=1, column=0, sticky="w", padx=14, pady=(0, 6))

        prog_bar = ctk.CTkProgressBar(status_card, progress_color=SPOTIFY_GREEN, height=6)
        prog_bar.set(0)
        prog_bar.grid(row=2, column=0, sticky="ew", padx=14, pady=(0, 10))

        act_row = ctk.CTkFrame(win, fg_color="transparent")
        act_row.grid(row=3, column=0, sticky="ew", padx=14, pady=(0, 8))

        log_box = ctk.CTkTextbox(
            win,
            font=ctk.CTkFont(family="Consolas", size=11),
            fg_color=BG_CARD_ALT,
            border_width=1,
            border_color=BORDER_SUBTLE,
        )
        log_box.grid(row=4, column=0, sticky="nsew", padx=14, pady=(0, 14))

        def _append_log(msg: str) -> None:
            def _ui() -> None:
                if not win.winfo_exists():
                    return
                log_box.configure(state="normal")
                log_box.insert("end", msg + "\n")
                log_box.see("end")
                log_box.configure(state="disabled")
            self.after(0, _ui)

        btn_sync_all = ctk.CTkButton(
            act_row, text="Sincronizar Tudo (PC <-> Celular)", height=34, corner_radius=8,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER, text_color="#000000",
            font=ctk.CTkFont(size=12, weight="bold"), state="disabled",
        )
        btn_pull = ctk.CTkButton(
            act_row, text="Celular -> PC (0)", height=34, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            state="disabled",
        )
        btn_push = ctk.CTkButton(
            act_row, text="PC -> Celular (0)", height=34, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            state="disabled",
        )
        btn_sync_cfg = ctk.CTkButton(
            act_row, text="Sync Playlists & Spotify", height=34, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=SPOTIFY_GREEN, text_color=SPOTIFY_GREEN,
            font=ctk.CTkFont(size=11, weight="bold"), state="disabled",
        )
        btn_sync_all.grid(row=0, column=0, padx=(0, 8))
        btn_pull.grid(row=0, column=1, padx=(0, 8))
        btn_push.grid(row=0, column=2, padx=(0, 8))
        btn_sync_cfg.grid(row=0, column=3)

        def _set_actions_state(diff: Optional[SyncDiff], busy: bool) -> None:
            state_box["busy"] = busy
            if busy or diff is None:
                btn_sync_all.configure(state="disabled")
                btn_pull.configure(state="disabled")
                btn_push.configure(state="disabled")
                btn_sync_cfg.configure(state="disabled")
                return
            n_pull = len(diff.phone_only)
            n_push = len(diff.pc_only)
            btn_pull.configure(text=f"Celular -> PC ({n_pull})", state="normal" if n_pull > 0 else "disabled")
            btn_push.configure(text=f"PC -> Celular ({n_push})", state="normal" if n_push > 0 else "disabled")
            btn_sync_all.configure(state="normal" if (n_pull + n_push) > 0 else "disabled")
            btn_sync_cfg.configure(state="normal")

        def _connect_and_compare(target_url: str) -> None:
            if state_box["busy"]:
                return
            _set_actions_state(None, True)
            summary_lbl.configure(text="Conectando e comparando bibliotecas...", text_color=TEXT_PRIMARY)
            prog_bar.set(0)

            def _bg() -> None:
                try:
                    info = fetch_phone_info(target_url)
                    remote = fetch_phone_tracks(info.url)
                    local = scan_pc_library(Path(self._output_dir.get()))
                    diff = compute_sync_diff(remote, local)
                    state_box["url"] = info.url
                    state_box["diff"] = diff
                    _append_log(
                        f"Conectado em {info.device} ({info.url}) — "
                        f"Celular: {diff.total_phone} | PC: {diff.total_pc} | "
                        f"Faltam no PC: {len(diff.phone_only)} | Faltam no Celular: {len(diff.pc_only)}"
                    )
                    def _ok() -> None:
                        if not win.winfo_exists():
                            return
                        url_var.set(info.url)
                        summary_lbl.configure(
                            text=f"Conectado: {info.device} · {diff.already_synced} sincronizada(s)",
                            text_color=SPOTIFY_GREEN,
                        )
                        detail_lbl.configure(
                            text=f"Celular: {diff.total_phone} | PC: {diff.total_pc} | Novas no Celular: {len(diff.phone_only)} | Novas no PC: {len(diff.pc_only)}"
                        )
                        _set_actions_state(diff, False)
                    self.after(0, _ok)
                except Exception as exc:
                    _append_log(f"ERRO ao conectar: {exc}")
                    def _err() -> None:
                        if win.winfo_exists():
                            summary_lbl.configure(text=f"Falha ao conectar: {exc}", text_color="#E5484D")
                            _set_actions_state(None, False)
                    self.after(0, _err)
            threading.Thread(target=_bg, daemon=True).start()

        def _discover() -> None:
            if state_box["busy"]:
                return
            summary_lbl.configure(text="Procurando BeatSync Android na rede Wi-Fi...", text_color=TEXT_PRIMARY)
            _append_log("Enviando descoberta UDP (porta 8766)...")
            def _bg() -> None:
                found = discover_phone_on_lan(timeout_sec=2.5)
                if found:
                    _append_log(f"Celular encontrado: {found.device} em {found.url} ({found.tracks} músicas)")
                    self.after(0, lambda u=found.url: _connect_and_compare(u))
                else:
                    _append_log("Nenhum celular respondeu ao broadcast. Verifique se o Wi-Fi Share está ligado ou digite o IP.")
                    self.after(0, lambda: win.winfo_exists() and summary_lbl.configure(
                        text="Nenhum celular encontrado automaticamente — digite o endereço do Wi-Fi Share.",
                        text_color="#E5A00D",
                    ))
            threading.Thread(target=_bg, daemon=True).start()

        def _run_sync(do_pull: bool, do_push: bool) -> None:
            url = state_box.get("url")
            diff: Optional[SyncDiff] = state_box.get("diff")
            if not url or diff is None or state_box["busy"]:
                return
            _set_actions_state(diff, True)
            t0 = time.monotonic()

            def _bg() -> None:
                total_ops = (len(diff.phone_only) if do_pull else 0) + (len(diff.pc_only) if do_push else 0)
                done_so_far = 0
                ok_pull = err_pull = ok_push = err_push = 0

                def _on_prog(cur: int, _tot: int, msg: str) -> None:
                    nonlocal done_so_far
                    pct = min(1.0, (done_so_far + cur) / max(1, total_ops))
                    self.after(0, lambda p=pct, m=msg: win.winfo_exists() and (prog_bar.set(p), detail_lbl.configure(text=m)))
                    _append_log(msg)

                if do_pull and diff.phone_only:
                    ok_pull, err_pull = pull_tracks_from_phone(url, diff.phone_only, Path(self._output_dir.get()), _on_prog)
                    done_so_far += len(diff.phone_only)
                if do_push and diff.pc_only:
                    ok_push, err_push = push_tracks_to_phone(url, diff.pc_only, _on_prog)
                    done_so_far += len(diff.pc_only)

                dt = time.monotonic() - t0
                msg = f"Sync concluído em {dt:.1f}s — Celular->PC: {ok_pull} OK ({err_pull} erro) | PC->Celular: {ok_push} OK ({err_push} erro)"
                _append_log(msg)
                LOGGER.log("WIFI-SYNC", msg)

                def _done() -> None:
                    if win.winfo_exists():
                        prog_bar.set(1.0)
                        summary_lbl.configure(text=msg, text_color=SPOTIFY_GREEN)
                        _set_actions_state(None, False)
                        _connect_and_compare(url)
                    self._show_toast(msg)
                self.after(0, _done)

            threading.Thread(target=_bg, daemon=True).start()

        btn_sync_all.configure(command=lambda: _run_sync(True, True))
        btn_pull.configure(command=lambda: _run_sync(True, False))
        btn_push.configure(command=lambda: _run_sync(False, True))

        def _sync_cfg() -> None:
            url = url_var.get().strip()
            if not url:
                return
            _append_log("Sincronizando playlists salvas e credenciais da API Spotify...")

            def _bg() -> None:
                try:
                    merged_pls, creds, msg = sync_config_and_playlists_with_phone(
                        base_url=url,
                        pc_saved_playlists=list(self._saved_playlists),
                        spotify_enabled=self._spotify_api_enabled.get(),
                        spotify_client_id=self._spotify_client_id.get(),
                        spotify_client_secret=self._spotify_client_secret.get(),
                    )
                    def _done() -> None:
                        self._saved_playlists = merged_pls
                        save_saved_playlists(self._saved_playlists)
                        if creds is not None:
                            en, cid, csec = creds
                            self._spotify_api_enabled.set(en)
                            self._spotify_client_id.set(cid)
                            self._spotify_client_secret.set(csec)
                            self._persist_settings()
                        _append_log(msg)
                        self._show_toast(msg)
                    self.after(0, _done)
                except Exception as exc:
                    _append_log(f"Erro ao sincronizar configs: {exc}")

            threading.Thread(target=_bg, daemon=True).start()

        btn_sync_cfg.configure(command=_sync_cfg)

        ctk.CTkButton(
            conn_row, text="Procurar Celular", image=ui_icon("wifi", 14, "#000000", "#000000"),
            compound="left", width=140, height=34, corner_radius=8,
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER, text_color="#000000",
            font=ctk.CTkFont(size=12, weight="bold"), command=_discover,
        ).grid(row=0, column=1, padx=(0, 6))
        ctk.CTkButton(
            conn_row, text="Conectar", width=90, height=34, corner_radius=8,
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY,
            command=lambda: url_var.get().strip() and _connect_and_compare(url_var.get().strip()),
        ).grid(row=0, column=2)

        log_box.configure(state="disabled")
        win.lift()
        win.focus_force()
        self.after(150, _discover)

    def _open_explore_browser(self, initial_site: str = "ytm") -> None:
        if self._explore_proc is not None and self._explore_proc.poll() is None:
            self._show_toast("Navegador interno já está aberto!")
            return
        try:
            proc, ipc_path = launch_explore_browser_subprocess(Path(__file__).resolve(), initial_site=initial_site)
            self._explore_proc = proc
            self._explore_ipc_path = ipc_path
            self._explore_last_ts = 0.0
            LOGGER.log("NAVEGADOR", f"Navegador interno aberto (site={initial_site}, sessão isolada)")
            self._show_toast("Navegador interno aberto — navegue e clique em 'Carregar'!")
            self.after(400, self._poll_explore_ipc)
        except Exception as exc:
            messagebox.showerror("Erro ao abrir navegador", str(exc))

    def _poll_explore_ipc(self) -> None:
        if self._is_closing:
            return
        proc = self._explore_proc
        ipc_path = self._explore_ipc_path
        if ipc_path and ipc_path.is_file():
            try:
                raw = ipc_path.read_text(encoding="utf-8").strip()
                if raw:
                    data = json.loads(raw)
                    ts = float(data.get("ts", 0.0))
                    url = str(data.get("url", "")).strip()
                    if url and ts > self._explore_last_ts:
                        self._explore_last_ts = ts
                        LOGGER.log("NAVEGADOR", f"Link importado do navegador interno: {url}")
                        self._switch_page("Download")
                        self._query_text.delete("1.0", "end")
                        self._query_text.insert("1.0", url)
                        self._update_sync_button_state()
                        self._show_toast("✓ Link recebido do navegador! Buscando...")
                        self.lift()
                        if not self._is_downloading:
                            self.after(80, self._on_search)
            except Exception as exc:
                LOGGER.log("ERRO", f"Falha ao importar link do navegador: {exc}")
        if proc is not None and proc.poll() is None:
            self.after(400, self._poll_explore_ipc)
        else:
            if proc is not None and proc.returncode == 2:
                self._show_toast("pywebview não instalado neste ambiente", tone="warn")
            if ipc_path:
                try:
                    ipc_path.unlink(missing_ok=True)
                except OSError:
                    pass
            self._explore_proc = None
            self._explore_ipc_path = None

    def _schedule_sleep_countdown(self, seconds: int = 30) -> None:
        if sys.platform != "win32":
            return
        dlg = ctk.CTkToplevel(self)
        dlg.title("Suspender computador")
        dlg.geometry("380x160")
        dlg.resizable(False, False)
        dlg.transient(self)
        dlg.grab_set()
        dlg.configure(fg_color=BG_CARD)

        cancelled = {"val": False}
        lbl = ctk.CTkLabel(
            dlg, text=f"Downloads concluídos!\n\nO computador será suspenso em {seconds}s...",
            font=ctk.CTkFont(size=13, weight="bold"), justify="center",
        )
        lbl.pack(expand=True, padx=20, pady=(18, 8))

        def _cancel() -> None:
            cancelled["val"] = True
            try:
                dlg.destroy()
            except tk.TclError:
                pass

        ctk.CTkButton(
            dlg, text="Cancelar suspensão", width=160, height=34,
            fg_color=ERROR_RED, hover_color="#C0392B", command=_cancel,
        ).pack(pady=(0, 16))
        dlg.protocol("WM_DELETE_WINDOW", _cancel)

        def _tick(rem: int) -> None:
            if cancelled["val"] or self._is_closing:
                return
            if rem <= 0:
                try:
                    dlg.destroy()
                except tk.TclError:
                    pass
                subprocess.run(["rundll32.exe", "powrprof.dll,SetSuspendState", "0,1,0"], check=False)
                return
            lbl.configure(text=f"Downloads concluídos!\n\nO computador será suspenso em {rem}s...")
            dlg.after(1000, lambda: _tick(rem - 1))

        dlg.after(1000, lambda: _tick(seconds - 1))

    def _add_song_row(self, song: Song, idx: int) -> None:
        row_id = self._make_row_id(idx, song)
        title, sub = self._format_song_title_and_sub(song, idx)
        duration = format_duration(song.duration)

        if getattr(song, "list_position", None) is None:
            song.list_position = idx + 1
        if getattr(song, "list_length", None) is None:
            song.list_length = len(self._resolved_songs)

        existing_path = None

        row_frame = ctk.CTkFrame(self._song_list, fg_color=BG_ROW, corner_radius=8)
        row_frame.grid(row=idx, column=0, sticky="ew", pady=2, padx=4)
        row_frame.grid_columnconfigure(2, weight=1)
        self._bind_row_hover(row_frame)

        selected = tk.BooleanVar(value=True)
        checkbox = ctk.CTkCheckBox(row_frame, text="", variable=selected, width=22, command=self._update_selection_label)
        checkbox.grid(row=0, column=0, padx=(10, 4), pady=8)
        checkbox.select()

        cover = ctk.CTkLabel(
            row_frame, text="♪", width=44, height=44, corner_radius=6,
            fg_color=BG_CARD_ALT, font=ctk.CTkFont(size=16),
        )
        cover.grid(row=0, column=1, padx=(0, 10), pady=7)

        # 2 linhas estilo Spotify: Título em negrito + Artista em cinza
        text_col = ctk.CTkFrame(row_frame, fg_color="transparent")
        text_col.grid(row=0, column=2, sticky="ew", padx=(0, 8), pady=6)
        text_col.grid_columnconfigure(0, weight=1)

        name_label = ctk.CTkLabel(
            text_col, text=title, anchor="w",
            font=ctk.CTkFont(size=13, weight="bold"), text_color=TEXT_PRIMARY,
        )
        name_label.grid(row=0, column=0, sticky="ew")

        sub_label = ctk.CTkLabel(
            text_col, text=sub, anchor="w",
            font=ctk.CTkFont(size=11), text_color=TEXT_MUTED,
        )
        sub_label.grid(row=1, column=0, sticky="ew")

        # Lado direito: duração + status pill + botões ▶ / 📂
        right_col = ctk.CTkFrame(row_frame, fg_color="transparent")
        right_col.grid(row=0, column=3, sticky="e", padx=(0, 10), pady=6)

        if duration:
            ctk.CTkLabel(
                right_col, text=duration, font=ctk.CTkFont(size=11), text_color=TEXT_MUTED, width=42
            ).grid(row=0, column=0, padx=(0, 8))

        status = ctk.CTkLabel(
            right_col, text="", font=ctk.CTkFont(size=10, weight="bold"),
            corner_radius=10, padx=8, pady=2,
        )
        status.grid(row=0, column=1, padx=(0, 6))

        play_btn = ctk.CTkButton(
            right_col, text="▶", width=28, height=26, corner_radius=13, font=ctk.CTkFont(size=11),
            fg_color=SPOTIFY_GREEN, hover_color=SPOTIFY_GREEN_HOVER,
            command=lambda rid=row_id: self._play_row_file(rid),
        )
        play_btn.grid(row=0, column=2, padx=(0, 4))
        add_tooltip(play_btn, "Reproduzir esta música no player padrão do Windows.")

        reveal_btn = ctk.CTkButton(
            right_col, text="📂", width=28, height=26, corner_radius=7, font=ctk.CTkFont(size=11),
            fg_color="transparent", border_width=1, border_color=BORDER_SUBTLE,
            text_color=TEXT_PRIMARY, command=lambda rid=row_id: self._reveal_row_file(rid),
        )
        reveal_btn.grid(row=0, column=3)
        add_tooltip(reveal_btn, "Mostrar este arquivo no Explorador de Arquivos.")

        if not existing_path:
            play_btn.grid_remove()
            reveal_btn.grid_remove()

        progress = ctk.CTkProgressBar(row_frame, height=4, progress_color=SPOTIFY_GREEN, corner_radius=2)
        progress.grid(row=1, column=0, columnspan=4, sticky="ew", padx=10, pady=(0, 6))
        progress.set(0)
        progress.grid_remove()

        row_frame._song_name = f"{title} {sub} {song.name} {song.artist}"  # type: ignore[attr-defined]
        self._song_rows[row_id] = {
            "frame": row_frame, "checkbox": checkbox, "selected": selected,
            "cover": cover, "progress": progress, "status": status,
            "name_label": name_label, "sub_label": sub_label,
            "song": song, "visible": True, "orig_idx": idx,
            "exists": bool(existing_path), "has_error": False, "file_path": existing_path,
            "play_btn": play_btn, "reveal_btn": reveal_btn,
        }
        self._bind_row_context_menu((row_frame, name_label, sub_label, cover), row_id)
        if existing_path:
            self._set_row_pill(row_id, "Já existe ✓", "ok")
        else:
            self._set_row_pill(row_id, "Pronta", "neutral")

        self._url_to_row_ids.setdefault(song.url, []).append(row_id)
        self._load_cover_async(row_id, song)
        self._apply_filter_to_row(row_id)

    def _apply_filter_to_row(self, row_id: str) -> None:
        row = self._song_rows[row_id]
        term = self._filter_text.get().strip().lower()
        name = getattr(row["frame"], "_song_name", "").lower()
        matches_text = (not term) or (term in name)
        if self._status_filter == "new":
            matches_status = not row.get("exists", False)
        elif self._status_filter == "error":
            matches_status = bool(row.get("has_error", False))
        else:
            matches_status = True
        visible = matches_text and matches_status
        row["visible"] = visible
        if visible:
            row["frame"].grid()
        else:
            row["frame"].grid_remove()

    def _update_status_filter_buttons(self) -> None:
        if not hasattr(self, "_only_new_btn"):
            return
        if self._status_filter == "new":
            self._only_new_btn.configure(fg_color=SPOTIFY_GREEN, text_color="white")
        else:
            self._only_new_btn.configure(fg_color=BG_NAV_ACTIVE, text_color=TEXT_PRIMARY)

        if self._status_filter == "error":
            self._only_error_btn.configure(
                fg_color=ERROR_RED, border_color=ERROR_RED, text_color="white"
            )
        else:
            self._only_error_btn.configure(
                fg_color="transparent", border_color=BORDER_SUBTLE, text_color=TEXT_PRIMARY
            )

    def _clear_all_filters(self) -> None:
        self._status_filter = "all"
        self._update_status_filter_buttons()
        self._filter_text.set("")
        self._apply_filter()

    def _toggle_only_new_filter(self) -> None:
        if self._status_filter == "new":
            self._status_filter = "all"
            self._update_status_filter_buttons()
            self._apply_filter()
            self._set_status("Mostrando todas as faixas")
            return
        self._status_filter = "new"
        self._update_status_filter_buttons()
        self._apply_filter()
        self._select_only_new_songs()

    def _toggle_only_error_filter(self) -> None:
        if self._status_filter == "error":
            self._status_filter = "all"
            self._update_status_filter_buttons()
            self._apply_filter()
            self._set_status("Mostrando todas as faixas")
            return
        err_count = sum(1 for r in self._song_rows.values() if r.get("has_error"))
        self._status_filter = "error"
        self._update_status_filter_buttons()
        self._apply_filter()
        if err_count == 0:
            self._show_toast("Nenhuma faixa com erro nesta lista", tone="warn")
        else:
            self._set_status(f"Mostrando {err_count} faixa(s) com erro")

    def _apply_filter(self) -> None:
        for row_id in self._song_rows:
            self._apply_filter_to_row(row_id)

    def _clear_song_list(self) -> None:
        if self._is_downloading:
            return
        if self._populate_after_id:
            try:
                self.after_cancel(self._populate_after_id)
            except tk.TclError:
                pass
            self._populate_after_id = None
        self._populate_batch = []
        self._populate_index = 0
        self._cover_pending.clear()
        self._hero_cover_url = None
        self._hero_card.grid_forget()

        for row in self._song_rows.values():
            row["frame"].destroy()
        self._song_rows.clear()
        self._url_to_row_ids.clear()
        self._song_progress.clear()
        self._resolved_songs.clear()
        self._active_download_songs.clear()
        self._failed_songs.clear()
        self._retry_btn.grid_remove()
        self._overall_progress.set(0)
        self._overall_label.configure(text="Progresso: 0%")
        self._update_selection_label()
        if hasattr(self, "_empty_label"):
            self._empty_label.grid(row=0, column=0, pady=48)

    def _get_selected_songs(self) -> List[Song]:
        selected: List[Song] = []
        for idx, song in enumerate(self._resolved_songs):
            row_id = self._make_row_id(idx, song)
            if row_id in self._song_rows and self._song_rows[row_id]["selected"].get():
                selected.append(song)
        return selected

    def _update_hero_card(self) -> None:
        if not self._resolved_songs:
            self._hero_card.grid_forget()
            return
        title = self._extract_history_title(self._resolved_songs)
        total = len(self._resolved_songs)
        selected_songs = self._get_selected_songs()
        existing_count = sum(1 for r in self._song_rows.values() if r.get("exists"))
        total_dur = sum((s.duration or 0) for s in selected_songs)
        est_mb = estimate_songs_size_mb(selected_songs, self._format.get(), self._bitrate.get())

        meta_parts = [f"{total} faixa(s)"]
        if existing_count:
            meta_parts.append(f"{existing_count} já baixada(s)")
        if selected_songs:
            if total_dur > 0:
                meta_parts.append(format_total_duration(total_dur))
            meta_parts.append(format_size_mb(est_mb))

        self._hero_title.configure(text=title)
        self._hero_meta.configure(text="  ·  ".join(meta_parts))
        self._hero_card.grid(row=2, column=0, sticky="ew", pady=(0, 8))

    def _update_selection_label(self) -> None:
        total = len(self._resolved_songs)
        selected_songs = self._get_selected_songs()
        selected_count = len(selected_songs)
        if total == 0:
            self._song_count_label.configure(text="Nenhuma música — clique em Buscar")
            self._download_btn.configure(text="Baixar selecionadas")
            self._hero_card.grid_forget()
        else:
            self._song_count_label.configure(text=f"Faixas ({selected_count} de {total} selecionadas)")
            self._download_btn.configure(text=f"Baixar selecionadas ({selected_count})")
            self._update_hero_card()

    def _iter_target_rows(self) -> List[Dict[str, Any]]:
        has_filter = bool(self._filter_text.get().strip()) or self._status_filter != "all"
        if has_filter:
            return [row for row in self._song_rows.values() if row.get("visible", True)]
        return list(self._song_rows.values())

    def _deselect_duplicates(self) -> None:
        seen = set()
        dups = 0
        for row in self._iter_target_rows():
            song: Song = row["song"]
            key = (
                re.sub(r"[^a-z0-9]+", "", (song.name or "").lower()),
                re.sub(r"[^a-z0-9]+", "", (song.artist or "").lower()),
            )
            if key in seen:
                row["selected"].set(False)
                row["checkbox"].deselect()
                dups += 1
            else:
                seen.add(key)
        self._update_selection_label()
        if dups:
            self._show_toast(f"✓ {dups} faixa(s) duplicada(s) desmarcada(s)")
        else:
            self._show_toast("Nenhuma faixa duplicada encontrada")

    def _select_only_new_songs(self) -> None:
        new_count = 0
        for row in self._iter_target_rows():
            is_new = not row.get("exists", False)
            row["selected"].set(is_new)
            if is_new:
                row["checkbox"].select()
                new_count += 1
            else:
                row["checkbox"].deselect()
        self._update_selection_label()
        self._set_status(f"{new_count} faixa(s) nova(s) selecionada(s)")

    def _select_all_songs(self) -> None:
        for row in self._iter_target_rows():
            row["selected"].set(True)
            row["checkbox"].select()
        self._update_selection_label()

    def _deselect_all_songs(self) -> None:
        for row in self._iter_target_rows():
            row["selected"].set(False)
            row["checkbox"].deselect()
        self._update_selection_label()

    def _invert_selection(self) -> None:
        for row in self._iter_target_rows():
            new_val = not row["selected"].get()
            row["selected"].set(new_val)
            if new_val:
                row["checkbox"].select()
            else:
                row["checkbox"].deselect()
        self._update_selection_label()

    def _begin_populate_song_list(self, songs: List[Song]) -> None:
        self._clear_song_list()
        self._status_filter = "all"
        self._update_status_filter_buttons()
        if self._filter_text.get().strip():
            self._filter_text.set("")
        self._resolved_songs = list(songs)
        if hasattr(self, "_empty_label"):
            self._empty_label.grid_forget()
        self._overall_label.configure(text=f"Carregando {len(songs)} faixa(s) na lista...")
        if not songs:
            self._update_selection_label()
            return
        self._hero_cover_url = songs[0].cover_url
        self._hero_cover.configure(image=None, text="♪")
        self._populate_batch = list(songs)
        self._populate_index = 0
        self._existing_check_gen += 1
        self._existing_check_done = False
        self._check_existing_files_async(list(songs), self._existing_check_gen)
        self._populate_song_batch()

    def _check_existing_files_async(self, songs: List[Song], gen: int) -> None:
        template = self._get_output_template()
        fmt = self._format.get()
        restrict = "ascii" if self._restrict_filenames.get() else None

        def worker() -> None:
            batch: List[Tuple[str, str]] = []
            for idx, song in enumerate(songs):
                if self._is_closing or gen != self._existing_check_gen:
                    return
                if getattr(song, "list_position", None) is None:
                    song.list_position = idx + 1
                if getattr(song, "list_length", None) is None:
                    song.list_length = len(songs)
                found = find_existing_song_file(song, template, fmt, restrict)
                if found is not None:
                    batch.append((self._make_row_id(idx, song), str(found)))
                    if len(batch) >= 25:
                        self._progress_queue.put({"type": "existing_batch", "gen": gen, "found": batch})
                        batch = []
            if batch:
                self._progress_queue.put({"type": "existing_batch", "gen": gen, "found": batch})
            self._progress_queue.put({"type": "existing_done", "gen": gen})

        threading.Thread(target=worker, daemon=True, name="existing-check").start()

    def _trigger_pending_download(self) -> None:
        self._pending_download = False
        only_new = self._pending_sync_only_new
        self._pending_sync_only_new = False
        if only_new:
            self._select_only_new_songs()
        selected = self._get_selected_songs()
        if selected:
            self._start_download(selected)
        elif only_new:
            self._set_status("Playlist já está 100% sincronizada — nenhuma música nova!")
            messagebox.showinfo("Sincronizada", "Todas as músicas desta playlist já estão baixadas.")
        elif self._running_queue:
            self.after(200, self._process_next_in_queue)

    def _populate_song_batch(self, batch_size: int = 8) -> None:
        self._populate_after_id = None
        end = min(self._populate_index + batch_size, len(self._populate_batch))
        for i in range(self._populate_index, end):
            self._add_song_row(self._populate_batch[i], i)
        self._populate_index = end
        if self._populate_index < len(self._populate_batch):
            self._populate_after_id = self.after(18, self._populate_song_batch)
        else:
            self._populate_batch = []
            self._overall_label.configure(text="Pronto — selecione as faixas e clique em Baixar selecionadas")
            self._update_selection_label()
            if self._pending_download and self._existing_check_done and not self._is_downloading:
                self._trigger_pending_download()

    # --- Busca e Download ---

    def _on_search(self) -> None:
        if self._is_downloading:
            return
        queries = self._get_queries()
        if not queries:
            messagebox.showwarning("Entrada vazia", "Digite ao menos uma URL ou busca.")
            return
        search_mode = self._search_source.get()
        all_yt = all(
            is_youtube_url(q) or (search_mode == "YT Music (vários)" and not q.startswith(("http://", "https://")))
            for q in queries
        )
        self._hide_clipboard_banner()
        self._set_busy(True)
        self._start_indeterminate_progress()

        if all_yt:
            has_ytm = any("music.youtube.com" in q.lower() for q in queries) or search_mode == "YT Music (vários)"
            loading_label = "Carregando do YouTube Music..." if has_ytm else "Carregando do YouTube..."
        elif any(is_youtube_url(q) for q in queries):
            loading_label = "Carregando do Spotify e YouTube..."
        else:
            loading_label = "Carregando do Spotify..."

        self._overall_label.configure(text=loading_label)
        self._set_status(loading_label)
        cookie = self._cookie_file.get().strip() or None
        browser_key = COOKIES_BROWSERS.get(self._cookies_browser.get(), None)
        clean_titles = self._clean_yt_titles.get()

        def worker() -> None:
            t_search = time.monotonic()
            LOGGER.log("BUSCA", f">>> Iniciando busca ({search_mode}): {' | '.join(queries)[:160]}")
            try:
                songs: List[Song] = []
                spotify_queries: List[str] = []
                for q in queries:
                    if is_deezer_url(q):
                        self._progress_queue.put({"type": "status", "message": "Carregando do Deezer..."})
                        songs.extend(fetch_deezer_songs(q))
                    elif is_youtube_url(q):
                        self._progress_queue.put({"type": "status", "message": "Carregando do YouTube Music / YouTube..."})
                        songs.extend(
                            fetch_youtube_songs(
                                q, cookie_file=cookie, cookies_browser=browser_key, clean_titles=clean_titles
                            )
                        )
                    elif search_mode == "YT Music (vários)" and not q.startswith(("http://", "https://")):
                        self._progress_queue.put({"type": "status", "message": f"Buscando '{q}' no YouTube Music..."})
                        songs.extend(search_ytmusic_songs(q, limit=15, clean_titles=clean_titles))
                    else:
                        spotify_queries.append(q)

                if spotify_queries:
                    if not self._ensure_spotdl(show_error=False, update_status=False):
                        self._progress_queue.put({"type": "search_error", "message": "Falha ao inicializar cliente Spotify."})
                        return
                    st = self._spotdl.downloader.settings
                    songs.extend(
                        get_simple_songs(
                            spotify_queries,
                            use_ytm_data=st["ytm_data"],
                            playlist_numbering=st["playlist_numbering"],
                            album_type=st["album_type"],
                            playlist_retain_track_cover=st["playlist_retain_track_cover"],
                        )
                    )
                if not songs:
                    self._progress_queue.put({"type": "search_error", "message": "Nenhuma música encontrada."})
                else:
                    self._progress_queue.put({"type": "songs", "songs": songs})
                    self._progress_queue.put({"type": "status", "message": f"{len(songs)} música(s) encontrada(s)"})
            except Exception as exc:
                self._progress_queue.put({"type": "search_error", "message": str(exc)})
            finally:
                self._progress_queue.put({"type": "idle"})

        threading.Thread(target=worker, daemon=True).start()

    def _on_download(self) -> None:
        if self._is_downloading:
            return
        if not self._resolved_songs:
            if not self._get_queries():
                messagebox.showwarning("Entrada vazia", "Digite ao menos uma URL ou busca.")
                return
            self._pending_download = True
            self._pending_sync_only_new = False
            self._on_search()
            return
        selected = self._get_selected_songs()
        if not selected:
            messagebox.showwarning("Nenhuma faixa selecionada", "Marque ao menos uma música.")
            return
        self._start_download(selected)

    def _retry_failed_downloads(self) -> None:
        if self._is_downloading or not self._failed_songs:
            return
        failed_copy = list(self._failed_songs)
        self._start_download(failed_copy)

    def _validate_before_download(self, songs: List[Song]) -> Tuple[bool, Optional[str]]:
        raw_out = self._output_dir.get().strip() or DEFAULT_OUTPUT
        out_path = Path(raw_out)
        try:
            out_path.mkdir(parents=True, exist_ok=True)
        except OSError as exc:
            messagebox.showerror(
                "Pasta de destino inacessível",
                f"Não foi possível acessar ou criar a pasta:\n{out_path}\n\n"
                f"Se for um pendrive ou HD externo, verifique se está conectado.\nDetalhe: {exc}",
            )
            return False, None

        try:
            free_mb = shutil.disk_usage(out_path).free / (1024 * 1024)
            est_mb = estimate_songs_size_mb(songs, self._format.get(), self._bitrate.get())
            if free_mb < est_mb:
                proceed = messagebox.askyesno(
                    "Pouco espaço em disco",
                    f"Espaço livre em {out_path}: {format_size_mb(free_mb).lstrip('~')}\n"
                    f"Tamanho estimado das {len(songs)} faixas: {format_size_mb(est_mb)}\n\n"
                    "Deseja continuar mesmo assim?",
                )
                if not proceed:
                    return False, None
        except OSError:
            pass

        cookie = self._cookie_file.get().strip()
        if cookie and not Path(cookie).is_file():
            proceed = messagebox.askyesno(
                "Arquivo de cookies não encontrado",
                f"O arquivo configurado não existe:\n{cookie}\n\n"
                "Deseja continuar o download sem cookies?",
            )
            if not proceed:
                return False, None
            return True, ""

        return True, None

    def _start_download(self, songs: List[Song]) -> None:
        ok, cookie_override = self._validate_before_download(songs)
        if not ok:
            return

        self._cancel_event.clear()
        self._song_progress.clear()
        self._failed_songs.clear()
        self._retry_btn.grid_remove()
        self._active_download_songs = list(songs)
        self._download_start_ts = time.time()

        for idx, song in enumerate(songs, 1):
            if getattr(song, "list_position", None) is None:
                song.list_position = idx
            if getattr(song, "list_length", None) is None:
                song.list_length = len(songs)

        for song in songs:
            for row_id in self._url_to_row_ids.get(song.url, []):
                if row_id in self._song_rows:
                    row = self._song_rows[row_id]
                    row["progress"].grid()
                    row["progress"].set(0)
                    self._set_row_pill(row_id, "Na fila", "neutral")

        self._overall_progress.set(0)
        self._overall_label.configure(text=f"Progresso: 0% (0/{len(songs)})")
        self._set_busy(True)

        is_pioneer = self._is_pioneer_mode()
        do_cover = self._pioneer_cover.get() and self._embed_cover.get()
        embed_cover = self._embed_cover.get()
        use_turbo = self._use_turbo_engine.get()
        download_lyrics = self._generate_lrc.get()
        browser_key = COOKIES_BROWSERS.get(self._cookies_browser.get(), None)
        concurrency_count = max(1, self._threads.get())
        dl_settings_snapshot = self._build_downloader_settings(cookie_override=cookie_override)

        mode_tag = "Turbo" if use_turbo else "Clássico"
        status_msg = (
            f"Baixando {len(songs)} música(s) ({concurrency_count}x · {mode_tag} · Pioneer)..."
            if is_pioneer
            else f"Baixando {len(songs)} música(s) ({concurrency_count}x · {mode_tag})..."
        )
        self._set_status(status_msg)
        LOGGER.log(
            "SISTEMA",
            f">>> Iniciando lote: {len(songs)} faixa(s) | motor={mode_tag} | {concurrency_count}x | fmt={dl_settings_snapshot['format']} | br={dl_settings_snapshot['bitrate']} | norm={self._normalize_volume.get()} | sb={self._sponsor_block.get()} | capa={embed_cover}",
        )

        def worker() -> None:
            needs_spotify = any(not is_youtube_song(s) for s in songs)
            if needs_spotify and not use_turbo and not self._ensure_spotdl(
                show_error=False, update_status=False, cookie_override=cookie_override
            ):
                self._progress_queue.put({"type": "download_error", "message": "Falha ao inicializar SpotDL."})
                self._progress_queue.put({"type": "done", "results": [], "cancelled": False})
                return

            loop = asyncio.ProactorEventLoop() if sys.platform == "win32" else asyncio.new_event_loop()
            asyncio.set_event_loop(loop)
            sem = asyncio.Semaphore(concurrency_count)
            spotdl_init_lock = threading.Lock()
            downloader = self._spotdl.downloader if self._spotdl is not None else None
            if downloader is not None:
                downloader.loop = loop
                downloader.semaphore = sem
                downloader.progress_handler.set_songs(songs)
                downloader.progress_handler.set_song_count(len(songs))
            results: List[Tuple[Song, Optional[Path]]] = []

            def _get_fallback_downloader():
                nonlocal downloader
                with spotdl_init_lock:
                    if downloader is None:
                        if self._ensure_spotdl(
                            show_error=False, update_status=False, cookie_override=cookie_override
                        ) and self._spotdl is not None:
                            downloader = self._spotdl.downloader
                            downloader.loop = loop
                            downloader.semaphore = sem
                            downloader.progress_handler.set_songs(songs)
                            downloader.progress_handler.set_song_count(len(songs))
                    return downloader

            async def post_process(song: Song, path: Path) -> None:
                if do_cover:
                    self._progress_queue.put({
                        "type": "song_status", "url": song.url, "message": "Capa Pioneer...",
                    })
                    await asyncio.to_thread(optimize_cover_for_pioneer, path, 500)
                self._progress_queue.put({"type": "song_saved", "url": song.url, "path": str(path)})

            async def download_one(song: Song) -> Optional[Tuple[Song, Optional[Path]]]:
                async with sem:
                    if self._cancel_event.is_set():
                        return None
                    try:
                        st = dl_settings_snapshot

                        def _yt_prog(pct: int, msg: str) -> None:
                            self._progress_queue.put({
                                "type": "song",
                                "url": song.url,
                                "name": song.display_name,
                                "progress": pct,
                                "message": msg,
                                "path": None,
                            })

                        if is_youtube_song(song):
                            path = await asyncio.to_thread(
                                download_youtube_song,
                                song=song,
                                output_template=st["output"],
                                file_format=st["format"],
                                bitrate=st["bitrate"],
                                restrict=st["restrict"],
                                overwrite=st["overwrite"],
                                normalize_volume=self._normalize_volume.get(),
                                sponsor_block=self._sponsor_block.get(),
                                embed_cover=embed_cover,
                                download_lyrics=download_lyrics,
                                use_turbo=use_turbo,
                                cookie_file=st.get("cookie_file"),
                                cookies_browser=browser_key,
                                progress_cb=_yt_prog,
                            )
                            res: Tuple[Song, Optional[Path]] = (song, path)
                        else:
                            turbo_path: Optional[Path] = None
                            if use_turbo:
                                turbo_path = await asyncio.to_thread(
                                    download_song_turbo_or_none,
                                    song=song,
                                    output_template=st["output"],
                                    file_format=st["format"],
                                    bitrate=st["bitrate"],
                                    restrict=st["restrict"],
                                    overwrite=st["overwrite"],
                                    normalize_volume=self._normalize_volume.get(),
                                    sponsor_block=self._sponsor_block.get(),
                                    embed_cover=embed_cover,
                                    download_lyrics=download_lyrics,
                                    progress_cb=_yt_prog,
                                )
                            if turbo_path is not None:
                                res = (song, turbo_path)
                            else:
                                fb_dl = await asyncio.to_thread(_get_fallback_downloader)
                                if fb_dl is None:
                                    raise RuntimeError("Fallback SpotDL indisponível.")
                                LOGGER.log("SPOTDL-FB", f"Fallback SpotDL acionado para '{song.name}'")
                                res = await fb_dl.async_search_and_download(song)

                        if res and res[1] and Path(res[1]).exists():
                            await post_process(song, Path(res[1]))
                        return res
                    except Exception as exc:
                        self._progress_queue.put({
                            "type": "song_error",
                            "url": song.url,
                            "name": song.display_name,
                            "error": str(exc),
                        })
                        return song, None

            async def download_all() -> List[Optional[Tuple[Song, Optional[Path]]]]:
                out = await asyncio.gather(*(download_one(song) for song in songs))
                if is_pioneer:
                    base_time = time.time()
                    for idx, res in enumerate(out):
                        if res is not None:
                            _s, path = res
                            if path and Path(path).exists():
                                file_ts = base_time + (idx * 2)
                                try:
                                    os.utime(str(path), (file_ts, file_ts))
                                except OSError:
                                    pass
                return out

            try:
                results = [r for r in loop.run_until_complete(download_all()) if r is not None]
            except Exception as exc:
                self._progress_queue.put({"type": "download_error", "message": str(exc)})
            finally:
                cancelled = self._cancel_event.is_set()
                self._progress_queue.put({"type": "done", "results": results, "cancelled": cancelled})
                loop.close()

        self._download_thread = threading.Thread(target=worker, daemon=True)
        self._download_thread.start()

    def _finish_download(self, results: List[Tuple[Song, Optional[Path]]], cancelled: bool = False) -> None:
        self._set_busy(False)
        self._active_download_songs.clear()
        self.title(APP_TITLE)

        success = sum(1 for _, path in results if path is not None)
        self._failed_songs = [song for song, path in results if path is None]
        failed = len(self._failed_songs)

        if failed > 0:
            self._retry_btn.configure(text=f"Tentar falhas ({failed})")
            self._retry_btn.grid()
        else:
            self._retry_btn.grid_remove()

        if results and not cancelled:
            self._overall_progress.set(1.0)
        elif not results:
            self._overall_progress.set(0)

        if cancelled:
            self._running_queue = False
            self._overall_label.configure(text=f"Interrompido — {success} baixada(s)")
            self._set_status(f"Download interrompido ({success} concluída(s))")
            LOGGER.log("RESUMO ★", f"Lote interrompido: {success} concluída(s), {failed} falha(s)")
        else:
            elapsed_s = max(0.1, time.time() - self._download_start_ts) if self._download_start_ts else 0.0
            self._overall_label.configure(text=f"Concluído — {success} baixada(s), {failed} falha(s)")
            self._set_status(f"Finalizado: {success}/{len(results)} com sucesso")
            LOGGER.log("RESUMO ★", f"Lote concluído em {elapsed_s:.1f}s: {success} sucesso(s), {failed} falha(s)")

        self._update_selection_label()

        if self._resolved_songs and self._get_queries():
            dl_urls = {song.url for song, path in results if path is not None}
            self._record_history("\n".join(self._get_queries()), self._resolved_songs, downloaded_urls=dl_urls)

        if failed:
            self._log_error(f"Resumo: {failed} faixa(s) com falha.")

        if self._running_queue and not cancelled:
            self.after(300, self._process_next_in_queue)
            return

        if not cancelled and self._sound_on_finish.get():
            play_completion_sound()

        if not cancelled and results and self._open_folder_on_finish.get():
            self._open_output_folder()

        if not cancelled and results and self._sleep_on_finish.get():
            self._schedule_sleep_countdown()
            return

        if cancelled:
            messagebox.showinfo("Download interrompido", f"{success} música(s) baixada(s) antes de parar.")
        elif failed:
            messagebox.showwarning(
                "Concluído com falhas",
                f"{success} OK · {failed} falha(s).\n\nVeja o log ou clique em 'Tentar falhas ({failed})'.",
            )
        elif results:
            messagebox.showinfo("Concluído", f"{success} música(s) salvas em:\n{self._output_dir.get()}")

    def _on_cancel(self) -> None:
        if not self._is_downloading:
            return
        self._running_queue = False
        self._cancel_event.set()
        self._set_status("Parando após as faixas em andamento...")


def main() -> None:
    if "--explore-browser" in sys.argv:
        site = "ytm"
        ipc_file = ""
        for arg in sys.argv[1:]:
            if arg.startswith("--site="):
                site = arg.split("=", 1)[1]
            elif arg.startswith("--ipc="):
                ipc_file = arg.split("=", 1)[1]
        if ipc_file:
            sys.exit(run_explore_browser_process(site, ipc_file))
        sys.exit(0)

    if sys.platform == "win32":
        try:
            import ctypes

            ctypes.windll.shell32.SetCurrentProcessExplicitAppUserModelID("BeatSync.Desktop.1")
        except Exception:
            pass
    app = SpotdlGUI()
    app.mainloop()


if __name__ == "__main__":
    main()
