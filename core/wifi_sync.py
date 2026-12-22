"""Cliente de Sincronização Direta PC <-> Celular pelo Wi-Fi (BeatSync Wi-Fi Sync).

- Descoberta automática do celular na rede local via UDP broadcast (porta 8766)
- Comparação inteligente por (pasta normalizada, nome do arquivo normalizado) para nunca duplicar
- Pull (Celular -> PC) e Push (PC -> Celular) com streaming direto e progresso em tempo real
"""

from __future__ import annotations

import json
import os
import re
import socket
import time
import unicodedata
from dataclasses import dataclass
from pathlib import Path
from typing import Callable, Dict, List, Optional, Tuple
from urllib.parse import quote

import requests

DISCOVERY_PORT = 8766
AUDIO_EXTS = {".mp3", ".m4a", ".opus", ".flac", ".ogg", ".wav"}


@dataclass
class PhoneDeviceInfo:
    url: str
    device: str
    tracks: int
    folders: int


@dataclass
class RemoteTrack:
    idx: int
    title: str
    artist: str
    folder: str
    filename: str
    size: int


@dataclass
class LocalTrack:
    path: Path
    folder: str
    filename: str
    size: int


@dataclass
class SyncDiff:
    phone_only: List[RemoteTrack]
    pc_only: List[LocalTrack]
    already_synced: int
    total_phone: int
    total_pc: int


def _norm_key(folder: str, filename: str) -> str:
    def _clean(s: str) -> str:
        s = unicodedata.normalize("NFKD", s).encode("ascii", "ignore").decode("ascii").lower()
        s = re.sub(r"^\d{1,3}[\.\-\s]+", "", s)  # ignora prefixo "01. "
        s = re.sub(r"\.(mp3|m4a|opus|flac|ogg|wav)$", "", s)
        s = re.sub(r"[^a-z0-9]+", "", s)
        return s

    return f"{_clean(folder)}|{_clean(filename)}"


def discover_phone_on_lan(timeout_sec: float = 2.0) -> Optional[PhoneDeviceInfo]:
    """Envia broadcast UDP para porta 8766 e retorna o primeiro BeatSync Android encontrado."""
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        sock.settimeout(timeout_sec)
        payload = b"BEATSYNC_DISCOVER"
        # Envia para broadcast global + sub-rede local
        sock.sendto(payload, ("255.255.255.255", DISCOVERY_PORT))
        t_end = time.monotonic() + timeout_sec
        while time.monotonic() < t_end:
            try:
                data, (ip, _port) = sock.recvfrom(2048)
                obj = json.loads(data.decode("utf-8", errors="replace"))
                url = str(obj.get("url") or f"http://{ip}:8765").rstrip("/")
                return PhoneDeviceInfo(
                    url=url,
                    device=str(obj.get("device") or "BeatSync Android"),
                    tracks=int(obj.get("tracks") or 0),
                    folders=int(obj.get("folders") or 0),
                )
            except socket.timeout:
                break
            except Exception:
                continue
    except Exception:
        return None
    finally:
        sock.close()
    return None


def fetch_phone_info(base_url: str) -> PhoneDeviceInfo:
    base = base_url.strip().rstrip("/")
    if not base.startswith("http"):
        base = "http://" + base
    r = requests.get(f"{base}/api/info", timeout=5)
    r.raise_for_status()
    obj = r.json()
    return PhoneDeviceInfo(
        url=base,
        device=str(obj.get("device") or "BeatSync Android"),
        tracks=int(obj.get("tracks") or 0),
        folders=int(obj.get("folders") or 0),
    )


def fetch_phone_tracks(base_url: str) -> List[RemoteTrack]:
    base = base_url.strip().rstrip("/")
    if not base.startswith("http"):
        base = "http://" + base
    r = requests.get(f"{base}/api/tracks", timeout=10)
    r.raise_for_status()
    out: List[RemoteTrack] = []
    for item in r.json():
        out.append(
            RemoteTrack(
                idx=int(item.get("idx", 0)),
                title=str(item.get("title") or ""),
                artist=str(item.get("artist") or ""),
                folder=str(item.get("folder") or "BeatSync"),
                filename=str(item.get("filename") or f"{item.get('title', 'faixa')}.mp3"),
                size=int(item.get("size") or 0),
            )
        )
    return out


def scan_pc_library(output_dir: Path) -> List[LocalTrack]:
    out: List[LocalTrack] = []
    if not output_dir.is_dir():
        return out
    for root, _dirs, files in os.walk(output_dir):
        root_p = Path(root)
        try:
            rel = root_p.relative_to(output_dir)
            folder = rel.parts[0] if rel.parts else "BeatSync"
        except ValueError:
            folder = root_p.name or "BeatSync"
        for fn in files:
            p = root_p / fn
            if p.suffix.lower() in AUDIO_EXTS:
                try:
                    sz = p.stat().st_size
                except OSError:
                    sz = 0
                if sz >= 4096:
                    out.append(LocalTrack(path=p, folder=folder, filename=fn, size=sz))
    return out


def compute_sync_diff(remote_tracks: List[RemoteTrack], local_tracks: List[LocalTrack]) -> SyncDiff:
    local_keys = {_norm_key(t.folder, t.filename) for t in local_tracks}
    local_name_only = {_norm_key("", t.filename) for t in local_tracks}
    remote_keys = {_norm_key(t.folder, t.filename) for t in remote_tracks}
    remote_name_only = {_norm_key("", t.filename) for t in remote_tracks}

    phone_only = [
        t for t in remote_tracks
        if _norm_key(t.folder, t.filename) not in local_keys
        and _norm_key("", t.filename) not in local_name_only
    ]
    pc_only = [
        t for t in local_tracks
        if _norm_key(t.folder, t.filename) not in remote_keys
        and _norm_key("", t.filename) not in remote_name_only
    ]
    synced = max(0, len(remote_tracks) - len(phone_only))
    return SyncDiff(
        phone_only=phone_only,
        pc_only=pc_only,
        already_synced=synced,
        total_phone=len(remote_tracks),
        total_pc=len(local_tracks),
    )


def pull_tracks_from_phone(
    base_url: str,
    tracks: List[RemoteTrack],
    output_dir: Path,
    progress_cb: Optional[Callable[[int, int, str], None]] = None,
) -> Tuple[int, int]:
    """Baixa faixas novas do celular para o PC organizadas por pasta."""
    base = base_url.strip().rstrip("/")
    ok = 0
    err = 0
    total = len(tracks)
    sess = requests.Session()
    for i, tr in enumerate(tracks, 1):
        if progress_cb:
            progress_cb(i, total, f"Celular -> PC: {tr.filename}")
        safe_folder = re.sub(r'[<>:"/\\|?*]', "_", tr.folder).strip() or "BeatSync"
        safe_name = re.sub(r'[<>:"/\\|?*]', "_", tr.filename).strip() or f"{tr.title}.mp3"
        dest_dir = output_dir / safe_folder
        dest_dir.mkdir(parents=True, exist_ok=True)
        dest_file = dest_dir / safe_name
        try:
            with sess.get(f"{base}/file?idx={tr.idx}", stream=True, timeout=60) as resp:
                resp.raise_for_status()
                with open(dest_file, "wb") as f:
                    for chunk in resp.iter_content(chunk_size=65536):
                        if chunk:
                            f.write(chunk)
            ok += 1
        except Exception:
            err += 1
    return ok, err


def push_tracks_to_phone(
    base_url: str,
    tracks: List[LocalTrack],
    progress_cb: Optional[Callable[[int, int, str], None]] = None,
) -> Tuple[int, int]:
    """Envia faixas novas do PC diretamente para o BeatSync Android via POST /api/upload."""
    base = base_url.strip().rstrip("/")
    ok = 0
    err = 0
    total = len(tracks)
    sess = requests.Session()
    for i, tr in enumerate(tracks, 1):
        if progress_cb:
            progress_cb(i, total, f"PC -> Celular: {tr.filename}")
        try:
            url = f"{base}/api/upload?folder={quote(tr.folder)}&filename={quote(tr.filename)}"
            size = tr.path.stat().st_size
            with open(tr.path, "rb") as f:
                resp = sess.post(
                    url,
                    data=f,
                    headers={"Content-Length": str(size), "Content-Type": "application/octet-stream"},
                    timeout=90,
                )
            if resp.ok:
                ok += 1
            else:
                err += 1
        except Exception:
            err += 1
    return ok, err


def sync_config_and_playlists_with_phone(
    base_url: str,
    pc_saved_playlists: List[dict],
    spotify_enabled: bool,
    spotify_client_id: str,
    spotify_client_secret: str,
) -> Tuple[List[dict], Optional[Tuple[bool, str, str]], str]:
    """Sincroniza bidirecionalmente Playlists Salvas (Sync) e credenciais da API Spotify via Wi-Fi."""
    base = base_url.strip().rstrip("/")
    if not base.startswith("http"):
        base = "http://" + base

    # 1. Lê estado atual do celular
    r = requests.get(f"{base}/api/sync_state", timeout=8)
    r.raise_for_status()
    phone_data = r.json() if r.content else {}

    phone_pls = phone_data.get("saved_playlists") or []
    merged_by_url: Dict[str, dict] = {}
    for p in pc_saved_playlists:
        u = str(p.get("url") or "").strip()
        if u:
            merged_by_url[u] = {
                "url": u,
                "title": str(p.get("title") or u),
                "last_count": int(p.get("last_count") or 0),
            }
    added_to_pc = 0
    for p in phone_pls:
        u = str(p.get("url") or "").strip()
        if u and u not in merged_by_url:
            merged_by_url[u] = {
                "url": u,
                "title": str(p.get("title") or u),
                "last_count": int(p.get("last_count") or 0),
            }
            added_to_pc += 1

    # Credenciais Spotify: se o PC tem, envia pro celular; se só o celular tem, puxa pro PC
    p_cid = str(phone_data.get("spotify_client_id") or "").strip()
    p_sec = str(phone_data.get("spotify_client_secret") or "").strip()
    p_en = bool(phone_data.get("spotify_api_enabled", False))

    final_cid = spotify_client_id.strip() or p_cid
    final_sec = spotify_client_secret.strip() or p_sec
    final_en = spotify_enabled or p_en

    payload = {
        "spotify_api_enabled": final_en,
        "spotify_client_id": final_cid,
        "spotify_client_secret": final_sec,
        "saved_playlists": list(merged_by_url.values()),
    }
    resp = requests.post(
        f"{base}/api/sync_state",
        data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
        headers={"Content-Type": "application/json; charset=utf-8"},
        timeout=8,
    )
    resp.raise_for_status()

    creds_for_pc = (final_en, final_cid, final_sec) if (final_cid and final_sec) else None
    msg = f"Config & Playlists sincronizadas! ({len(merged_by_url)} playlist(s) no total, +{added_to_pc} trazida(s) do celular)"
    return list(merged_by_url.values()), creds_for_pc, msg
