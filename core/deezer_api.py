"""Cliente nativo da API pública do Deezer (100% gratuita, sem login, sem chave e sem Premium).

Permite buscar Músicas, Playlists e Álbuns, listar todas as faixas de coleções e
baixar/tocar pelo motor BeatSyncYtdl (Art Tracks oficiais).
"""

from __future__ import annotations

import re
import time
from concurrent.futures import ThreadPoolExecutor
from typing import List, Optional, Tuple
from urllib.parse import quote

import requests

from core.beatsync_ytdl import CatalogItem, CatalogSearchResult, LOGGER
from core.spotify_api import SpotifyPreviewTrack

_PLAYLIST_RE = re.compile(r"deezer\.com/(?:[a-z]{2}/)?playlist/(\d+)", re.IGNORECASE)
_ALBUM_RE = re.compile(r"deezer\.com/(?:[a-z]{2}/)?album/(\d+)", re.IGNORECASE)
_TRACK_RE = re.compile(r"deezer\.com/(?:[a-z]{2}/)?track/(\d+)", re.IGNORECASE)

OFFICIAL_DEEZER_PLAYLISTS: List[CatalogItem] = [
    CatalogItem(
        kind="playlist",
        title="Top Brasil",
        subtitle="Deezer Oficial · Ranking Brasil",
        cover_url="https://e-cdns-images.dzcdn.net/images/playlist/723c1b2999b5333d9d14046e48800547/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/1111141961",
    ),
    CatalogItem(
        kind="playlist",
        title="Sertanejo Universitário",
        subtitle="Deezer Oficial · Hits Sertanejos",
        cover_url="https://e-cdns-images.dzcdn.net/images/playlist/4c25e1b61d14b3e5e5e7a4a4e26f2b31/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/1184266191",
    ),
    CatalogItem(
        kind="playlist",
        title="Top 100 Global",
        subtitle="Deezer Oficial · Mundiais",
        cover_url="https://e-cdns-images.dzcdn.net/images/playlist/090624c8b136c1f1a098007e3d4206a2/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/3155776842",
    ),
    CatalogItem(
        kind="playlist",
        title="Funk Hits Brasil",
        subtitle="Deezer Oficial · Baile & Hits",
        cover_url="https://e-cdns-images.dzcdn.net/images/playlist/b8868724e4b52748b2d5a4854784d786/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/1362526495",
    ),
    CatalogItem(
        kind="playlist",
        title="Pagodeando",
        subtitle="Deezer Oficial · Pagode & Samba",
        cover_url="https://e-cdns-images.dzcdn.net/images/playlist/3e6e485c3726c4f9206a6bc268b1031f/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/1282483245",
    ),
    CatalogItem(
        kind="playlist",
        title="Modão Sertanejo",
        subtitle="Deezer Oficial · Raiz & Clássicos",
        cover_url="https://e-cdns-images.dzcdn.net/images/playlist/5f6789213a4084c96d83516e24f4e4bc/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/2178306802",
    ),
]


def is_deezer_url(url: str) -> bool:
    u = (url or "").strip().lower()
    return "deezer.com/" in u or "dzr.page.link/" in u or "link.deezer.com/" in u


class DeezerApiClient:
    def __init__(self) -> None:
        self._session = requests.Session()
        self._session.headers.update({"User-Agent": "BeatSync/1.0"})

    def _get_json(self, url: str) -> Optional[dict]:
        try:
            r = self._session.get(url, timeout=12)
            if not r.ok:
                return None
            data = r.json()
            return data if isinstance(data, dict) else None
        except Exception:
            return None

    def _resolve_short_url(self, url: str) -> str:
        u = (url or "").strip()
        if "dzr.page.link" not in u and "link.deezer.com" not in u:
            return u
        try:
            r = self._session.get(u, allow_redirects=True, timeout=10)
            return r.url or u
        except Exception:
            return u

    def search_catalog(self, query: str) -> Optional[CatalogSearchResult]:
        q = (query or "").strip()
        if not q:
            return None
        t0 = time.monotonic()
        enc = quote(q)
        with ThreadPoolExecutor(max_workers=3) as pool:
            f_tr = pool.submit(self._get_json, f"https://api.deezer.com/search/track?q={enc}&limit=35")
            f_pl = pool.submit(self._get_json, f"https://api.deezer.com/search/playlist?q={enc}&limit=25")
            f_al = pool.submit(self._get_json, f"https://api.deezer.com/search/album?q={enc}&limit=25")
            tr_json = f_tr.result()
            pl_json = f_pl.result()
            al_json = f_al.result()

        if tr_json is None and pl_json is None and al_json is None:
            return None

        songs: List[CatalogItem] = []
        for o in (tr_json or {}).get("data") or []:
            if not isinstance(o, dict) or not o.get("id"):
                continue
            title = str(o.get("title") or "").strip()
            if not title:
                continue
            artist = str((o.get("artist") or {}).get("name") or "Deezer")
            dur = int(o.get("duration") or 0)
            dur_str = f" · {dur // 60}:{dur % 60:02d}" if dur > 0 else ""
            alb = o.get("album") or {}
            cover = alb.get("cover_big") or alb.get("cover_medium") or None
            songs.append(
                CatalogItem(
                    kind="song",
                    title=title,
                    subtitle=f"{artist}{dur_str}",
                    cover_url=cover,
                    url=f"https://www.deezer.com/track/{o['id']}",
                    duration_sec=dur,
                )
            )

        playlists: List[CatalogItem] = []
        for o in (pl_json or {}).get("data") or []:
            if not isinstance(o, dict) or not o.get("id"):
                continue
            title = str(o.get("title") or "").strip()
            if not title:
                continue
            user = str((o.get("user") or {}).get("name") or "Deezer")
            nb = int(o.get("nb_tracks") or 0)
            sub = f"{user} · {nb} músicas" if nb else user
            cover = o.get("picture_big") or o.get("picture_medium") or None
            playlists.append(
                CatalogItem(
                    kind="playlist",
                    title=title,
                    subtitle=sub,
                    cover_url=cover,
                    url=f"https://www.deezer.com/playlist/{o['id']}",
                )
            )

        albums: List[CatalogItem] = []
        for o in (al_json or {}).get("data") or []:
            if not isinstance(o, dict) or not o.get("id"):
                continue
            title = str(o.get("title") or "").strip()
            if not title:
                continue
            artist = str((o.get("artist") or {}).get("name") or "Deezer")
            nb = int(o.get("nb_tracks") or 0)
            sub = f"{artist} · {nb} faixas" if nb else artist
            cover = o.get("cover_big") or o.get("cover_medium") or None
            albums.append(
                CatalogItem(
                    kind="album",
                    title=title,
                    subtitle=sub,
                    cover_url=cover,
                    url=f"https://www.deezer.com/album/{o['id']}",
                )
            )

        LOGGER.log(
            "BUSCA",
            f"Deezer '{q}': {len(songs)} música(s), {len(playlists)} playlist(s), {len(albums)} álbum(ns) em {int((time.monotonic() - t0) * 1000)}ms",
        )
        return CatalogSearchResult(query=q, songs=songs, playlists=playlists, albums=albums)

    def fetch_collection_tracks(self, raw_url: str) -> Tuple[str, List[SpotifyPreviewTrack]]:
        url = self._resolve_short_url(raw_url)
        m_pl = _PLAYLIST_RE.search(url)
        if m_pl:
            pid = m_pl.group(1)
            meta = self._get_json(f"https://api.deezer.com/playlist/{pid}") or {}
            col_title = str(meta.get("title") or "Playlist Deezer")
            pl_cover = meta.get("picture_xl") or meta.get("picture_big")
            out: List[SpotifyPreviewTrack] = []
            next_url: Optional[str] = f"https://api.deezer.com/playlist/{pid}/tracks?limit=100"
            pages = 0
            while next_url and pages < 5:
                data = self._get_json(next_url)
                if not data:
                    break
                for o in data.get("data") or []:
                    if not isinstance(o, dict) or not o.get("id"):
                        continue
                    title = str(o.get("title") or "").strip()
                    if not title:
                        continue
                    artist = str((o.get("artist") or {}).get("name") or "Deezer")
                    alb = o.get("album") or {}
                    cover = alb.get("cover_xl") or alb.get("cover_big") or pl_cover
                    out.append(
                        SpotifyPreviewTrack(
                            name=title,
                            artist=artist,
                            duration=int(o.get("duration") or 0),
                            url=f"https://www.deezer.com/track/{o['id']}",
                            cover_url=cover,
                        )
                    )
                next_url = data.get("next") or None
                pages += 1
            return col_title, out

        m_alb = _ALBUM_RE.search(url)
        if m_alb:
            aid = m_alb.group(1)
            meta = self._get_json(f"https://api.deezer.com/album/{aid}") or {}
            col_title = str(meta.get("title") or "Álbum Deezer")
            alb_cover = meta.get("cover_xl") or meta.get("cover_big")
            alb_artist = str((meta.get("artist") or {}).get("name") or "Deezer")
            out = []
            for o in (meta.get("tracks") or {}).get("data") or []:
                if not isinstance(o, dict) or not o.get("id"):
                    continue
                title = str(o.get("title") or "").strip()
                if not title:
                    continue
                artist = str((o.get("artist") or {}).get("name") or alb_artist)
                out.append(
                    SpotifyPreviewTrack(
                        name=title,
                        artist=artist,
                        duration=int(o.get("duration") or 0),
                        url=f"https://www.deezer.com/track/{o['id']}",
                        cover_url=alb_cover,
                    )
                )
            return col_title, out

        m_tr = _TRACK_RE.search(url)
        if m_tr:
            tid = m_tr.group(1)
            o = self._get_json(f"https://api.deezer.com/track/{tid}") or {}
            title = str(o.get("title") or "").strip()
            if title:
                artist = str((o.get("artist") or {}).get("name") or "Deezer")
                alb = o.get("album") or {}
                cover = alb.get("cover_xl") or alb.get("cover_big")
                return title, [
                    SpotifyPreviewTrack(
                        name=title,
                        artist=artist,
                        duration=int(o.get("duration") or 0),
                        url=f"https://www.deezer.com/track/{tid}",
                        cover_url=cover,
                    )
                ]
        return "Deezer", []


DEEZER_API = DeezerApiClient()


def fetch_deezer_songs(raw_url: str) -> list:
    """Converte uma playlist, álbum ou música do Deezer em objetos spotdl Song para a fila de download."""
    from spotdl.types.song import Song

    col_title, items = DEEZER_API.fetch_collection_tracks(raw_url)
    total = len(items)
    songs = []
    for idx, tr in enumerate(items, start=1):
        art_list = [a.strip() for a in re.split(r",|&|feat\.", tr.artist or "", flags=re.IGNORECASE) if a.strip()] or ["Deezer"]
        tid = re.sub(r"\D+", "", tr.url or "") or str(idx)
        s = Song.from_missing_data(
            name=tr.name,
            artists=art_list,
            artist=art_list[0],
            album_name=col_title,
            album_artist=art_list[0],
            duration=tr.duration or 0,
            url=tr.url,
            song_id=f"dz_{tid}",
            cover_url=tr.cover_url,
            list_name=col_title if total > 1 else None,
            list_url=raw_url if total > 1 else None,
            list_position=idx if total > 1 else None,
            list_length=total if total > 1 else None,
            track_number=idx,
            tracks_count=total,
        )
        songs.append(s)
    return songs

