"""BeatSyncYtdl — Biblioteca nativa ultra-rápida para YouTube Music / YouTube / Spotify.

Port oficial da biblioteca BeatSyncYtdl criada para o BeatSync Android, agora no Desktop:
- Busca Art Tracks oficiais (WEB_REMIX) com ranking por título + duração + failover anti-+18
- Extração nativa de playlists do YouTube Music (com paginação) em < 1s
- Extração direta de áudio via IOS_PRODUCER + VISIONOS (com cache de visitorData) — sem Deno/JS
- Download paralelo em 4 chunks (&range=start-end) + capa em paralelo
- Proteção anti-bloqueio integrada: jitter aleatório suave + backoff adaptativo em HTTP 429/bot
- SponsorBlock nativo (pulado automaticamente em Art Tracks oficiais)
- FFmpeg direto (VBR-Fast para MP3, -c:a copy instantâneo para M4A/OPUS, dynaudnorm 44.1 kHz)
- Letras sincronizadas (.lrc) opcionais via LRCLIB
- Telemetria completa cronometrada em milissegundos (ms)
"""

from __future__ import annotations

import concurrent.futures
import json
import os
import platform
import random
import re
import shutil
import subprocess
import tempfile
import threading
import time
import unicodedata
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional, Tuple
from urllib.parse import quote, urlencode

import requests
from requests.adapters import HTTPAdapter

from core.utils import resolve_ffmpeg_executable

WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
IOS_PRODUCER_VER = "0.147.945"
IOS_PRODUCER_UA = "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
VISIONOS_VER = "1.02"
VISIONOS_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"

_VIDEO_ID_RE = re.compile(r"(?:[?&]v=|youtu\.be/|shorts/)([A-Za-z0-9_-]{11})")
_LIST_ID_RE = re.compile(r"[?&]list=([A-Za-z0-9_-]+)")
_STOP_TOKENS = {"ao", "vivo", "oficial", "audio", "dvd", "de", "da", "do", "em", "na", "no", "feat", "part"}


@dataclass
class LogRecord:
    time_str: str
    tag: str
    message: str

    def formatted(self) -> str:
        return f"[{self.time_str}] [{self.tag}] {self.message}"


class BeatSyncDesktopLogger:
    """Logger central thread-safe com precisão em milissegundos (HH:mm:ss.SSS)."""

    MAX_ENTRIES = 2000

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._entries: List[LogRecord] = []

    def log(self, tag: str, message: str) -> None:
        ts = datetime.now().strftime("%H:%M:%S.%f")[:-3]
        rec = LogRecord(ts, tag, message)
        with self._lock:
            self._entries.append(rec)
            if len(self._entries) > self.MAX_ENTRIES:
                self._entries = self._entries[-self.MAX_ENTRIES :]

    def entries(self) -> List[LogRecord]:
        with self._lock:
            return list(self._entries)

    def clear(self) -> None:
        with self._lock:
            self._entries.clear()

    def build_env_report(self, extra_cfg: Optional[Dict[str, Any]] = None) -> str:
        ffmpeg_exe = resolve_ffmpeg_executable() or "NÃO ENCONTRADO"
        try:
            import yt_dlp
            ytdlp_ver = getattr(yt_dlp.version, "__version__", "desconhecida")
        except Exception:
            ytdlp_ver = "n/d"

        lines = [
            "=== BEATSYNC DESKTOP — DIAGNÓSTICO DO SISTEMA ===",
            f"Data/Hora     : {datetime.now().strftime('%d/%m/%Y %H:%M:%S')}",
            f"Sistema       : {platform.system()} {platform.release()} ({platform.machine()})",
            f"CPU           : {os.cpu_count() or 1} threads lógicas",
            f"Python        : {platform.python_version()}",
            f"Motor Nativo  : BeatSyncYtdl Turbo (IOS_PRODUCER + VISIONOS + 4x Range + Anti-Bloqueio)",
            f"FFmpeg        : {ffmpeg_exe}",
            f"Fallback      : yt-dlp {ytdlp_ver}",
        ]
        if extra_cfg:
            lines.append(
                f"Config Atual  : fmt={extra_cfg.get('format')} | br={extra_cfg.get('bitrate')} | "
                f"threads={extra_cfg.get('threads')} | norm={extra_cfg.get('normalize')} | "
                f"sb={extra_cfg.get('sponsor_block')} | capa={extra_cfg.get('embed_cover')} | "
                f"letras={extra_cfg.get('lyrics')}"
            )
        lines.append("=================================================")
        return "\n".join(lines)

    def export_full_text(self, extra_cfg: Optional[Dict[str, Any]] = None) -> str:
        recs = self.entries()
        body = "\n".join(r.formatted() for r in recs)
        return f"{self.build_env_report(extra_cfg)}\n\n=== LOGS CRONOMETRADOS ({len(recs)} entradas) ===\n{body}\n"


LOGGER = BeatSyncDesktopLogger()


@dataclass
class DirectAudioStream:
    url: str
    mime_type: str
    bitrate: int
    content_length: int
    user_agent: str
    is_m4a: bool
    is_opus: bool


@dataclass
class ResolvedCandidate:
    video_id: str
    is_art_track: bool


@dataclass
class ParsedYtmItem:
    video_id: str
    title: str
    artist: str
    duration_sec: int
    cover_url: str


@dataclass
class CatalogItem:
    kind: str  # "song", "playlist", "album"
    title: str
    subtitle: str
    cover_url: Optional[str]
    url: str
    browse_id: Optional[str] = None
    video_id: Optional[str] = None
    duration_sec: int = 0


@dataclass
class CatalogSearchResult:
    query: str
    songs: List[CatalogItem]
    playlists: List[CatalogItem]
    albums: List[CatalogItem]


def _normalize_tokens(text: str) -> set[str]:
    no_acc = unicodedata.normalize("NFKD", text or "").encode("ascii", "ignore").decode("ascii").lower()
    return {t for t in re.findall(r"[a-z0-9]{2,}", no_acc) if t not in _STOP_TOKENS}


def _parse_duration_text(raw: str) -> int:
    parts = (raw or "").strip().split(":")
    try:
        if len(parts) == 2:
            return int(parts[0]) * 60 + int(parts[1])
        if len(parts) == 3:
            return int(parts[0]) * 3600 + int(parts[1]) * 60 + int(parts[2])
    except ValueError:
        pass
    return 0


def _collect_objects_by_key(node: Any, target_key: str, out: List[Dict[str, Any]]) -> None:
    if isinstance(node, dict):
        for k, v in node.items():
            if k == target_key and isinstance(v, dict):
                out.append(v)
            else:
                _collect_objects_by_key(v, target_key, out)
    elif isinstance(node, list):
        for item in node:
            _collect_objects_by_key(item, target_key, out)


def _find_first_str(node: Any, target_key: str) -> Optional[str]:
    if isinstance(node, dict):
        val = node.get(target_key)
        if isinstance(val, str) and val:
            return val
        for v in node.values():
            found = _find_first_str(v, target_key)
            if found:
                return found
    elif isinstance(node, list):
        for item in node:
            found = _find_first_str(item, target_key)
            if found:
                return found
    return None


def _join_runs(runs: Any) -> str:
    if not isinstance(runs, list):
        return ""
    return "".join(str(r.get("text", "")) for r in runs if isinstance(r, dict))


class BeatSyncYtdl:
    """Motor nativo HTTP/2 + InnerTube + FFmpeg direto com proteção anti-bloqueio."""

    def __init__(self) -> None:
        self._session = requests.Session()
        adapter = HTTPAdapter(pool_connections=16, pool_maxsize=24, max_retries=2)
        self._session.mount("https://", adapter)
        self._session.mount("http://", adapter)

        self._lock = threading.Lock()
        self._visitor_data: str = ""
        self._visitor_fetched_at: float = 0.0
        self._consecutive_rate_limits: int = 0
        self._last_api_call: float = 0.0

    def _pace_api_request(self) -> None:
        """Proteção anti-bloqueio: aplica jitter suave (120-260ms) e backoff em caso de rate-limit."""
        with self._lock:
            now = time.monotonic()
            # Jitter suave para evitar rajadas robóticas idênticas
            min_gap = random.uniform(0.12, 0.26)
            if self._consecutive_rate_limits >= 2:
                backoff = min(6.0, 2.0 * self._consecutive_rate_limits)
                min_gap = max(min_gap, backoff)
            wait = (self._last_api_call + min_gap) - now
            if wait > 0:
                time.sleep(wait)
            self._last_api_call = time.monotonic()

    def _mark_rate_limit(self, reason: str) -> None:
        with self._lock:
            self._consecutive_rate_limits += 1
            if self._consecutive_rate_limits >= 2:
                self._visitor_data = ""
                self._visitor_fetched_at = 0.0
                LOGGER.log("YTDL-NATIVO", f"Freio anti-bloqueio ativado ({reason}) — renovando visitorData e desacelerando...")

    def _mark_api_success(self) -> None:
        with self._lock:
            if self._consecutive_rate_limits > 0:
                self._consecutive_rate_limits = 0

    def _web_remix_ctx(self) -> Dict[str, Any]:
        client: Dict[str, Any] = {
            "clientName": "WEB_REMIX",
            "clientVersion": "1.20241201.01.00",
            "hl": "pt",
            "gl": "BR",
        }
        if self._visitor_data:
            client["visitorData"] = self._visitor_data
        return {"client": client}

    def _update_visitor_from_resp(self, data: Dict[str, Any]) -> None:
        vd = (data.get("responseContext") or {}).get("visitorData") or ""
        if vd:
            with self._lock:
                self._visitor_data = vd
                self._visitor_fetched_at = time.monotonic()

    def get_or_fetch_visitor_data(self) -> str:
        now = time.monotonic()
        if self._visitor_data and (now - self._visitor_fetched_at) < 1500:
            return self._visitor_data
        t0 = time.monotonic()
        try:
            resp = self._session.post(
                "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                json={"browseId": "FEmusic_home", "context": self._web_remix_ctx()},
                headers={"User-Agent": WEB_UA, "Origin": "https://music.youtube.com"},
                timeout=10,
            )
            if resp.ok:
                data = resp.json()
                self._update_visitor_from_resp(data)
                if self._visitor_data:
                    LOGGER.log("YTDL-NATIVO", f"visitorData obtido em {int((time.monotonic() - t0) * 1000)}ms")
        except Exception as exc:
            LOGGER.log("ERRO", f"Falha ao obter visitorData: {exc}")
        return self._visitor_data

    def _parse_music_item(self, r: Dict[str, Any]) -> Optional[ParsedYtmItem]:
        vid = (r.get("playlistItemData") or {}).get("videoId") or _find_first_str(r, "videoId")
        if not vid or len(vid) != 11:
            return None
        flex_cols = r.get("flexColumns") or []
        if not flex_cols:
            return None
        col0_runs = (
            (flex_cols[0].get("musicResponsiveListItemFlexColumnRenderer") or {})
            .get("text", {})
            .get("runs")
        )
        title = _join_runs(col0_runs).replace("\u00a0", " ").strip()
        if not title:
            return None

        artist = ""
        dur_col1 = 0
        if len(flex_cols) > 1:
            col1_runs = (
                (flex_cols[1].get("musicResponsiveListItemFlexColumnRenderer") or {})
                .get("text", {})
                .get("runs")
            )
            parts: List[str] = []
            for run in col1_runs or []:
                t = str(run.get("text", "")).replace("\u00a0", " ").strip()
                if not t or t in ("•", "·", "&", ","):
                    continue
                if re.match(r"^\d{1,2}:\d{2}(?::\d{2})?$", t):
                    dur_col1 = _parse_duration_text(t)
                elif t.lower() not in ("música", "musica", "vídeo", "video", "song", "episódio"):
                    parts.append(t)
            if parts:
                artist = parts[0].replace(" - Topic", "").strip()

        dur_fixed = 0
        fixed_cols = r.get("fixedColumns") or []
        if fixed_cols:
            f_runs = (
                (fixed_cols[0].get("musicResponsiveListItemFixedColumnRenderer") or {})
                .get("text", {})
                .get("runs")
            )
            dur_fixed = _parse_duration_text(_join_runs(f_runs))

        thumbs = (
            (r.get("thumbnail") or {})
            .get("musicThumbnailRenderer", {})
            .get("thumbnail", {})
            .get("thumbnails")
            or []
        )
        cover = thumbs[-1].get("url", "") if thumbs else ""
        if cover:
            cover = re.sub(r"=w\d+-h\d+", "=w544-h544", cover)
        else:
            cover = f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg"

        return ParsedYtmItem(
            video_id=vid,
            title=title,
            artist=artist or "Desconhecido",
            duration_sec=dur_fixed or dur_col1,
            cover_url=cover,
        )

    def _execute_ytm_search(self, query: str, songs_only: bool = True, limit: int = 20) -> List[ParsedYtmItem]:
        payload: Dict[str, Any] = {"query": query, "context": self._web_remix_ctx()}
        if songs_only:
            payload["params"] = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
        try:
            resp = self._session.post(
                "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
                json=payload,
                headers={"User-Agent": WEB_UA, "Origin": "https://music.youtube.com"},
                timeout=12,
            )
            if not resp.ok:
                return []
            data = resp.json()
            self._update_visitor_from_resp(data)
            renderers: List[Dict[str, Any]] = []
            _collect_objects_by_key(data, "musicResponsiveListItemRenderer", renderers)
            out: List[ParsedYtmItem] = []
            seen: set[str] = set()
            for r in renderers:
                item = self._parse_music_item(r)
                if item and item.video_id not in seen:
                    seen.add(item.video_id)
                    out.append(item)
                    if len(out) >= limit:
                        break
            return out
        except Exception:
            return []

    def search_songs_native(self, query: str, limit: int = 15) -> List[ParsedYtmItem]:
        t0 = time.monotonic()
        items = self._execute_ytm_search(query, songs_only=True, limit=limit)
        if not items:
            items = self._execute_ytm_search(query, songs_only=False, limit=limit)
        LOGGER.log("BUSCA", f"Busca nativa YTM '{query}' -> {len(items)} faixas em {int((time.monotonic() - t0) * 1000)}ms")
        return items

    def extract_playlist_native(self, url: str) -> Optional[Tuple[str, List[ParsedYtmItem]]]:
        m_list = _LIST_ID_RE.search(url)
        if not m_list:
            return None
        list_id = m_list.group(1)
        browse_id = list_id if list_id.startswith("VL") else f"VL{list_id}"
        t0 = time.monotonic()
        try:
            resp = self._session.post(
                "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                json={"browseId": browse_id, "context": self._web_remix_ctx()},
                headers={"User-Agent": WEB_UA, "Origin": "https://music.youtube.com"},
                timeout=15,
            )
            if not resp.ok:
                return None
            first_json = resp.json()
            self._update_visitor_from_resp(first_json)

            pl_title = "YouTube Playlist"
            for hk in ("musicResponsiveHeaderRenderer", "musicDetailHeaderRenderer", "musicEditablePlaylistDetailHeaderRenderer"):
                hdrs: List[Dict[str, Any]] = []
                _collect_objects_by_key(first_json, hk, hdrs)
                if hdrs:
                    t_str = _join_runs((hdrs[0].get("title") or {}).get("runs")).strip()
                    if t_str:
                        pl_title = t_str
                        break

            collected: List[ParsedYtmItem] = []
            seen: set[str] = set()

            def _collect(root: Dict[str, Any]) -> None:
                rends: List[Dict[str, Any]] = []
                _collect_objects_by_key(root, "musicResponsiveListItemRenderer", rends)
                for r in rends:
                    item = self._parse_music_item(r)
                    if item and item.video_id not in seen:
                        seen.add(item.video_id)
                        collected.append(item)

            _collect(first_json)

            def _find_cont(root: Dict[str, Any]) -> Optional[str]:
                cmds: List[Dict[str, Any]] = []
                _collect_objects_by_key(root, "continuationCommand", cmds)
                for c in cmds:
                    if c.get("token"):
                        return str(c["token"])
                nxts: List[Dict[str, Any]] = []
                _collect_objects_by_key(root, "nextContinuationData", nxts)
                for n in nxts:
                    if n.get("continuation"):
                        return str(n["continuation"])
                return None

            token = _find_cont(first_json)
            pages = 0
            while token and pages < 8:
                pages += 1
                qs = urlencode({"ctoken": token, "continuation": token, "type": "next", "prettyPrint": "false"})
                c_resp = self._session.post(
                    f"https://music.youtube.com/youtubei/v1/browse?{qs}",
                    json={"context": self._web_remix_ctx()},
                    headers={"User-Agent": WEB_UA, "Origin": "https://music.youtube.com"},
                    timeout=15,
                )
                if not c_resp.ok:
                    break
                c_json = c_resp.json()
                before = len(collected)
                _collect(c_json)
                if len(collected) == before:
                    break
                token = _find_cont(c_json)

            if not collected:
                return None
            LOGGER.log(
                "RESUMO ★",
                f"Playlist YTM '{pl_title}' ({len(collected)} faixas, {pages + 1} pág.) extraída nativamente em {int((time.monotonic() - t0) * 1000)}ms",
            )
            return pl_title, collected
        except Exception as exc:
            LOGGER.log("ERRO", f"Erro no browse nativo de playlist: {exc}")
            return None

    def resolve_candidate_tracks(self, title: str, artist: str, target_duration_sec: int = 0) -> List[ResolvedCandidate]:
        t0 = time.monotonic()
        clean_t = (title or "").replace("\u00a0", " ").strip()
        clean_a = (artist or "").replace("\u00a0", " ").strip()
        query = f"{clean_t} {clean_a}".strip()
        if not query:
            return []

        title_tokens = _normalize_tokens(clean_t)
        out: List[ResolvedCandidate] = []
        seen: set[str] = set()

        def _score(cand: ParsedYtmItem, idx: int) -> int:
            score = 100 - (idx * 6)
            if title_tokens:
                cand_tokens = _normalize_tokens(cand.title)
                matched = sum(1 for tk in title_tokens if tk in cand_tokens)
                score += (matched * 60) if matched > 0 else -120
            if target_duration_sec > 15 and cand.duration_sec > 0:
                diff = abs(cand.duration_sec - target_duration_sec)
                if diff <= 4:
                    score += 50
                elif diff <= 15:
                    score += 30
                elif diff <= 45:
                    score += 10
                else:
                    score -= 60
            return score

        songs = self._execute_ytm_search(query, songs_only=True, limit=10)
        if songs:
            ranked = sorted(enumerate(songs[:8]), key=lambda x: _score(x[1], x[0]), reverse=True)
            for _, cand in ranked:
                if cand.video_id not in seen:
                    seen.add(cand.video_id)
                    out.append(ResolvedCandidate(cand.video_id, is_art_track=True))
                    if len(out) >= 3:
                        break

        if not out:
            general = self._execute_ytm_search(f"{query} audio", songs_only=False, limit=8)
            ranked = sorted(enumerate(general[:6]), key=lambda x: _score(x[1], x[0]), reverse=True)
            for _, cand in ranked:
                if cand.video_id not in seen:
                    seen.add(cand.video_id)
                    out.append(ResolvedCandidate(cand.video_id, is_art_track=False))
                    if len(out) >= 3:
                        break

        if out:
            LOGGER.log(
                "YTDL-NATIVO",
                f"Busca '{clean_t}' -> top={out[0].video_id} (artTrack={out[0].is_art_track}, +{len(out) - 1} reservas) em {int((time.monotonic() - t0) * 1000)}ms",
            )
        return out

    def _pick_best_audio(self, player_json: Dict[str, Any], ua: str, prefer_opus: bool) -> Optional[DirectAudioStream]:
        st = (player_json.get("playabilityStatus") or {}).get("status")
        if st != "OK":
            return None
        adaptive = (player_json.get("streamingData") or {}).get("adaptiveFormats") or []
        cands: List[DirectAudioStream] = []
        for f in adaptive:
            mime = str(f.get("mimeType") or "").lower()
            if not mime.startswith("audio/"):
                continue
            u = str(f.get("url") or "")
            if not u.startswith("http"):
                continue
            br = int(f.get("bitrate") or 0)
            clen = int(f.get("contentLength") or 0)
            cands.append(
                DirectAudioStream(
                    url=u,
                    mime_type=mime,
                    bitrate=br,
                    content_length=clen,
                    user_agent=ua,
                    is_m4a=("audio/mp4" in mime),
                    is_opus=("opus" in mime),
                )
            )
        if not cands:
            return None
        if prefer_opus:
            opus_list = [c for c in cands if c.is_opus]
            return max(opus_list or cands, key=lambda c: c.bitrate)
        m4a_list = [c for c in cands if c.is_m4a]
        return max(m4a_list or cands, key=lambda c: c.bitrate)

    def _query_ios_producer(self, video_id: str) -> Optional[DirectAudioStream]:
        self._pace_api_request()
        t0 = time.monotonic()
        payload = {
            "videoId": video_id,
            "context": {
                "client": {
                    "clientName": "IOS_PRODUCER",
                    "clientVersion": IOS_PRODUCER_VER,
                    "deviceMake": "Apple",
                    "deviceModel": "iPhone16,2",
                    "hl": "pt",
                    "gl": "BR",
                    "osName": "iPhone",
                    "osVersion": "18.3.2.22D82",
                    "userAgent": IOS_PRODUCER_UA,
                }
            },
            "contentCheckOk": True,
            "racyCheckOk": True,
        }
        try:
            resp = self._session.post(
                "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                json=payload,
                headers={
                    "User-Agent": IOS_PRODUCER_UA,
                    "X-YouTube-Client-Name": "92",
                    "X-YouTube-Client-Version": IOS_PRODUCER_VER,
                },
                timeout=12,
            )
            dt = int((time.monotonic() - t0) * 1000)
            if resp.status_code == 429:
                self._mark_rate_limit("HTTP 429")
                return None
            if not resp.ok:
                LOGGER.log("YTDL-NATIVO", f"IOS_PRODUCER [{video_id}] HTTP {resp.status_code} ({dt}ms)")
                return None
            data = resp.json()
            self._update_visitor_from_resp(data)
            picked = self._pick_best_audio(data, IOS_PRODUCER_UA, prefer_opus=False)
            if picked:
                self._mark_api_success()
                LOGGER.log("YTDL-NATIVO", f"IOS_PRODUCER [{video_id}] OK ({dt}ms) -> {picked.mime_type.split(';')[0]} {picked.bitrate // 1000}kbps ({picked.content_length // 1024}KB)")
            else:
                st_obj = data.get("playabilityStatus") or {}
                reason = str(st_obj.get("reason") or "")
                LOGGER.log("YTDL-NATIVO", f"IOS_PRODUCER [{video_id}] status={st_obj.get('status')} reason={reason} ({dt}ms)")
                if "bot" in reason.lower():
                    self._mark_rate_limit("anti-bot")
            return picked
        except Exception as exc:
            LOGGER.log("ERRO", f"IOS_PRODUCER [{video_id}] exceção: {exc}")
            return None

    def _query_visionos(self, video_id: str, prefer_opus: bool = False) -> Optional[DirectAudioStream]:
        self._pace_api_request()
        t0 = time.monotonic()
        vd = self.get_or_fetch_visitor_data()
        client: Dict[str, Any] = {
            "clientName": "VISIONOS",
            "clientVersion": VISIONOS_VER,
            "deviceMake": "Apple",
            "deviceModel": "RealityDevice17,1",
            "hl": "pt",
            "gl": "BR",
            "osName": "visionOS",
            "osVersion": "26.5.23O471",
            "userAgent": VISIONOS_UA,
        }
        if vd:
            client["visitorData"] = vd
        payload = {
            "videoId": video_id,
            "context": {"client": client},
            "contentCheckOk": True,
            "racyCheckOk": True,
        }
        try:
            resp = self._session.post(
                "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                json=payload,
                headers={
                    "User-Agent": VISIONOS_UA,
                    "X-YouTube-Client-Name": "101",
                    "X-YouTube-Client-Version": VISIONOS_VER,
                },
                timeout=12,
            )
            dt = int((time.monotonic() - t0) * 1000)
            if resp.status_code == 429:
                self._mark_rate_limit("HTTP 429")
                return None
            if not resp.ok:
                return None
            data = resp.json()
            self._update_visitor_from_resp(data)
            picked = self._pick_best_audio(data, VISIONOS_UA, prefer_opus=prefer_opus)
            if picked:
                self._mark_api_success()
                LOGGER.log("YTDL-NATIVO", f"VISIONOS [{video_id}] OK ({dt}ms) -> {picked.mime_type.split(';')[0]} {picked.bitrate // 1000}kbps ({picked.content_length // 1024}KB)")
            return picked
        except Exception as exc:
            LOGGER.log("ERRO", f"VISIONOS [{video_id}] exceção: {exc}")
            return None

    def resolve_direct_audio_stream(self, video_id: str, prefer_opus: bool = False) -> Optional[DirectAudioStream]:
        if prefer_opus:
            return self._query_visionos(video_id, prefer_opus=True) or self._query_ios_producer(video_id)
        return self._query_ios_producer(video_id) or self._query_visionos(video_id, prefer_opus=False)

    def fetch_sponsorblock_segments(self, video_id: str) -> List[Tuple[float, float]]:
        t0 = time.monotonic()
        try:
            cats = quote('["music_offtopic","intro","outro","sponsor"]')
            resp = self._session.get(
                f"https://sponsor.ajay.app/api/skipSegments?videoID={video_id}&categories={cats}",
                headers={"User-Agent": "BeatSync-Desktop/2.0"},
                timeout=3,
            )
            dt = int((time.monotonic() - t0) * 1000)
            if resp.status_code == 404 or not resp.ok:
                return []
            segs: List[Tuple[float, float]] = []
            for item in resp.json():
                seg = item.get("segment") or []
                if len(seg) >= 2 and float(seg[1]) > float(seg[0]) + 0.5:
                    segs.append((float(seg[0]), float(seg[1])))
            if segs:
                LOGGER.log("YTDL-NATIVO", f"SponsorBlock [{video_id}]: {len(segs)} corte(s) ({dt}ms)")
            return segs
        except Exception:
            return []

    def fetch_and_save_lrc(self, title: str, artist: str, audio_path: Path) -> bool:
        try:
            q_t = quote((title or "").strip())
            q_a = quote((artist or "").strip())
            if not q_t:
                return False
            resp = self._session.get(
                f"https://lrclib.net/api/get?track_name={q_t}&artist_name={q_a}",
                headers={"User-Agent": "BeatSync-Desktop/2.0"},
                timeout=5,
            )
            if not resp.ok:
                return False
            data = resp.json()
            lrc = data.get("syncedLyrics") or data.get("plainLyrics")
            if not lrc or str(lrc).strip().lower() == "null":
                return False
            lrc_path = audio_path.with_suffix(".lrc")
            lrc_path.write_text(str(lrc), encoding="utf-8")
            return True
        except Exception:
            return False

    def download_stream_parallel(
        self,
        stream: DirectAudioStream,
        dest_file: Path,
        progress_cb: Optional[Callable[[int], None]] = None,
    ) -> bool:
        total = stream.content_length
        if total <= 0:
            try:
                with self._session.get(stream.url, headers={"User-Agent": stream.user_agent}, stream=True, timeout=20) as r:
                    if not r.ok:
                        return False
                    with open(dest_file, "wb") as f:
                        for chunk in r.iter_content(chunk_size=32768):
                            if chunk:
                                f.write(chunk)
                return dest_file.is_file() and dest_file.stat().st_size > 10_000
            except Exception:
                return False

        num_parts = 1 if total < 900_000 else (3 if total < 2_200_000 else 4)
        part_size = (total + num_parts - 1) // num_parts
        ranges: List[Tuple[int, int]] = []
        for idx in range(num_parts):
            start = idx * part_size
            if start < total:
                ranges.append((start, min(start + part_size - 1, total - 1)))

        with open(dest_file, "wb") as f:
            f.truncate(total)

        bytes_done = 0
        last_pct = -1
        prog_lock = threading.Lock()
        sep = "&" if "?" in stream.url else "?"

        def _fetch_part(rng: Tuple[int, int]) -> bool:
            nonlocal bytes_done, last_pct
            start, end = rng
            ranged_url = f"{stream.url}{sep}range={start}-{end}"
            with self._session.get(ranged_url, headers={"User-Agent": stream.user_agent}, stream=True, timeout=20) as r:
                if not r.ok:
                    return False
                with open(dest_file, "r+b") as f:
                    f.seek(start)
                    for chunk in r.iter_content(chunk_size=32768):
                        if not chunk:
                            continue
                        f.write(chunk)
                        with prog_lock:
                            bytes_done += len(chunk)
                            pct = min(100, int((bytes_done * 100) / total))
                            if progress_cb and (pct >= last_pct + 6 or pct == 100):
                                last_pct = pct
                                progress_cb(pct)
            return True

        try:
            with concurrent.futures.ThreadPoolExecutor(max_workers=len(ranges)) as ex:
                results = list(ex.map(_fetch_part, ranges))
            return all(results) and dest_file.is_file() and dest_file.stat().st_size >= int(total * 0.98)
        except Exception as exc:
            LOGGER.log("ERRO", f"Falha no download paralelo CDN: {exc}")
            return False

    def download_song_turbo(
        self,
        title: str,
        artist: str,
        album: str,
        target_path: Path,
        file_format: str = "mp3",
        bitrate: str = "192k",
        duration_sec: int = 0,
        video_id: Optional[str] = None,
        cover_url: Optional[str] = None,
        normalize_volume: bool = False,
        sponsor_block: bool = False,
        embed_cover: bool = True,
        download_lyrics: bool = False,
        progress_cb: Optional[Callable[[int, str], None]] = None,
    ) -> Optional[Path]:
        """Executa o pipeline completo 100% nativo (sem yt-dlp/Deno). Retorna Path ou None para fallback."""
        fmt = (file_format or "mp3").lower().strip(".")
        if fmt not in ("mp3", "m4a", "opus"):
            return None

        t_total = time.monotonic()
        t_resolve = time.monotonic()
        if video_id:
            candidates = [ResolvedCandidate(video_id, is_art_track=False)]
        else:
            if progress_cb:
                progress_cb(6, "Localizando áudio oficial...")
            candidates = self.resolve_candidate_tracks(title, artist, duration_sec)
        dt_resolve = int((time.monotonic() - t_resolve) * 1000)

        if not candidates:
            return None

        prefer_opus = (fmt == "opus")
        t_stream = time.monotonic()
        chosen_cand: Optional[ResolvedCandidate] = None
        stream: Optional[DirectAudioStream] = None
        for idx, cand in enumerate(candidates):
            s = self.resolve_direct_audio_stream(cand.video_id, prefer_opus=prefer_opus)
            if s is not None:
                chosen_cand = cand
                stream = s
                if idx > 0:
                    LOGGER.log("YTDL-NATIVO", f"✓ Failover automático para candidato #{idx + 1} ({cand.video_id})")
                break
        dt_stream = int((time.monotonic() - t_stream) * 1000)
        if not stream or not chosen_cand:
            return None

        vid = chosen_cand.video_id
        target_path.parent.mkdir(parents=True, exist_ok=True)
        ffmpeg_exe = resolve_ffmpeg_executable()
        want_cover = embed_cover and fmt in ("mp3", "m4a")
        thumb_url = cover_url or f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg"

        with tempfile.TemporaryDirectory(prefix="beatsync_") as tmp_str:
            tmp_dir = Path(tmp_str)
            raw_ext = "m4a" if stream.is_m4a else "webm"
            raw_file = tmp_dir / f"raw.{raw_ext}"
            cover_file = tmp_dir / "cover.jpg"

            t_cdn = time.monotonic()

            def _dl_cover() -> Optional[Path]:
                if not want_cover:
                    return None
                try:
                    r = self._session.get(thumb_url, timeout=8)
                    if r.ok and len(r.content) > 800:
                        cover_file.write_bytes(r.content)
                        return cover_file
                except Exception:
                    pass
                return None

            def _dl_sb() -> List[Tuple[float, float]]:
                if sponsor_block and not chosen_cand.is_art_track:
                    return self.fetch_sponsorblock_segments(vid)
                return []

            with concurrent.futures.ThreadPoolExecutor(max_workers=3) as ex:
                f_audio = ex.submit(
                    self.download_stream_parallel,
                    stream,
                    raw_file,
                    (lambda p: progress_cb(10 + int(p * 0.72), f"Turbo {p}%")) if progress_cb else None,
                )
                f_cov = ex.submit(_dl_cover)
                f_sb = ex.submit(_dl_sb)
                audio_ok = f_audio.result()
                got_cover = f_cov.result()
                sb_segs = f_sb.result()

            dt_cdn = max(1, int((time.monotonic() - t_cdn) * 1000))
            if not audio_ok or not raw_file.is_file():
                return None
            kbps = int((raw_file.stat().st_size / 1024.0) / (dt_cdn / 1000.0))
            LOGGER.log("REDE/CDN", f"⚡ '{title}' CDN 4x Range: {raw_file.stat().st_size // 1024}KB em {dt_cdn}ms ({kbps} KB/s)")

            need_filter = normalize_volume or bool(sb_segs)
            is_fast_remux = (not need_filter) and ((fmt == "m4a" and stream.is_m4a) or (fmt == "opus" and stream.is_opus))

            if fmt == "m4a" and stream.is_m4a and not need_filter and (not got_cover or not ffmpeg_exe):
                shutil.move(str(raw_file), str(target_path))
                dt_ff = 0
            else:
                if not ffmpeg_exe:
                    return None
                if progress_cb:
                    progress_cb(88, f"Empacotando {fmt.upper()}..." if is_fast_remux else f"Convertendo {fmt.upper()}...")
                out_tmp = tmp_dir / f"out.{fmt}"
                cmd: List[str] = [ffmpeg_exe, "-nostdin", "-hide_banner", "-loglevel", "error", "-y", "-i", str(raw_file)]
                if got_cover and fmt in ("mp3", "m4a"):
                    cmd += ["-i", str(got_cover), "-map", "0:a:0", "-map", "1:v:0", "-c:v", "mjpeg", "-disposition:v:0", "attached_pic"]
                else:
                    cmd += ["-map", "0:a:0", "-vn"]

                af_parts: List[str] = []
                if sb_segs:
                    expr = "+".join(f"between(t,{s:.2f},{e:.2f})" for s, e in sb_segs)
                    af_parts.append(f"aselect='not({expr})',asetpts=N/SR/TB")
                if normalize_volume:
                    af_parts.append("dynaudnorm=f=200:g=15:p=0.92")
                if not is_fast_remux and af_parts:
                    cmd += ["-af", ",".join(af_parts)]

                if is_fast_remux:
                    cmd += ["-c:a", "copy"]
                elif fmt == "mp3":
                    q_map = {"320k": "1", "256k": "2", "192k": "4", "128k": "6"}
                    q_val = q_map.get((bitrate or "192k").lower(), "4")
                    cmd += ["-c:a", "libmp3lame", "-q:a", q_val, "-id3v2_version", "3"]
                elif fmt == "m4a":
                    br_val = bitrate if (bitrate and bitrate.lower().endswith("k")) else "192k"
                    cmd += ["-c:a", "aac", "-b:a", br_val]
                else:
                    br_val = bitrate if (bitrate and bitrate.lower().endswith("k")) else "192k"
                    cmd += ["-c:a", "libopus", "-b:a", br_val]

                cmd += ["-metadata", f"title={title}", "-metadata", f"artist={artist}"]
                if album:
                    cmd += ["-metadata", f"album={album}"]
                cmd.append(str(out_tmp))

                t_ff = time.monotonic()
                creationflags = subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0
                proc = subprocess.run(cmd, capture_output=True, text=True, creationflags=creationflags)
                dt_ff = int((time.monotonic() - t_ff) * 1000)
                if proc.returncode != 0 or not out_tmp.is_file() or out_tmp.stat().st_size < 10_000:
                    LOGGER.log("ERRO", f"FFmpeg falhou (code={proc.returncode}, {dt_ff}ms): {proc.stderr[:220]}")
                    return None
                shutil.move(str(out_tmp), str(target_path))

        if download_lyrics:
            if self.fetch_and_save_lrc(title, artist, target_path):
                LOGGER.log("STORAGE", f"♪ Letra sincronizada salva: {target_path.with_suffix('.lrc').name}")

        dt_total = int((time.monotonic() - t_total) * 1000)
        LOGGER.log(
            "RESUMO ★",
            f"'{title}' CONCLUÍDA (TURBO) em {dt_total}ms | BuscaID={dt_resolve}ms | Stream={dt_stream}ms | CDN={dt_cdn}ms ({kbps} KB/s) | FFmpeg={dt_ff}ms",
        )
        if progress_cb:
            progress_cb(100, "Salvo ✓")
        return target_path

    def search_catalog(self, query: str) -> CatalogSearchResult:
        """Busca estruturada estilo Spotify / YT Music (Músicas, Playlists Oficiais + Comunidade e Álbuns)."""
        t0 = time.monotonic()
        with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
            f_songs = pool.submit(self._search_catalog_section, query, "EgWKAQIIAWoKEAkQBRAKEAMQBA==", "song", 25)
            f_pl_off = pool.submit(self._search_catalog_section, query, "EgeKAQQoADgBagwQDhAKEAMQBRAJEAQ%3D", "playlist", 20)
            f_pl_com = pool.submit(self._search_catalog_section, query, "EgeKAQQoAEABagwQDhAKEAMQBRAJEAQ%3D", "playlist", 20)
            f_alb = pool.submit(self._search_catalog_section, query, "EgWKAQIYAWoKEAkQBRAKEAMQBA%3D%3D", "album", 20)
            merged_pl: Dict[str, CatalogItem] = {}
            for p in f_pl_off.result():
                merged_pl.setdefault(p.url, p)
            for p in f_pl_com.result():
                merged_pl.setdefault(p.url, p)
            res = CatalogSearchResult(
                query=query,
                songs=f_songs.result(),
                playlists=list(merged_pl.values()),
                albums=f_alb.result(),
            )
        LOGGER.log(
            "BUSCA",
            f"Catálogo '{query}': {len(res.songs)} música(s), {len(res.playlists)} playlist(s), {len(res.albums)} álbum(ns) em {int((time.monotonic() - t0) * 1000)}ms",
        )
        return res

    def _search_catalog_section(self, query: str, params: str, kind: str, limit: int) -> List[CatalogItem]:
        payload = {
            "query": query,
            "params": params,
            "context": {
                "client": {
                    "clientName": "WEB_REMIX",
                    "clientVersion": "1.20250219.01.00",
                    "hl": "pt",
                    "gl": "BR",
                }
            },
        }
        try:
            resp = self._session.post(
                "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
                json=payload,
                headers={
                    "User-Agent": WEB_UA,
                    "Origin": "https://music.youtube.com",
                    "X-YouTube-Client-Name": "67",
                    "X-YouTube-Client-Version": "1.20250219.01.00",
                },
                timeout=10,
            )
            if not resp.ok:
                return []
            data = resp.json()
        except Exception:
            return []

        renderers: List[Dict[str, Any]] = []
        _collect_objects_by_key(data, "musicResponsiveListItemRenderer", renderers)
        out: List[CatalogItem] = []
        seen: set[str] = set()
        for r in renderers:
            cols = r.get("flexColumns") or []
            title = _join_runs(
                ((cols[0].get("musicResponsiveListItemFlexColumnRenderer") or {}).get("text") or {}).get("runs")
                if cols
                else None
            ).strip()
            if not title:
                continue
            sub = _join_runs(
                ((cols[1].get("musicResponsiveListItemFlexColumnRenderer") or {}).get("text") or {}).get("runs")
                if len(cols) > 1
                else None
            ).strip()
            thumbs = (
                ((r.get("thumbnail") or {}).get("musicThumbnailRenderer") or {})
                .get("thumbnail", {})
                .get("thumbnails")
                or []
            )
            cover = thumbs[-1].get("url") if thumbs else None

            if kind == "song":
                vid = (r.get("playlistItemData") or {}).get("videoId") or _find_first_str(r.get("overlay"), "videoId")
                if not vid or len(vid) != 11 or vid in seen:
                    continue
                seen.add(vid)
                out.append(
                    CatalogItem(
                        kind="song",
                        title=title,
                        subtitle=sub,
                        cover_url=cover,
                        url=f"https://music.youtube.com/watch?v={vid}",
                        video_id=vid,
                        duration_sec=_parse_duration_text(sub),
                    )
                )
            elif kind == "playlist":
                browse_id = ((r.get("navigationEndpoint") or {}).get("browseEndpoint") or {}).get("browseId") or ""
                if not browse_id:
                    continue
                list_id = browse_id[2:] if browse_id.startswith("VL") else browse_id
                if list_id in seen:
                    continue
                seen.add(list_id)
                out.append(
                    CatalogItem(
                        kind="playlist",
                        title=title,
                        subtitle=sub,
                        cover_url=cover,
                        url=f"https://music.youtube.com/playlist?list={list_id}",
                        browse_id=browse_id,
                    )
                )
            else:
                browse_id = ((r.get("navigationEndpoint") or {}).get("browseEndpoint") or {}).get("browseId") or ""
                if not browse_id or browse_id in seen:
                    continue
                seen.add(browse_id)
                out.append(
                    CatalogItem(
                        kind="album",
                        title=title,
                        subtitle=sub,
                        cover_url=cover,
                        url=f"https://music.youtube.com/browse/{browse_id}",
                        browse_id=browse_id,
                    )
                )
            if len(out) >= limit:
                break
        return out

    def resolve_album_playlist_url(self, browse_id: str) -> Optional[str]:
        """Converte browseId de álbum (MPREb_...) para playlist oficial (OLAK5uy_...)."""
        try:
            resp = self._session.post(
                "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                json={
                    "browseId": browse_id,
                    "context": {
                        "client": {
                            "clientName": "WEB_REMIX",
                            "clientVersion": "1.20250219.01.00",
                            "hl": "pt",
                            "gl": "BR",
                        }
                    },
                },
                headers={
                    "User-Agent": WEB_UA,
                    "Origin": "https://music.youtube.com",
                    "X-YouTube-Client-Name": "67",
                    "X-YouTube-Client-Version": "1.20250219.01.00",
                },
                timeout=10,
            )
            if not resp.ok:
                return None
            m = re.search(r"OLAK5uy_[A-Za-z0-9_-]+", resp.text)
            return f"https://music.youtube.com/playlist?list={m.group(0)}" if m else None
        except Exception:
            return None

    def resolve_preview_url(self, title: str, artist: str, video_id: Optional[str] = None, duration_sec: int = 0) -> Optional[str]:
        cands = [ResolvedCandidate(video_id, False)] if video_id else self.resolve_candidate_tracks(title, artist, duration_sec)
        for c in cands:
            s = self.resolve_direct_audio_stream(c.video_id, prefer_opus=False)
            if s:
                return s.url
        return None

    def run_benchmark(self, file_format: str = "mp3", bitrate: str = "192k", normalize_volume: bool = False) -> str:
        LOGGER.log("RESUMO ★", "=== INICIANDO BENCHMARK DESKTOP (1 MÚSICA) ===")
        with tempfile.TemporaryDirectory(prefix="beatsync_bench_") as td:
            out_path = Path(td) / f"bench.{file_format}"
            res = self.download_song_turbo(
                title="Evidências",
                artist="Chitãozinho & Xororó",
                album="Benchmark",
                target_path=out_path,
                file_format=file_format,
                bitrate=bitrate,
                duration_sec=279,
                normalize_volume=normalize_volume,
                sponsor_block=False,
                embed_cover=True,
            )
            if res and res.is_file():
                msg = f"✓ Benchmark concluído com sucesso ({res.stat().st_size // 1024} KB gerados)!"
                LOGGER.log("RESUMO ★", msg)
                return msg
            msg = "✗ Benchmark falhou ao executar o motor nativo."
            LOGGER.log("ERRO", msg)
            return msg


NATIVE_YTDL = BeatSyncYtdl()


def extract_video_id_from_url(url: str) -> Optional[str]:
    m = _VIDEO_ID_RE.search(url or "")
    return m.group(1) if m else None
