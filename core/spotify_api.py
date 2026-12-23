"""Cliente oficial da Spotify Web API (OAuth Client Credentials) para o BeatSync Desktop.

100% opcional: ativado em Configurações com Client ID e Client Secret do Spotify Developer Dashboard.
"""

from __future__ import annotations

import base64
import json
import re
import time
import unicodedata
from dataclasses import dataclass
from typing import List, Optional, Tuple
from urllib.parse import quote

import requests

from core.beatsync_ytdl import CatalogItem, CatalogSearchResult, LOGGER


@dataclass
class SpotifyPreviewTrack:
    name: str
    artist: str
    duration: int
    url: str
    cover_url: Optional[str] = None


_OFFICIAL_PLAYLIST_DEFS: List[Tuple[str, str, int, str, str]] = [
    ("37i9dQZF1DXdSjVZQzv2tl", "Esquenta Sertanejo", 50, "https://i.scdn.co/image/ab67706f00000002a989091cbef41bb9724e2a98", "sertanejo modao brasil esquenta top universitario"),
    ("37i9dQZF1DX0FOF1IUWK1W", "Top Brasil", 50, "https://i.scdn.co/image/ab67706f0000000275a8c5bd0f5ef04f9cce00d5", "top brasil sertanejo funk pagode pop hits sucesso"),
    ("37i9dQZEVXbMXbN3EUUhlg", "Top 50 - Brazil", 50, "https://charts-images.scdn.co/assets/locale_en/regional/daily/region_br_default.jpg", "top 50 brasil brazil sertanejo funk viral charts"),
    ("37i9dQZEVXbKzoK95AbRy9", "Top Songs - Brazil", 50, "https://charts-images.scdn.co/assets/locale_en/regional/weekly/region_br_default.jpg", "top songs brasil semanal charts hits"),
    ("37i9dQZF1DWTkIwO2HDifB", "Funk Hits", 51, "https://i.scdn.co/image/ab67706f00000002d572bc9b0f5ad99c4e937f1d", "funk hits brasil baile festa pancadao"),
    ("37i9dQZF1DX34KNiFQJNVm", "Novidades da Semana", 76, "https://i.scdn.co/image/ab67706f00000002b466c8e3a251948c62345672", "novidades semana lancamentos brasil sertanejo funk pop"),
    ("37i9dQZF1DWVLcZxJO5zyf", "Pop Brasil", 50, "https://i.scdn.co/image/ab67706f000000025f948ff9bfd4b5a944068874", "pop brasil hits nacional"),
    ("37i9dQZF1DX6aTaZa0K6VA", "Pop Up", 100, "https://i.scdn.co/image/ab67706f0000000284ba3e4e078031c24de5c7a8", "pop up hits brasil internacional"),
    ("37i9dQZF1DX8mWv7JDZ0Ht", "Pop Leve", 80, "https://i.scdn.co/image/ab67706f0000000249a707aba93209968aa37997", "pop leve mpb acustico relax brasil"),
    ("37i9dQZF1DXcBWIGoYBM5M", "Today's Top Hits", 50, "https://i.scdn.co/image/ab67706f0000000221a4937872f1dc81e2f37cd1", "top hits pop internacional global"),
    ("37i9dQZEVXbMDoHDwVN2tF", "Top 50 - Global", 50, "https://charts-images.scdn.co/assets/locale_en/regional/daily/region_global_default.jpg", "top 50 global mundial internacional"),
    ("37i9dQZF1DX0BcQWzuB7ZO", "Dance Hits", 50, "https://i.scdn.co/image/ab67706f00000002097511a413dcc643ed92cd2d", "eletronica dance dj balada festa edm"),
    ("37i9dQZF1DWXRqgorJj26U", "Rock Classics", 100, "https://i.scdn.co/image/ab67706f00000002694bf33281695f3b7542a09a", "rock classicos classico antigo"),
    ("37i9dQZF1DX4o1oenSJRJd", "All Out 2000s", 100, "https://i.scdn.co/image/ab67706f00000002043bfef44142136749fc2917", "2000 flashback antigo nostalgico pop rock"),
]


def _fold(s: str) -> str:
    return unicodedata.normalize("NFKD", s.lower()).encode("ascii", "ignore").decode("ascii")


OFFICIAL_SPOTIFY_PLAYLISTS: List[CatalogItem] = [
    CatalogItem(
        kind="playlist",
        title=title,
        subtitle=f"Spotify Oficial · {cnt} músicas",
        cover_url=cover,
        url=f"https://open.spotify.com/playlist/{pid}",
    )
    for pid, title, cnt, cover, _ in _OFFICIAL_PLAYLIST_DEFS
]

OFFICIAL_YTM_PLAYLISTS: List[CatalogItem] = [
    CatalogItem(
        kind="playlist",
        title="Top 100 músicas — Brasil",
        subtitle="YouTube Music Oficial · Rankings",
        cover_url="https://yt3.googleusercontent.com/MP_qm15MfN1Y2Jpx3sYfw4Fz0w1xvC33JJ9ICVCl7TcJUDmxxTN7IA0q7NXkzLgW7sAq-VXF6-Ot=s1200",
        url="https://music.youtube.com/playlist?list=PL4fGSI1pDJn7rGBE8kEC0CqTa1nMh9AKB",
    ),
    CatalogItem(
        kind="playlist",
        title="Sertanejo 2026",
        subtitle="YouTube Music Oficial · 83 músicas",
        cover_url="https://yt3.googleusercontent.com/PISqrYgdaQ6Z1CbC44kI86qg3zweFuALd-EyWEbyXvCTdFqujYGMLVj1tR_GI7J18VUHimsG8Mpg7fhi=w544-h544-l90-rj",
        url="https://music.youtube.com/playlist?list=RDCLAK5uy_nTnqah_CdeOdgJqrTGspJoN7YwiKEtTyU",
    ),
    CatalogItem(
        kind="playlist",
        title="Sertanejo anos 90",
        subtitle="YouTube Music Oficial · 50 músicas",
        cover_url="https://yt3.googleusercontent.com/RgJKxHJCkLAIhBCu-jmCEP_X4-5Ne1NzyTDAMYnisaVjfRVN_oJAUbzuRh_C7qaFnCh0hd2Ccszaevw=w544-h544-l90-rj",
        url="https://music.youtube.com/playlist?list=RDCLAK5uy_lxq0S7Z2LBePbSsLw0MXBzTl3NHMcOgJI",
    ),
    CatalogItem(
        kind="playlist",
        title="Hits Pagode",
        subtitle="YouTube Music Oficial · 66 músicas",
        cover_url="https://yt3.googleusercontent.com/6hS5tPpby4-l4KsgK8QZpFTxR_h1GMsSWG6xxMKwEXE_rFPHtZpo47kEEGQF-jzpzYOjDcMuFowzO5A=w544-h544-l90-rj",
        url="https://music.youtube.com/playlist?list=RDCLAK5uy_l3s4Q5jYhWRQvtT6U1lFkX2ruLBLk06Ws",
    ),
    CatalogItem(
        kind="playlist",
        title="Funk Hits 2025",
        subtitle="YouTube Music Oficial · 50 músicas",
        cover_url="https://yt3.googleusercontent.com/5hI5s7nysJeKI558hPelANd7_ErWNFzldxG0qBwHikvcM_pGRBnuHyKNJb6OUOsg3ADRD0LnPv-N-Q=w544-h544-l90-rj",
        url="https://music.youtube.com/playlist?list=RDCLAK5uy_lXSO3JhjcxNxiEWLDi_ZWNo-vxlkj1rSo",
    ),
    CatalogItem(
        kind="playlist",
        title="Hits do Pop",
        subtitle="YouTube Music Oficial · 82 músicas",
        cover_url="https://yt3.googleusercontent.com/p_K-DOkHXwc76Xsbji0PLOJ9vifdcjD5pMTcDNllEXyCHaGm2GsoPwZZt6Ic9kKqNM6RuMludulqzXU=w544-h544-l90-rj",
        url="https://music.youtube.com/playlist?list=RDCLAK5uy_lZ32ZkoFX7w5em8lEGCKAB3aTkay7_mJc",
    ),
    CatalogItem(
        kind="playlist",
        title="Reino Gospel",
        subtitle="YouTube Music Oficial · 50 músicas",
        cover_url="https://yt3.googleusercontent.com/hL4ePs8XU-BD92M0y9O0rJFdMpn0MtPzSCncEb7NiqZVtq0uWmbz6l5Xl1z4imUK7RTMWbvxWz1wKg=w544-h544-l90-rj",
        url="https://music.youtube.com/playlist?list=RDCLAK5uy_mbb-lRkG61B8sWYrEDPd7xWNpkeZSUwDo",
    ),
    CatalogItem(
        kind="playlist",
        title="Electronic Euphoria",
        subtitle="YouTube Music Oficial · 76 músicas",
        cover_url="https://yt3.googleusercontent.com/f3DyJkHQuGiWyhCNF_z6ysTHycZ7g_QYTknA7Zc2QdEXBbZTdyggfxu7jRI_ZL1fxNsjitU1ozmYazkk=w544-h544-l90-rj",
        url="https://music.youtube.com/playlist?list=RDCLAK5uy_lyoNj0Q6ICbWoFgMJOSjLDhVxJRH6xYu4",
    ),
    CatalogItem(
        kind="playlist",
        title="Os maiores clássicos do rock",
        subtitle="YouTube Music Oficial · 69 músicas",
        cover_url="https://yt3.googleusercontent.com/e2bZf8Kkwehg9pS_5gZ5EoMLdfhuS7SV6BRDMhESDMopG2ULcoBY3XYm5CZta-LPr5b-w2eOzr1ezqs=w544-h544-l90-rj",
        url="https://music.youtube.com/playlist?list=RDCLAK5uy_kyDpruSVKOljBAnZyZgmDammzk9NI9XjI",
    ),
    CatalogItem(
        kind="playlist",
        title="Top 100 músicas no mundo",
        subtitle="YouTube Music Oficial · Global",
        cover_url="https://yt3.googleusercontent.com/tJDbaZ7FhnGhgX7dvCWjLKJ9uT2LwMKdQQ13fi5FaNx9FaHA8XByfbOlYDoUr6aOnNioy4HOyfI=s1200",
        url="https://music.youtube.com/playlist?list=PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i",
    ),
]


def match_official_playlists(query: str) -> List[CatalogItem]:
    terms = [t for t in re.split(r"\s+", _fold(query)) if len(t) >= 3]
    if not terms:
        return []
    out: List[CatalogItem] = []
    for pid, title, cnt, cover, tags in _OFFICIAL_PLAYLIST_DEFS:
        hay = _fold(f"{title} {tags}")
        if any(t in hay for t in terms):
            out.append(
                CatalogItem(
                    kind="playlist",
                    title=title,
                    subtitle=f"Spotify Oficial · {cnt} músicas",
                    cover_url=cover,
                    url=f"https://open.spotify.com/playlist/{pid}",
                )
            )
    return out


class SpotifyApiClient:
    def __init__(self) -> None:
        self._session = requests.Session()
        self._token: str = ""
        self._key: str = ""
        self._expires_at: float = 0.0

    def get_access_token(self, client_id: str, client_secret: str) -> Tuple[Optional[str], Optional[str]]:
        cid = (client_id or "").strip()
        sec = (client_secret or "").strip()
        if not cid or not sec:
            return None, "Preencha Client ID e Client Secret."
        key = f"{cid}:{sec}"
        now = time.monotonic()
        if self._token and self._key == key and now < self._expires_at - 30.0:
            return self._token, None
        try:
            basic = base64.b64encode(key.encode("utf-8")).decode("ascii")
            resp = self._session.post(
                "https://accounts.spotify.com/api/token",
                data={"grant_type": "client_credentials"},
                headers={"Authorization": f"Basic {basic}"},
                timeout=12,
            )
            if not resp.ok:
                err_desc = ""
                try:
                    err_desc = resp.json().get("error_description", "")
                except Exception:
                    pass
                return None, f"Spotify recusou as credenciais (HTTP {resp.status_code}{': ' + err_desc if err_desc else ''})"
            data = resp.json()
            tok = str(data.get("access_token") or "")
            exp = float(data.get("expires_in") or 3600)
            if not tok:
                return None, "Token vazio retornado pelo Spotify."
            self._token = tok
            self._key = key
            self._expires_at = time.monotonic() + exp
            return tok, None
        except Exception as exc:
            return None, f"Erro de rede: {exc}"

    def test_credentials(self, client_id: str, client_secret: str) -> Tuple[bool, str]:
        self._token = ""
        tok, err = self.get_access_token(client_id, client_secret)
        if tok:
            return True, "Conectado à API oficial do Spotify!"
        return False, err or "Falha ao autenticar no Spotify."

    def search_catalog_via_proxy(self, query: str, server_url: str) -> Optional[CatalogSearchResult]:
        base = (server_url or "").strip().rstrip("/")
        if base.endswith("/dl"):
            base = base[:-3].rstrip("/")
        if not base:
            return None
        t0 = time.monotonic()
        try:
            url = f"{base}/api/spotify/search?q={quote(query.strip())}&type=track,playlist,album&market=BR&limit=50"
            resp = self._session.get(url, timeout=12)
            if not resp.ok:
                LOGGER.log("ERRO", f"Spotify Proxy HTTP {resp.status_code}")
                return None
            root = resp.json()
        except Exception as exc:
            LOGGER.log("ERRO", f"Spotify Proxy exceção: {exc}")
            return None
        return self._parse_search_json(query, root, t0, "Spotify Proxy")

    def search_catalog(self, query: str, client_id: str, client_secret: str) -> Optional[CatalogSearchResult]:
        t0 = time.monotonic()
        tok, err = self.get_access_token(client_id, client_secret)
        if not tok:
            LOGGER.log("ERRO", f"Spotify API falhou: {err}")
            return None
        try:
            url = f"https://api.spotify.com/v1/search?q={quote(query.strip())}&type=track,playlist,album&market=BR&limit=50"
            resp = self._session.get(url, headers={"Authorization": f"Bearer {tok}"}, timeout=12)
            if not resp.ok:
                LOGGER.log("ERRO", f"Spotify search HTTP {resp.status_code}")
                return None
            root = resp.json()
        except Exception as exc:
            LOGGER.log("ERRO", f"Spotify search exceção: {exc}")
            return None
        return self._parse_search_json(query, root, t0, "Spotify API")

    def _parse_search_json(self, query: str, root: dict, t0: float, source_label: str) -> CatalogSearchResult:

        songs: List[CatalogItem] = []
        for o in (root.get("tracks") or {}).get("items") or []:
            if not isinstance(o, dict) or not o.get("id"):
                continue
            artists = ", ".join(a.get("name", "") for a in (o.get("artists") or []) if a.get("name")) or "Spotify"
            dur_sec = int((o.get("duration_ms") or 0) // 1000)
            dur_str = f" · {dur_sec // 60}:{dur_sec % 60:02d}" if dur_sec > 0 else ""
            imgs = (o.get("album") or {}).get("images") or []
            cover = imgs[0].get("url") if imgs else None
            songs.append(
                CatalogItem(
                    kind="song",
                    title=str(o.get("name") or ""),
                    subtitle=f"{artists}{dur_str}",
                    cover_url=cover,
                    url=f"https://open.spotify.com/track/{o['id']}",
                    duration_sec=dur_sec,
                )
            )

        playlists: List[CatalogItem] = []
        seen_pl_urls: set[str] = set()
        for off in match_official_playlists(query):
            if off.url not in seen_pl_urls:
                seen_pl_urls.add(off.url)
                playlists.append(off)
        for o in (root.get("playlists") or {}).get("items") or []:
            if not isinstance(o, dict) or not o.get("id"):
                continue
            pl_url = f"https://open.spotify.com/playlist/{o['id']}"
            if pl_url in seen_pl_urls:
                continue
            seen_pl_urls.add(pl_url)
            owner = (o.get("owner") or {}).get("display_name") or "Spotify"
            total_t = (o.get("tracks") or {}).get("total") or 0
            sub = f"{owner} · {total_t} músicas" if total_t else owner
            imgs = o.get("images") or []
            cover = imgs[0].get("url") if imgs else None
            playlists.append(
                CatalogItem(
                    kind="playlist",
                    title=str(o.get("name") or ""),
                    subtitle=sub,
                    cover_url=cover,
                    url=pl_url,
                )
            )

        albums: List[CatalogItem] = []
        for o in (root.get("albums") or {}).get("items") or []:
            if not isinstance(o, dict) or not o.get("id"):
                continue
            artists = o.get("artists") or []
            artist = artists[0].get("name") if artists else "Spotify"
            year = str(o.get("release_date") or "")[:4]
            sub = f"{artist} · {year}" if year else str(artist)
            imgs = o.get("images") or []
            cover = imgs[0].get("url") if imgs else None
            albums.append(
                CatalogItem(
                    kind="album",
                    title=str(o.get("name") or ""),
                    subtitle=sub,
                    cover_url=cover,
                    url=f"https://open.spotify.com/album/{o['id']}",
                )
            )

        LOGGER.log(
            "BUSCA",
            f"{source_label} '{query}': {len(songs)} música(s), {len(playlists)} playlist(s), {len(albums)} álbum(ns) em {int((time.monotonic() - t0) * 1000)}ms",
        )
        return CatalogSearchResult(query=query, songs=songs, playlists=playlists, albums=albums)

    def fetch_collection_tracks(
        self, spotify_url: str, client_id: str, client_secret: str
    ) -> List[SpotifyPreviewTrack]:
        """Lista as faixas de uma playlist ou álbum do Spotify para pré-visualização instantânea."""
        m_pl = re.search(r"open\.spotify\.com/playlist/([A-Za-z0-9]+)", spotify_url)
        m_alb = re.search(r"open\.spotify\.com/album/([A-Za-z0-9]+)", spotify_url)
        out: List[SpotifyPreviewTrack] = []
        tok, _ = self.get_access_token(client_id, client_secret)
        if tok:
            try:
                if m_pl:
                    pl_id = m_pl.group(1)
                    next_url: Optional[str] = f"https://api.spotify.com/v1/playlists/{pl_id}/tracks?market=BR&limit=100"
                    while next_url and len(out) < 300:
                        resp = self._session.get(next_url, headers={"Authorization": f"Bearer {tok}"}, timeout=12)
                        if not resp.ok:
                            break
                        data = resp.json()
                        for item in data.get("items") or []:
                            tr = (item or {}).get("track") or {}
                            if not tr.get("name"):
                                continue
                            artists = ", ".join(a.get("name", "") for a in (tr.get("artists") or []) if a.get("name")) or "Spotify"
                            out.append(
                                SpotifyPreviewTrack(
                                    name=str(tr["name"]),
                                    artist=artists,
                                    duration=int((tr.get("duration_ms") or 0) // 1000),
                                    url=f"https://open.spotify.com/track/{tr.get('id', '')}",
                                )
                            )
                        next_url = data.get("next")
                elif m_alb:
                    alb_id = m_alb.group(1)
                    resp = self._session.get(
                        f"https://api.spotify.com/v1/albums/{alb_id}/tracks?market=BR&limit=50",
                        headers={"Authorization": f"Bearer {tok}"},
                        timeout=12,
                    )
                    if resp.ok:
                        for tr in (resp.json().get("items") or []):
                            if not tr.get("name"):
                                continue
                            artists = ", ".join(a.get("name", "") for a in (tr.get("artists") or []) if a.get("name")) or "Spotify"
                            out.append(
                                SpotifyPreviewTrack(
                                    name=str(tr["name"]),
                                    artist=artists,
                                    duration=int((tr.get("duration_ms") or 0) // 1000),
                                    url=f"https://open.spotify.com/track/{tr.get('id', '')}",
                                )
                            )
            except Exception:
                pass
        # Fallback via Embed público do Spotify (funciona para playlists oficiais 37i9dQZF1...)
        if not out and (m_pl or m_alb):
            try:
                kind_str = "playlist" if m_pl else "album"
                ent_id = m_pl.group(1) if m_pl else m_alb.group(1)
                embed_url = f"https://open.spotify.com/embed/{kind_str}/{ent_id}"
                resp = self._session.get(
                    embed_url,
                    headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"},
                    timeout=12,
                )
                if resp.ok:
                    m_next = re.search(
                        r'<script id="__NEXT_DATA__" type="application/json">(.*?)</script>',
                        resp.text,
                    )
                    if m_next:
                        data = json.loads(m_next.group(1))
                        ent = (
                            data.get("props", {})
                            .get("pageProps", {})
                            .get("state", {})
                            .get("data", {})
                            .get("entity", {})
                        )
                        for tr in ent.get("trackList") or []:
                            title = str(tr.get("title") or "").strip()
                            if not title:
                                continue
                            artist = str(tr.get("subtitle") or "Spotify").replace("\u00a0", " ").strip()
                            dur = int((tr.get("duration") or 0) // 1000)
                            uri = str(tr.get("uri") or "")
                            tid = uri.split(":")[-1] if ":" in uri else ""
                            out.append(
                                SpotifyPreviewTrack(
                                    name=title,
                                    artist=artist,
                                    duration=dur,
                                    url=f"https://open.spotify.com/track/{tid}" if tid else spotify_url,
                                )
                            )
            except Exception:
                pass
        return out


SPOTIFY_API = SpotifyApiClient()
