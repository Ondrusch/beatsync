"""Suporte nativo a playlists, vídeos e busca múltipla do YouTube Music e YouTube via yt-dlp/ytmusicapi."""

from __future__ import annotations

import json
import re
import unicodedata
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional
from urllib.parse import urlparse

import yt_dlp
from spotdl.types.song import Song
from spotdl.utils.deno import get_local_deno_yt_dlp_options
from spotdl.utils.formatter import create_file_name

from core.beatsync_ytdl import LOGGER, NATIVE_YTDL, extract_video_id_from_url
from core.utils import resolve_ffmpeg_executable

_YT_HOSTS = {
    "youtube.com",
    "www.youtube.com",
    "m.youtube.com",
    "music.youtube.com",
    "youtu.be",
}


def is_youtube_url(text: str) -> bool:
    raw = text.strip()
    if not raw.startswith(("http://", "https://")):
        return False
    try:
        host = urlparse(raw).netloc.lower()
        return host in _YT_HOSTS or host.endswith(".youtube.com")
    except ValueError:
        return False


_NOISE_TAGS_RE = re.compile(
    r"\s*[\(\[](?:v[íi]deo\s*oficial|clipe\s*oficial|official\s*(?:music\s*)?video|"
    r"official\s*audio|lyric\s*video|[áa]udio\s*oficial|music\s*video|hd|4k)[\)\]]",
    re.IGNORECASE,
)
_HASHTAG_RE = re.compile(r"\s*#[\wÀ-ÿ]+", re.UNICODE)


def _norm_compare(text: str) -> str:
    s = unicodedata.normalize("NFKD", text).encode("ascii", "ignore").decode("ascii").lower()
    s = s.replace("&", " e ")
    s = re.sub(r"\b(oficial|official|cantor|canal|topic|vevo|lp)\b", " ", s)
    s = re.sub(r"[^a-z0-9]+", " ", s).strip()
    return s


def clean_youtube_title(title: str, artist: str) -> str:
    """Limpa títulos poluídos do YouTube (artista duplicado, tags de vídeo oficial, hashtags e emojis)."""
    cleaned = (title or "").strip()
    if not cleaned:
        return "Sem título"
    cleaned = "".join(
        ch for ch in cleaned
        if unicodedata.category(ch)[0] in ("L", "N", "P", "Z") or ch in "&+'"
    )
    cleaned = _NOISE_TAGS_RE.sub("", cleaned)
    cleaned = _HASHTAG_RE.sub("", cleaned)
    cleaned = re.sub(r"\s{2,}", " ", cleaned).strip(" -|–—")

    if artist:
        norm_artist = _norm_compare(artist)
        for sep in (" - ", " – ", " — ", " | "):
            if sep in cleaned:
                left, right = cleaned.split(sep, 1)
                norm_left = _norm_compare(left)
                if norm_artist and norm_left and (norm_left == norm_artist or norm_left in norm_artist or norm_artist in norm_left):
                    if right.strip():
                        cleaned = right.strip()
                        break

    cleaned = re.sub(r"\s{2,}", " ", cleaned).strip(" -|–—")
    return cleaned or title.strip()


def _make_song_from_yt(
    video_id: str,
    title: str,
    artist: str,
    album: str = "",
    duration: int = 0,
    cover_url: Optional[str] = None,
    list_name: Optional[str] = None,
    list_position: Optional[int] = None,
    list_length: Optional[int] = None,
    is_ytm: bool = True,
    clean_titles: bool = True,
) -> Song:
    base_url = f"https://music.youtube.com/watch?v={video_id}" if is_ytm else f"https://www.youtube.com/watch?v={video_id}"
    clean_artist = (artist or "Desconhecido").replace(" - Topic", "").strip() or "Desconhecido"
    raw_title = (title or "Sem título").strip()
    clean_title = clean_youtube_title(raw_title, clean_artist) if clean_titles else raw_title
    data: Dict[str, Any] = {
        "name": clean_title,
        "artists": [clean_artist],
        "artist": clean_artist,
        "genres": [],
        "disc_number": 1,
        "disc_count": 1,
        "album_name": album or list_name or clean_title,
        "album_artist": clean_artist,
        "duration": int(duration or 0),
        "year": 0,
        "date": "",
        "track_number": list_position or 1,
        "tracks_count": list_length or 1,
        "song_id": f"yt_{video_id}",
        "explicit": False,
        "publisher": "",
        "url": base_url,
        "isrc": None,
        "cover_url": cover_url or f"https://i.ytimg.com/vi/{video_id}/hqdefault.jpg",
        "copyright_text": None,
        "download_url": base_url,
        "lyrics": None,
        "popularity": None,
        "album_id": None,
        "list_name": list_name,
        "list_url": None,
        "list_position": list_position,
        "list_length": list_length,
        "artist_id": None,
        "album_type": None,
    }
    song = Song.from_data_dump(json.dumps(data))
    return song


def fetch_youtube_songs(
    url: str,
    cookie_file: Optional[str] = None,
    cookies_browser: Optional[str] = None,
    clean_titles: bool = True,
) -> List[Song]:
    """Extrai faixas de uma playlist, álbum ou vídeo do YouTube / YouTube Music (nativo < 1s + fallback yt-dlp)."""
    is_ytm = "music.youtube.com" in url.lower()

    # 1) Tenta extração 100% nativa (BeatSyncYtdl — ~0.7s sem abrir yt-dlp!)
    native_pl = NATIVE_YTDL.extract_playlist_native(url)
    if native_pl:
        list_title, items = native_pl
        total = len(items)
        return [
            _make_song_from_yt(
                video_id=it.video_id,
                title=it.title,
                artist=it.artist,
                album=list_title,
                duration=it.duration_sec,
                cover_url=it.cover_url,
                list_name=list_title,
                list_position=idx,
                list_length=total,
                is_ytm=is_ytm,
                clean_titles=clean_titles,
            )
            for idx, it in enumerate(items, 1)
        ]

    # 2) Fallback yt-dlp para vídeos únicos ou playlists privadas com cookies
    opts: Dict[str, Any] = {
        "quiet": True,
        "no_warnings": True,
        "extract_flat": "in_playlist",
        "skip_download": True,
        "ignoreerrors": True,
    }
    if cookies_browser:
        opts["cookiesfrombrowser"] = (cookies_browser,)
    elif cookie_file and Path(cookie_file).is_file():
        opts["cookiefile"] = cookie_file

    with yt_dlp.YoutubeDL(opts) as ydl:
        info = ydl.extract_info(url, download=False)

    if not info:
        return []

    songs: List[Song] = []
    if "entries" in info and info["entries"]:
        entries = [e for e in info["entries"] if e and e.get("id")]
        list_title = info.get("title") or "YouTube Playlist"
        total = len(entries)
        for idx, entry in enumerate(entries, 1):
            vid = entry.get("id")
            if not vid:
                continue
            thumbs = entry.get("thumbnails") or []
            cover = thumbs[-1].get("url") if thumbs else entry.get("thumbnail")
            artist = (
                entry.get("artist")
                or entry.get("channel")
                or entry.get("uploader")
                or "Desconhecido"
            )
            songs.append(
                _make_song_from_yt(
                    video_id=vid,
                    title=entry.get("title") or f"Faixa {idx}",
                    artist=artist,
                    album=entry.get("album") or list_title,
                    duration=int(entry.get("duration") or 0),
                    cover_url=cover,
                    list_name=list_title,
                    list_position=idx,
                    list_length=total,
                    is_ytm=is_ytm,
                    clean_titles=clean_titles,
                )
            )
    else:
        vid = info.get("id")
        if vid:
            artist = info.get("artist") or info.get("channel") or info.get("uploader") or "Desconhecido"
            songs.append(
                _make_song_from_yt(
                    video_id=vid,
                    title=info.get("title") or "Sem título",
                    artist=artist,
                    album=info.get("album") or "",
                    duration=int(info.get("duration") or 0),
                    cover_url=info.get("thumbnail"),
                    list_name=None,
                    list_position=1,
                    list_length=1,
                    is_ytm=is_ytm,
                    clean_titles=clean_titles,
                )
            )
    return songs


def search_ytmusic_songs(query: str, limit: int = 15, clean_titles: bool = True) -> List[Song]:
    """Busca várias músicas por texto direto no YouTube Music (BeatSyncYtdl nativo + fallback ytmusicapi)."""
    native_items = NATIVE_YTDL.search_songs_native(query, limit=limit)
    if native_items:
        total = len(native_items)
        return [
            _make_song_from_yt(
                video_id=it.video_id,
                title=it.title,
                artist=it.artist,
                album="",
                duration=it.duration_sec,
                cover_url=it.cover_url,
                list_name=None,
                list_position=idx,
                list_length=total,
                is_ytm=True,
                clean_titles=clean_titles,
            )
            for idx, it in enumerate(native_items, 1)
        ]

    from ytmusicapi import YTMusic

    ytm = YTMusic()
    results = ytm.search(query, filter="songs", limit=limit) or []
    songs: List[Song] = []
    valid = [r for r in results if r.get("videoId")]
    total = len(valid)
    for idx, item in enumerate(valid, 1):
        vid = item["videoId"]
        title = item.get("title") or "Sem título"
        artists_list = item.get("artists") or []
        artist = ", ".join(a.get("name", "") for a in artists_list if a.get("name")) or "Desconhecido"
        album_obj = item.get("album")
        album = album_obj.get("name", "") if isinstance(album_obj, dict) else ""
        dur_secs = int(item.get("duration_seconds") or 0)
        thumbs = item.get("thumbnails") or []
        cover = thumbs[-1].get("url") if thumbs else None
        songs.append(
            _make_song_from_yt(
                video_id=vid,
                title=title,
                artist=artist,
                album=album,
                duration=dur_secs,
                cover_url=cover,
                list_name=None,
                list_position=idx,
                list_length=total,
                is_ytm=True,
                clean_titles=clean_titles,
            )
        )
    return songs


def is_youtube_song(song: Song) -> bool:
    return bool(song.song_id and str(song.song_id).startswith("yt_")) or is_youtube_url(song.url or "")


def download_song_turbo_or_none(
    song: Song,
    output_template: str,
    file_format: str,
    bitrate: str,
    restrict: Optional[str] = None,
    overwrite: str = "skip",
    normalize_volume: bool = False,
    sponsor_block: bool = False,
    embed_cover: bool = True,
    download_lyrics: bool = False,
    progress_cb: Optional[Callable[[int, str], None]] = None,
) -> Optional[Path]:
    """Tenta baixar qualquer faixa (Spotify OU YouTube Music) pelo motor nativo BeatSyncYtdl Turbo."""
    target_path = create_file_name(
        song=song,
        template=output_template,
        file_extension=file_format,
        restrict=restrict,
    )
    target_path.parent.mkdir(parents=True, exist_ok=True)
    if overwrite == "skip" and target_path.is_file():
        LOGGER.log("SKIP", f"Já existe no disco -> {target_path.name}")
        if progress_cb:
            progress_cb(100, "Já existe")
        return target_path

    vid = extract_video_id_from_url(song.url or "") if is_youtube_song(song) else None
    artist_str = ", ".join(song.artists) if getattr(song, "artists", None) else (song.artist or "Desconhecido")
    return NATIVE_YTDL.download_song_turbo(
        title=song.name or "Sem título",
        artist=artist_str,
        album=getattr(song, "album_name", None) or getattr(song, "list_name", None) or "",
        target_path=target_path,
        file_format=file_format,
        bitrate=bitrate,
        duration_sec=int(getattr(song, "duration", 0) or 0),
        video_id=vid,
        cover_url=getattr(song, "cover_url", None),
        normalize_volume=normalize_volume,
        sponsor_block=sponsor_block,
        embed_cover=embed_cover,
        download_lyrics=download_lyrics,
        progress_cb=progress_cb,
    )


def download_youtube_song(
    song: Song,
    output_template: str,
    file_format: str,
    bitrate: str,
    restrict: Optional[str] = None,
    overwrite: str = "skip",
    normalize_volume: bool = False,
    sponsor_block: bool = False,
    embed_cover: bool = True,
    download_lyrics: bool = False,
    use_turbo: bool = True,
    cookie_file: Optional[str] = None,
    cookies_browser: Optional[str] = None,
    progress_cb: Optional[Callable[[int, str], None]] = None,
) -> Optional[Path]:
    """Baixa e converte uma faixa do YouTube/YT Music (BeatSyncYtdl Turbo primeiro + fallback yt-dlp)."""
    if use_turbo:
        turbo_path = download_song_turbo_or_none(
            song=song,
            output_template=output_template,
            file_format=file_format,
            bitrate=bitrate,
            restrict=restrict,
            overwrite=overwrite,
            normalize_volume=normalize_volume,
            sponsor_block=sponsor_block,
            embed_cover=embed_cover,
            download_lyrics=download_lyrics,
            progress_cb=progress_cb,
        )
        if turbo_path is not None:
            return turbo_path

    LOGGER.log("YT-DLP-FALLBACK", f"Acionando fallback yt-dlp para '{song.name}'...")
    target_path = create_file_name(
        song=song,
        template=output_template,
        file_extension=file_format,
        restrict=restrict,
    )
    target_path.parent.mkdir(parents=True, exist_ok=True)

    if overwrite == "skip" and target_path.is_file():
        LOGGER.log("SKIP", f"Já existe no disco -> {target_path.name}")
        if progress_cb:
            progress_cb(100, "Já existe")
        return target_path

    out_stem = str(target_path.with_suffix("")).replace("%", "%%")
    ffmpeg_exe = resolve_ffmpeg_executable()

    quality = "192"
    if bitrate and bitrate.lower().endswith("k"):
        m = re.match(r"(\d+)", bitrate)
        if m:
            quality = m.group(1)
    elif bitrate in ("auto", "disable"):
        quality = "0"

    postprocessors: List[Dict[str, Any]] = []
    if sponsor_block:
        postprocessors.append(
            {
                "key": "SponsorBlock",
                "categories": ["music_offtopic", "intro", "outro", "sponsor"],
            }
        )
        postprocessors.append(
            {
                "key": "ModifyChapters",
                "remove_sponsor_segments": ["music_offtopic", "intro", "outro", "sponsor"],
            }
        )

    postprocessors.append(
        {
            "key": "FFmpegExtractAudio",
            "preferredcodec": file_format,
            "preferredquality": quality,
        }
    )
    postprocessors.append({"key": "FFmpegMetadata", "add_metadata": True})
    want_thumb = embed_cover and file_format in ("mp3", "m4a", "flac", "opus")
    if want_thumb:
        postprocessors.append({"key": "EmbedThumbnail"})

    def _hook(d: Dict[str, Any]) -> None:
        if not progress_cb:
            return
        status = d.get("status")
        if status == "downloading":
            total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
            dl = d.get("downloaded_bytes") or 0
            pct = int((dl / total) * 80) if total > 0 else 25
            progress_cb(min(80, max(5, pct)), "Baixando...")
        elif status == "finished":
            progress_cb(88, "Convertendo...")

    opts: Dict[str, Any] = {
        "format": "bestaudio*/bestaudio/best",
        "outtmpl": out_stem + ".%(ext)s",
        "writethumbnail": want_thumb,
        "postprocessors": postprocessors,
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "retries": 5,
        "extractor_retries": 3,
        "progress_hooks": [_hook],
    }
    try:
        opts.update(get_local_deno_yt_dlp_options())
    except Exception:
        pass
    if ffmpeg_exe:
        opts["ffmpeg_location"] = str(Path(ffmpeg_exe).parent)
    if normalize_volume:
        opts["postprocessor_args"] = {"extractaudio": ["-af", "loudnorm=I=-14:TP=-1.5:LRA=11"]}
    if cookies_browser:
        opts["cookiesfrombrowser"] = (cookies_browser,)
    elif cookie_file and Path(cookie_file).is_file():
        opts["cookiefile"] = cookie_file

    try:
        with yt_dlp.YoutubeDL(opts) as ydl:
            ydl.download([song.url])
    finally:
        # Remove qualquer thumbnail temporaria solta que o yt-dlp tenha deixado na pasta
        for ext in (".webp", ".jpg", ".jpeg", ".png"):
            thumb = target_path.with_suffix(ext)
            if thumb.is_file():
                try:
                    thumb.unlink()
                except OSError:
                    pass

    if target_path.is_file():
        if progress_cb:
            progress_cb(100, "Salvo ✓")
        return target_path

    # Fallback: procurar arquivo gerado com o mesmo stem
    for cand in target_path.parent.glob(f"{target_path.stem}.*"):
        if cand.suffix.lower() == f".{file_format.lower()}":
            if progress_cb:
                progress_cb(100, "Salvo ✓")
            return cand
    return None
