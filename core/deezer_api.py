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
        subtitle="Deezer Oficial · 100 músicas",
        cover_url="https://cdn-images.dzcdn.net/images/playlist/cec8c04c6e10f69af2702dc1c89b5366/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/1111141961",
    ),
    CatalogItem(
        kind="playlist",
        title="Sertanejo",
        subtitle="Deezer · 106 músicas",
        cover_url="https://cdn-images.dzcdn.net/images/cover/fc975c43c721281bc3dc340050ab862c-5e14d8bfc103ec37434dc8adde38dcc9-475a8a3e555bc016fd663c0c1b2a2443-1d510724ddf0178a9f0125a0b5709dd5/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/7372000084",
    ),
    CatalogItem(
        kind="playlist",
        title="Modão Sertanejo",
        subtitle="Deezer · 113 músicas",
        cover_url="https://cdn-images.dzcdn.net/images/playlist/645f2d871f2932b09b5a2305b76336a6/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/14599553981",
    ),
    CatalogItem(
        kind="playlist",
        title="Pagode",
        subtitle="Deezer · 51 músicas",
        cover_url="https://cdn-images.dzcdn.net/images/playlist/fd87b22b0243caaf3d2d6f177b33818d/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/15227704043",
    ),
    CatalogItem(
        kind="playlist",
        title="Funk Hits",
        subtitle="Deezer · 63 músicas",
        cover_url="https://cdn-images.dzcdn.net/images/cover/172c0ff4ae12fdd37850c7d9f800d2ce-3e466897f11efdf7facfea51a60232ec-626d78ac437d10eb8580fc3cc3c278f8-5cd9a523bf5592d04e50a97c8aeeceb3/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/5066730264",
    ),
    CatalogItem(
        kind="playlist",
        title="Pop Brasil",
        subtitle="Deezer · 53 músicas",
        cover_url="https://cdn-images.dzcdn.net/images/playlist/6784e210c6f31e9345128401284fbd70/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/16021329283",
    ),
    CatalogItem(
        kind="playlist",
        title="Gospel Brasil",
        subtitle="Deezer · 160 músicas",
        cover_url="https://cdn-images.dzcdn.net/images/playlist/d11cba8db25f7ada6e638a84c69da4b7/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/14912524883",
    ),
    CatalogItem(
        kind="playlist",
        title="Eletrônica Brasil",
        subtitle="Deezer · 140 músicas",
        cover_url="https://cdn-images.dzcdn.net/images/cover/29ac5420db1e52714fdff44471b7bac4-1a9b762d7e2b40057e4e3a1830b63833-893011bf63d06addc608f8b3453bd7d4-baaf513b65d140007c30b4ed59140d1e/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/13468911123",
    ),
    CatalogItem(
        kind="playlist",
        title="Rock Brasil",
        subtitle="Deezer · 220 músicas",
        cover_url="https://cdn-images.dzcdn.net/images/cover/425adeefd820fe7fa2be7d5a3127dfff-d0f3cc162a53ec048b5500d0d72ad8ec-b8b872b81a0b8b05beeda8b5d084fbb5-9b982127b7cbf5e357285b3ee9783277/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/12576728943",
    ),
    CatalogItem(
        kind="playlist",
        title="Top 100 Global",
        subtitle="Deezer Oficial · 100 músicas",
        cover_url="https://cdn-images.dzcdn.net/images/playlist/0b92c2f9e94a1a3650f0de769c4fc07c/500x500-000000-80-0-0.jpg",
        url="https://www.deezer.com/playlist/3155776842",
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

