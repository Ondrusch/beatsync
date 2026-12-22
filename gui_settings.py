"""Persistência de configurações, histórico, presets e playlists salvas (Sync) da GUI."""

from __future__ import annotations

import json
import os
import sys
import tempfile
from datetime import datetime
from pathlib import Path
from typing import Any, Dict, List
from urllib.parse import parse_qsl, urlencode, urlparse, urlunparse

MAX_HISTORY = 40
_TRACKING_PARAMS = {"si", "utm_source", "utm_medium", "utm_campaign", "pi", "nd", "dlsi", "pt"}

PRESETS: Dict[str, Dict[str, Any]] = {
    "Pioneer Carro (Pro)": {
        "format": "mp3",
        "bitrate": "320k",
        "download_mode": "Ordem da playlist (Pioneer / Sequencial)",
        "output_layout": "Pasta por playlist",
        "name_format": "Música - Artista",
        "playlist_numbering": True,
        "restrict_filenames": True,
        "pioneer_cover": True,
        "normalize_volume": True,
        "overwrite": "skip",
    },
    "YT Music HQ (Cookies)": {
        "format": "m4a",
        "bitrate": "disable",
        "download_mode": "Mais rápido (Downloads simultâneos)",
        "output_layout": "Pasta por playlist",
        "name_format": "Música - Artista",
        "playlist_numbering": False,
        "restrict_filenames": False,
        "pioneer_cover": False,
        "normalize_volume": False,
        "overwrite": "skip",
    },
    "Biblioteca FLAC": {
        "format": "flac",
        "bitrate": "auto",
        "download_mode": "Mais rápido (Downloads simultâneos)",
        "output_layout": "Pasta por álbum",
        "name_format": "Artista - Música",
        "playlist_numbering": False,
        "restrict_filenames": False,
        "pioneer_cover": False,
        "normalize_volume": False,
        "overwrite": "skip",
    },
    "Rápido MP3": {
        "format": "mp3",
        "bitrate": "192k",
        "download_mode": "Mais rápido (Downloads simultâneos)",
        "output_layout": "Mesma pasta (todas juntas)",
        "name_format": "Música - Artista",
        "playlist_numbering": False,
        "restrict_filenames": False,
        "pioneer_cover": False,
        "normalize_volume": False,
        "overwrite": "skip",
    },
}


def get_app_dir() -> Path:
    """Retorna o diretório persistente do app (compatível com PyInstaller one-file)."""
    if getattr(sys, "frozen", False):
        base = Path(sys.executable).resolve().parent
    else:
        base = Path(__file__).resolve().parent

    try:
        base.mkdir(parents=True, exist_ok=True)
        probe = base / ".write_test"
        probe.touch(exist_ok=True)
        probe.unlink(missing_ok=True)
        return base
    except OSError:
        appdata = os.environ.get("APPDATA")
        fallback = (Path(appdata) if appdata else Path.home()) / "spotdl-gui"
        fallback.mkdir(parents=True, exist_ok=True)
        return fallback


APP_DATA_DIR = get_app_dir()
SETTINGS_FILE = APP_DATA_DIR / "settings.json"
HISTORY_FILE = APP_DATA_DIR / "history.json"
SYNC_FILE = APP_DATA_DIR / "saved_playlists.json"


def _write_json_atomic(path: Path, data: Any) -> None:
    """Salva JSON de forma atômica para evitar corrupção em caso de falha."""
    try:
        path.parent.mkdir(parents=True, exist_ok=True)
        fd, tmp_name = tempfile.mkstemp(dir=str(path.parent), prefix=f".{path.name}.", suffix=".tmp")
        try:
            with os.fdopen(fd, "w", encoding="utf-8") as file:
                json.dump(data, file, indent=2, ensure_ascii=False)
            os.replace(tmp_name, path)
        except Exception:
            try:
                os.unlink(tmp_name)
            except OSError:
                pass
            raise
    except OSError:
        pass


def normalize_spotify_url(url: str) -> str:
    """Remove parâmetros de rastreamento de URLs do Spotify (si, utm_*, pi, etc.)."""
    raw = url.strip()
    if not raw.startswith(("http://", "https://")):
        return raw
    try:
        parsed = urlparse(raw)
        if "spotify.com" not in parsed.netloc.lower():
            return raw
        filtered = [
            (k, v) for k, v in parse_qsl(parsed.query, keep_blank_values=False)
            if k.lower() not in _TRACKING_PARAMS
        ]
        cleaned = parsed._replace(query=urlencode(filtered), fragment="")
        return urlunparse(cleaned)
    except ValueError:
        return raw


def normalize_query(query: str) -> str:
    """Normaliza todas as linhas de uma busca."""
    lines = [normalize_spotify_url(line) for line in query.splitlines() if line.strip()]
    return "\n".join(lines)


def load_settings() -> Dict[str, Any]:
    if not SETTINGS_FILE.exists():
        return {}
    try:
        with open(SETTINGS_FILE, encoding="utf-8") as file:
            data = json.load(file)
            return data if isinstance(data, dict) else {}
    except (json.JSONDecodeError, OSError):
        return {}


def save_settings(data: Dict[str, Any]) -> None:
    _write_json_atomic(SETTINGS_FILE, data)


def load_history() -> List[Dict[str, Any]]:
    if not HISTORY_FILE.exists():
        return []
    try:
        with open(HISTORY_FILE, encoding="utf-8") as file:
            items = json.load(file)
            return items if isinstance(items, list) else []
    except (json.JSONDecodeError, OSError):
        return []


def append_history(entry: Dict[str, Any]) -> List[Dict[str, Any]]:
    history = load_history()
    norm_query = normalize_query(str(entry.get("query", "")))
    if not norm_query:
        return history
    entry = dict(entry)
    entry["query"] = norm_query
    history = [item for item in history if normalize_query(str(item.get("query", ""))) != norm_query]
    entry["date"] = entry.get("date") or datetime.now().strftime("%d/%m/%Y %H:%M")
    history.insert(0, entry)
    history = history[:MAX_HISTORY]
    _write_json_atomic(HISTORY_FILE, history)
    return history


def delete_history_item(query: str) -> List[Dict[str, Any]]:
    norm = normalize_query(query)
    history = [item for item in load_history() if normalize_query(str(item.get("query", ""))) != norm]
    _write_json_atomic(HISTORY_FILE, history)
    return history


def clear_history() -> None:
    _write_json_atomic(HISTORY_FILE, [])


def load_saved_playlists() -> List[Dict[str, Any]]:
    if not SYNC_FILE.exists():
        return []
    try:
        with open(SYNC_FILE, encoding="utf-8") as file:
            items = json.load(file)
            return items if isinstance(items, list) else []
    except (json.JSONDecodeError, OSError):
        return []


def save_playlist_favorite(url: str, title: str, song_count: int = 0) -> List[Dict[str, Any]]:
    items = load_saved_playlists()
    norm = normalize_query(url)
    if not norm:
        return items
    now = datetime.now().strftime("%d/%m/%Y %H:%M")
    items = [it for it in items if normalize_query(str(it.get("url", ""))) != norm]
    items.insert(
        0,
        {
            "url": norm,
            "title": title.strip() or norm,
            "song_count": song_count,
            "last_sync": now,
        },
    )
    _write_json_atomic(SYNC_FILE, items)
    return items


def delete_saved_playlist(url: str) -> List[Dict[str, Any]]:
    norm = normalize_query(url)
    items = [it for it in load_saved_playlists() if normalize_query(str(it.get("url", ""))) != norm]
    _write_json_atomic(SYNC_FILE, items)
    return items


def export_beatsync_backup_json(current_settings: Dict[str, Any]) -> str:
    """Exporta playlists do Sync e configurações em JSON 100% compatível com o BeatSync Android."""
    playlists = load_saved_playlists()
    payload = {
        "app": "BeatSync",
        "version": 2,
        "exportedAt": datetime.now().strftime("%d/%m/%Y %H:%M"),
        "settings": {
            "format": current_settings.get("format", "mp3"),
            "bitrate": current_settings.get("bitrate", "192k"),
            "embedCover": bool(current_settings.get("embed_cover", True)),
            "cleanYouTubeTitles": bool(current_settings.get("clean_youtube_titles", True)),
            "playlistNumbering": bool(current_settings.get("playlist_numbering", False)),
            "sponsorBlock": bool(current_settings.get("sponsor_block", False)),
            "normalizeAudio": bool(current_settings.get("normalize_volume", False)),
            "downloadLyrics": bool(current_settings.get("download_lyrics", False)),
            "titleCaseMode": current_settings.get("title_case_mode", "Modo Título"),
        },
        "saved_playlists": [
            {
                "url": p.get("url", ""),
                "title": p.get("title", ""),
                "songCount": int(p.get("song_count", p.get("songCount", 0)) or 0),
                "lastSync": p.get("last_sync", p.get("lastSync", "")),
            }
            for p in playlists
        ],
    }
    return json.dumps(payload, indent=2, ensure_ascii=False)


def import_beatsync_backup_json(raw_json: str) -> tuple[int, Dict[str, Any]]:
    """Importa backup JSON do BeatSync Desktop ou Android. Retorna (qtd_playlists_adicionadas, settings_dict)."""
    data = json.loads(raw_json)
    added = 0
    arr = data.get("saved_playlists") or data.get("playlists") or []
    existing = load_saved_playlists()
    seen = {normalize_query(str(it.get("url", ""))) for it in existing}
    now = datetime.now().strftime("%d/%m/%Y %H:%M")

    for item in arr:
        if not isinstance(item, dict):
            continue
        url = normalize_query(str(item.get("url", "")))
        if not url or url in seen:
            continue
        existing.insert(
            0,
            {
                "url": url,
                "title": str(item.get("title") or item.get("name") or url),
                "song_count": int(item.get("songCount", item.get("song_count", 0)) or 0),
                "last_sync": str(item.get("lastSync") or item.get("last_sync") or now),
            },
        )
        seen.add(url)
        added += 1

    if added > 0:
        _write_json_atomic(SYNC_FILE, existing)

    imported_settings: Dict[str, Any] = {}
    s = data.get("settings")
    if isinstance(s, dict):
        if "format" in s:
            imported_settings["format"] = s["format"]
        if "bitrate" in s:
            imported_settings["bitrate"] = s["bitrate"]
        if "embedCover" in s:
            imported_settings["embed_cover"] = bool(s["embedCover"])
        if "cleanYouTubeTitles" in s:
            imported_settings["clean_youtube_titles"] = bool(s["cleanYouTubeTitles"])
        if "playlistNumbering" in s:
            imported_settings["playlist_numbering"] = bool(s["playlistNumbering"])
        if "sponsorBlock" in s:
            imported_settings["sponsor_block"] = bool(s["sponsorBlock"])
        if "normalizeAudio" in s:
            imported_settings["normalize_volume"] = bool(s["normalizeAudio"])
        if "downloadLyrics" in s:
            imported_settings["download_lyrics"] = bool(s["downloadLyrics"])
        if "titleCaseMode" in s:
            imported_settings["title_case_mode"] = str(s["titleCaseMode"])
    return added, imported_settings
