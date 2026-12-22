"""Atualização automática do BeatSync Desktop (mesma arquitetura SHA-256 do DeskRemote).

- Consulta `<serverUrl>/beatsync-version.json` (com Bearer token opcional).
- Compara versão `AAAAMMDDhhmm` com `APP_VERSION`.
- Baixa `BeatSync.exe` com callback de progresso e valida SHA-256 antes de trocar.
- No Windows congelado (PyInstaller), renomeia o `.exe` em uso para `.old`, coloca o novo no lugar e reabre o app.
"""

from __future__ import annotations

import hashlib
import os
import subprocess
import sys
from dataclasses import dataclass
from pathlib import Path
from typing import Callable, Optional, Tuple

import requests

from core.version import APP_VERSION


@dataclass
class DesktopRelease:
    version: str
    sha256: str
    file_name: str = "BeatSync.exe"
    notes: str = ""
    size_bytes: int = 0


def normalize_base_url(raw: str) -> str:
    s = (raw or "").strip().rstrip("/")
    if not s:
        return ""
    if s.startswith("wss://"):
        s = "https://" + s[6:]
    elif s.startswith("ws://"):
        s = "http://" + s[5:]
    if not (s.startswith("http://") or s.startswith("https://")):
        s = "https://" + s
    return s


def is_newer_version(remote: str, local: str) -> bool:
    a = (remote or "").strip()
    b = (local or "").strip()
    if not a or b == "dev":
        return False
    return (len(a) == len(b) and a > b) or (len(a) > len(b))


def _auth_headers(token: str) -> dict[str, str]:
    tok = (token or "").strip()
    return {"Authorization": f"Bearer {tok}"} if tok else {}


def check_desktop_update(
    server_url: str, token: str = ""
) -> Tuple[Optional[DesktopRelease], Optional[str]]:
    base = normalize_base_url(server_url)
    if not base:
        return None, "Configure a URL do servidor de atualizações."
    manifest_url = base if base.lower().endswith(".json") else f"{base}/beatsync-version.json"
    try:
        resp = requests.get(manifest_url, headers=_auth_headers(token), timeout=12)
        if not resp.ok:
            return None, f"Servidor respondeu HTTP {resp.status_code}"
        data = resp.json()
        desk = data.get("desktop") or data.get("host") or {}
        ver = str(desk.get("version") or "").strip()
        sha = str(desk.get("sha256") or "").strip()
        fn = str(desk.get("file") or "BeatSync.exe").strip() or "BeatSync.exe"
        notes = str(desk.get("notes") or "").strip()
        sz = int(desk.get("size") or 0)
        if ver and sha and is_newer_version(ver, APP_VERSION):
            return DesktopRelease(version=ver, sha256=sha, file_name=fn, notes=notes, size_bytes=sz), None
        return None, None
    except Exception as exc:
        return None, str(exc)


def download_and_apply_desktop_update(
    server_url: str,
    token: str,
    release: DesktopRelease,
    on_progress: Optional[Callable[[int], None]] = None,
) -> Tuple[bool, str]:
    if not getattr(sys, "frozen", False):
        return False, "Atualização automática do .exe só é aplicada na versão compilada (BeatSync.exe)."

    base = normalize_base_url(server_url)
    base_dir = base.rsplit("/", 1)[0] if base.lower().endswith(".json") else base
    dl_url = release.file_name if release.file_name.startswith("http") else f"{base_dir}/{release.file_name}"

    exe_path = Path(sys.executable).resolve()
    tmp_path = exe_path.with_suffix(".exe.new")
    old_path = exe_path.with_suffix(".exe.old")

    try:
        dl_headers = {**_auth_headers(token), "Accept-Encoding": "identity"}
        with requests.get(dl_url, headers=dl_headers, stream=True, timeout=180) as resp:
            if not resp.ok:
                return False, f"Falha ao baixar atualização (HTTP {resp.status_code})"
            total = int(resp.headers.get("Content-Length") or 0) or int(release.size_bytes or 0)
            h = hashlib.sha256()
            got = 0
            last_pct = -1
            with open(tmp_path, "wb") as f:
                for chunk in resp.iter_content(chunk_size=65536):
                    if not chunk:
                        continue
                    f.write(chunk)
                    h.update(chunk)
                    got += len(chunk)
                    if on_progress is not None:
                        if total > 0:
                            pct = min(100, int((got * 100) / total))
                        else:
                            pct = min(99, max(1, int((got * 100) / (25 * 1024 * 1024))))
                        if pct != last_pct:
                            last_pct = pct
                            on_progress(pct)
            if on_progress is not None:
                on_progress(100)

        if h.hexdigest().lower() != release.sha256.lower():
            tmp_path.unlink(missing_ok=True)
            return False, "SHA-256 não confere! Download corrompido ou alterado."

        # Windows permite renomear o .exe em execução para .old e colocar o novo no lugar
        try:
            old_path.unlink(missing_ok=True)
        except OSError:
            pass
        os.replace(exe_path, old_path) if False else os.rename(exe_path, old_path)
        try:
            os.rename(tmp_path, exe_path)
        except Exception as exc:
            try:
                os.rename(old_path, exe_path)
            except OSError:
                pass
            return False, f"Falha ao substituir executável: {exc}"

        subprocess.Popen([str(exe_path)], close_fds=True)
        return True, f"Atualizado para v{release.version}! Reiniciando BeatSync..."
    except Exception as exc:
        try:
            tmp_path.unlink(missing_ok=True)
        except OSError:
            pass
        return False, f"Erro na atualização: {exc}"
