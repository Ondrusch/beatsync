"""Funções utilitárias de formatação, estimativa, detecção de dependências e versões."""

from __future__ import annotations

import importlib.metadata
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path
from typing import Any, List, Optional

_LOWER_WORDS = {
    "a", "as", "o", "os", "e", "de", "da", "do", "das", "dos",
    "em", "na", "no", "nas", "nos", "com", "por", "para", "pra",
    "pro", "que", "se", "sem", "sob", "um", "uma", "the", "of",
    "in", "on", "at", "to", "for", "and", "or", "feat", "ft", "part",
}
_UPPER_ACRONYMS = {"DVD", "DJ", "MC", "LP", "EP", "HD", "4K", "MP3", "M4A", "FLAC", "USB", "PPA"}


def standardize_title(text: str, mode: str = "Modo Título") -> str:
    """Padroniza títulos de músicas/playlists em Modo Título (PT-BR), CAIXA ALTA ou Original."""
    raw = (text or "").strip()
    if not raw or mode == "Original":
        return raw
    if mode == "CAIXA ALTA":
        return raw.upper()

    # Modo Título inteligente (respeita preposições, siglas e capitaliza após separadores)
    tokens = re.split(r"(\s+|[-/|()\[\]])", raw)
    out: List[str] = []
    cap_next = True
    for tok in tokens:
        if not tok:
            continue
        if re.fullmatch(r"\s+", tok):
            out.append(tok)
            continue
        if re.fullmatch(r"[-/|(\[]", tok):
            out.append(tok)
            cap_next = True
            continue
        if re.fullmatch(r"[)\]]", tok):
            out.append(tok)
            continue
        upper = tok.upper()
        if upper in _UPPER_ACRONYMS:
            out.append(upper)
        elif not cap_next and tok.lower().rstrip(".") in _LOWER_WORDS:
            out.append(tok.lower())
        else:
            out.append(tok[0].upper() + tok[1:].lower() if len(tok) > 1 else tok.upper())
        cap_next = False
    return "".join(out)

from spotdl.types.song import Song
from spotdl.utils.deno import is_deno_installed
from spotdl.utils.ffmpeg import get_ffmpeg_path, is_ffmpeg_installed


def get_resource_path(relative_path: str) -> Path:
    """Retorna o caminho de um asset tanto em desenvolvimento quanto no PyInstaller."""
    if getattr(sys, "frozen", False) and hasattr(sys, "_MEIPASS"):
        return Path(sys._MEIPASS) / relative_path  # type: ignore[attr-defined]
    return Path(__file__).resolve().parent.parent / relative_path


def get_bundled_bin_dir() -> Optional[Path]:
    """Retorna a pasta bin/ embutida (se existir no build portátil)."""
    candidates = [get_resource_path("bin")]
    if getattr(sys, "frozen", False):
        exe_dir = Path(sys.executable).resolve().parent
        candidates.extend([exe_dir / "bin", exe_dir / "_internal" / "bin"])
    for cand in candidates:
        if cand.is_dir():
            return cand
    return None


def setup_bundled_bins() -> Optional[Path]:
    """Adiciona a pasta bin/ embutida (ffmpeg.exe, deno.exe) ao início do PATH."""
    bin_dir = get_bundled_bin_dir()
    if not bin_dir:
        return None
    bin_str = str(bin_dir)
    current_path = os.environ.get("PATH", "")
    parts = current_path.split(os.pathsep) if current_path else []
    if bin_str not in parts:
        os.environ["PATH"] = bin_str + (os.pathsep + current_path if current_path else "")
    return bin_dir


def format_duration(seconds: Optional[float]) -> str:
    if not seconds or seconds <= 0:
        return ""
    minutes, secs = divmod(int(seconds), 60)
    hours, minutes = divmod(minutes, 60)
    if hours:
        return f"{hours}:{minutes:02d}:{secs:02d}"
    return f"{minutes}:{secs:02d}"


def format_total_duration(seconds: float) -> str:
    total_secs = int(max(0, seconds))
    minutes, secs = divmod(total_secs, 60)
    hours, minutes = divmod(minutes, 60)
    if hours:
        return f"{hours}h {minutes:02d}min"
    if minutes:
        return f"{minutes}min {secs:02d}s"
    return f"{secs}s"


def format_eta(seconds: float) -> str:
    total_secs = int(max(1, seconds))
    minutes, secs = divmod(total_secs, 60)
    hours, minutes = divmod(minutes, 60)
    if hours:
        return f"~{hours}h {minutes:02d}min"
    if minutes:
        return f"~{minutes}min {secs:02d}s"
    return f"~{secs}s"


def estimate_bitrate_kbps(fmt: str, bitrate: str) -> float:
    fmt_lower = fmt.lower()
    if fmt_lower == "wav":
        return 1411.0
    if fmt_lower == "flac":
        return 900.0
    if bitrate and bitrate.lower().endswith("k"):
        try:
            return float(bitrate[:-1])
        except ValueError:
            pass
    if fmt_lower in ("m4a", "opus", "ogg"):
        return 160.0
    return 192.0


def estimate_songs_size_mb(songs: List[Song], fmt: str, bitrate: str) -> float:
    total_seconds = sum((s.duration or 210) for s in songs)
    kbps = estimate_bitrate_kbps(fmt, bitrate)
    audio_mb = (total_seconds * kbps) / (8.0 * 1024.0)
    return audio_mb + (len(songs) * 0.15)


def format_size_mb(size_mb: float) -> str:
    if size_mb >= 1024:
        return f"~{size_mb / 1024:.2f} GB"
    return f"~{size_mb:.0f} MB" if size_mb >= 10 else f"~{size_mb:.1f} MB"


def resolve_ffmpeg_executable() -> Optional[str]:
    """Retorna o caminho do executável FFmpeg (embutido, PATH ou ~/.spotdl)."""
    bin_dir = get_bundled_bin_dir()
    if bin_dir:
        for name in ("ffmpeg.exe", "ffmpeg"):
            cand = bin_dir / name
            if cand.is_file():
                return str(cand)
    which = shutil.which("ffmpeg")
    if which:
        return which
    try:
        path = get_ffmpeg_path()
        if path and Path(path).exists():
            return str(path)
    except Exception:
        pass
    return None


def check_ffmpeg_available() -> bool:
    if resolve_ffmpeg_executable() is not None:
        return True
    try:
        return is_ffmpeg_installed()
    except Exception:
        return False


def check_deno_available() -> bool:
    bin_dir = get_bundled_bin_dir()
    if bin_dir:
        for name in ("deno.exe", "deno"):
            if (bin_dir / name).is_file():
                return True
    if shutil.which("deno") is not None:
        return True
    try:
        return is_deno_installed()
    except Exception:
        return False


def decode_drop_path(raw: Any) -> str:
    if isinstance(raw, bytes):
        for encoding in ("utf-8", "mbcs", "latin-1"):
            try:
                return raw.decode(encoding)
            except (UnicodeDecodeError, LookupError):
                continue
    return str(raw)


def get_package_version(package_name: str) -> str:
    try:
        return importlib.metadata.version(package_name)
    except importlib.metadata.PackageNotFoundError:
        return "desconhecida"


def open_url_safe(url: str) -> None:
    """Abre uma URL no navegador em thread separada para evitar reentrância no loop Win32/Tkinter."""
    import threading
    import webbrowser

    def _run() -> None:
        try:
            webbrowser.open(url)
        except Exception:
            pass

    threading.Thread(target=_run, daemon=True).start()


def open_file_default(path: Path) -> None:
    """Abre um arquivo no player/programa padrão em thread separada (seguro para Tk/Windows)."""
    import threading

    def _run() -> None:
        try:
            if hasattr(os, "startfile"):
                os.startfile(str(path))  # type: ignore[attr-defined]
            elif sys.platform == "darwin":
                subprocess.Popen(["open", str(path)])
            else:
                subprocess.Popen(["xdg-open", str(path)])
        except Exception:
            pass

    threading.Thread(target=_run, daemon=True).start()


def reveal_in_explorer(path: Path) -> None:
    """Abre o gerenciador de arquivos destacando o arquivo sem bloquear a UI."""
    try:
        if sys.platform == "win32":
            subprocess.Popen(["explorer", f"/select,{path}"])
        elif sys.platform == "darwin":
            subprocess.Popen(["open", "-R", str(path)])
        else:
            subprocess.Popen(["xdg-open", str(path.parent)])
    except Exception:
        pass


def play_completion_sound() -> None:
    """Toca um som discreto de notificação ao concluir o download."""
    if sys.platform == "win32":
        try:
            import winsound

            winsound.MessageBeep(winsound.MB_ICONASTERISK)
        except Exception:
            pass
