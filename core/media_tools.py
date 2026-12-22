"""Ferramentas de mídia e Pioneer Pro: detecção de arquivos existentes, normalização de volume,
otimização de capa 500x500 baseline JPEG e exportação ordenada para pendrive FAT32."""

from __future__ import annotations

import ctypes
import io
import os
import shutil
import subprocess
import sys
import tempfile
import threading
import time
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional, Tuple

from PIL import Image
from spotdl.types.song import Song
from spotdl.utils.formatter import create_file_name

from core.utils import resolve_ffmpeg_executable


def get_expected_song_path(
    song: Song,
    output_template: str,
    file_format: str,
    restrict: Optional[str] = None,
) -> Optional[Path]:
    """Calcula o caminho esperado do arquivo de saída para uma faixa."""
    try:
        return create_file_name(
            song=song,
            template=output_template,
            file_extension=file_format,
            restrict=restrict,
        )
    except Exception:
        return None


def find_existing_song_file(
    song: Song,
    output_template: str,
    file_format: str,
    restrict: Optional[str] = None,
) -> Optional[Path]:
    """Retorna o Path se a faixa já existir no disco com o template atual."""
    expected = get_expected_song_path(song, output_template, file_format, restrict)
    if expected and expected.is_file():
        return expected
    return None


def optimize_cover_for_pioneer(audio_path: Path, max_size: int = 500) -> bool:
    """Re-encoda a capa embutida como Baseline JPEG <= 500x500 para máxima compatibilidade com Pioneer."""
    if not audio_path.is_file():
        return False

    suffix = audio_path.suffix.lower()

    def _to_baseline_jpeg(raw_bytes: bytes) -> Optional[bytes]:
        try:
            img = Image.open(io.BytesIO(raw_bytes)).convert("RGB")
            img.thumbnail((max_size, max_size), Image.Resampling.LANCZOS)
            out = io.BytesIO()
            img.save(out, format="JPEG", quality=85, optimize=True, progressive=False)
            return out.getvalue()
        except Exception:
            return None

    try:
        if suffix == ".mp3":
            from mutagen.id3 import APIC, ID3

            tags = ID3(str(audio_path))
            apics = tags.getall("APIC")
            if not apics:
                return False
            changed = False
            new_apics = []
            for apic in apics:
                jpeg_bytes = _to_baseline_jpeg(apic.data)
                if jpeg_bytes:
                    new_apics.append(
                        APIC(
                            encoding=apic.encoding,
                            mime="image/jpeg",
                            type=apic.type,
                            desc=apic.desc,
                            data=jpeg_bytes,
                        )
                    )
                    changed = True
                else:
                    new_apics.append(apic)
            if changed:
                tags.delall("APIC")
                for apic in new_apics:
                    tags.add(apic)
                tags.save(str(audio_path), v2_version=3)
            return changed

        if suffix in (".m4a", ".mp4"):
            from mutagen.mp4 import MP4, MP4Cover

            mp4 = MP4(str(audio_path))
            covers = mp4.tags.get("covr") if mp4.tags else None
            if not covers:
                return False
            jpeg_bytes = _to_baseline_jpeg(bytes(covers[0]))
            if not jpeg_bytes:
                return False
            mp4.tags["covr"] = [MP4Cover(jpeg_bytes, imageformat=MP4Cover.FORMAT_JPEG)]
            mp4.save()
            return True

        if suffix == ".flac":
            from mutagen.flac import FLAC, Picture

            flac = FLAC(str(audio_path))
            if not flac.pictures:
                return False
            pic = flac.pictures[0]
            jpeg_bytes = _to_baseline_jpeg(pic.data)
            if not jpeg_bytes:
                return False
            new_pic = Picture()
            new_pic.type = pic.type
            new_pic.mime = "image/jpeg"
            new_pic.desc = pic.desc
            new_pic.data = jpeg_bytes
            flac.clear_pictures()
            flac.add_picture(new_pic)
            flac.save()
            return True
    except Exception:
        return False
    return False


def normalize_audio_volume(
    audio_path: Path,
    target_lufs: float = -14.0,
    bitrate: Optional[str] = None,
) -> bool:
    """Normaliza o volume da faixa para o alvo LUFS usando FFmpeg loudnorm, preservando metadados e capa."""
    if not audio_path.is_file():
        return False
    ffmpeg = resolve_ffmpeg_executable()
    if not ffmpeg:
        return False

    suffix = audio_path.suffix.lower()
    codec_args: List[str] = []
    if suffix == ".mp3":
        br = bitrate if (bitrate and bitrate.lower().endswith("k")) else "192k"
        codec_args = ["-c:a", "libmp3lame", "-b:a", br, "-id3v2_version", "3"]
    elif suffix == ".m4a":
        br = bitrate if (bitrate and bitrate.lower().endswith("k")) else "192k"
        codec_args = ["-c:a", "aac", "-b:a", br]
    elif suffix == ".flac":
        codec_args = ["-c:a", "flac"]
    elif suffix == ".opus":
        codec_args = ["-c:a", "libopus", "-b:a", "160k"]
    elif suffix == ".ogg":
        codec_args = ["-c:a", "libvorbis", "-q:a", "5"]
    elif suffix == ".wav":
        codec_args = ["-c:a", "pcm_s16le"]

    fd, tmp_str = tempfile.mkstemp(dir=str(audio_path.parent), prefix=".norm_", suffix=suffix)
    os.close(fd)
    tmp_path = Path(tmp_str)

    cmd = [
        ffmpeg,
        "-y",
        "-hide_banner",
        "-loglevel", "error",
        "-i", str(audio_path),
        "-map", "0:a:0",
        "-map", "0:v?",
        "-af", f"loudnorm=I={target_lufs}:TP=-1.5:LRA=11",
        *codec_args,
        "-c:v", "copy",
        "-map_metadata", "0",
        str(tmp_path),
    ]

    creationflags = subprocess.CREATE_NO_WINDOW if sys.platform == "win32" else 0
    try:
        res = subprocess.run(cmd, capture_output=True, text=True, creationflags=creationflags, timeout=180)
        if res.returncode == 0 and tmp_path.is_file() and tmp_path.stat().st_size > 0:
            os.replace(tmp_path, audio_path)
            return True
    except Exception:
        pass
    finally:
        if tmp_path.exists():
            try:
                tmp_path.unlink()
            except OSError:
                pass
    return False


def list_removable_drives() -> List[Dict[str, Any]]:
    """Lista pendrives/drives removíveis conectados no Windows com rótulo e espaço livre."""
    drives: List[Dict[str, Any]] = []
    if sys.platform != "win32":
        return drives
    try:
        kernel32 = ctypes.windll.kernel32
        bitmask = kernel32.GetLogicalDrives()
        for idx in range(26):
            if not (bitmask & (1 << idx)):
                continue
            letter = f"{chr(65 + idx)}:\\"
            drive_type = kernel32.GetDriveTypeW(letter)
            # 2 = DRIVE_REMOVABLE
            if drive_type != 2:
                continue
            vol_buf = ctypes.create_unicode_buffer(261)
            fs_buf = ctypes.create_unicode_buffer(261)
            ok = kernel32.GetVolumeInformationW(
                letter, vol_buf, 261, None, None, None, fs_buf, 261
            )
            label = vol_buf.value.strip() if ok and vol_buf.value.strip() else "Pendrive"
            fs_name = fs_buf.value.strip() if ok else ""
            try:
                usage = shutil.disk_usage(letter)
                free_mb = usage.free / (1024 * 1024)
                total_mb = usage.total / (1024 * 1024)
            except OSError:
                continue
            drives.append(
                {
                    "root": letter,
                    "label": label,
                    "fs": fs_name,
                    "free_mb": free_mb,
                    "total_mb": total_mb,
                }
            )
    except Exception:
        pass
    return drives


def export_to_usb_pioneer(
    source_files: List[Path],
    dest_dir: Path,
    create_m3u: bool = True,
    clean_dest: bool = False,
    playlist_name: str = "playlist",
    progress_cb: Optional[Callable[[int, int, str], None]] = None,
    cancel_event: Optional[threading.Event] = None,
) -> Tuple[int, int]:
    """Copia arquivos em ordem estrita para pendrive FAT32 com timestamps sequenciais + .m3u opcional."""
    dest_dir.mkdir(parents=True, exist_ok=True)

    if clean_dest:
        audio_exts = {".mp3", ".m4a", ".flac", ".ogg", ".opus", ".wav", ".m3u"}
        for existing in list(dest_dir.iterdir()):
            if existing.is_file() and existing.suffix.lower() in audio_exts:
                try:
                    existing.unlink()
                except OSError:
                    pass

    copied = 0
    failed = 0
    m3u_entries: List[str] = ["#EXTM3U"]
    base_time = time.time()
    total = len(source_files)

    for idx, src in enumerate(source_files, 1):
        if cancel_event and cancel_event.is_set():
            break
        if not src.is_file():
            failed += 1
            continue
        dst = dest_dir / src.name
        try:
            # Remove destino existente para forçar nova entrada sequencial na tabela FAT32
            if dst.exists():
                dst.unlink()
            shutil.copy2(str(src), str(dst))
            file_ts = base_time + (idx * 2)
            try:
                os.utime(str(dst), (file_ts, file_ts))
            except OSError:
                pass
            copied += 1
            m3u_entries.append(src.name)
            if progress_cb:
                progress_cb(idx, total, src.name)
        except OSError:
            failed += 1

    if create_m3u and len(m3u_entries) > 1:
        safe_name = "".join(c for c in playlist_name if c.isalnum() or c in " _-").strip() or "playlist"
        m3u_path = dest_dir / f"{safe_name}.m3u"
        try:
            m3u_path.write_text("\n".join(m3u_entries) + "\n", encoding="utf-8")
        except OSError:
            pass

    return copied, failed


def fix_folder_metadata(
    folder: Path,
    optimize_pioneer_cover: bool = True,
    progress_cb: Optional[Callable[[int, int, str], None]] = None,
    cancel_event: Optional[threading.Event] = None,
) -> Tuple[int, int]:
    """Busca metadados e capas oficiais do Spotify para arquivos de áudio existentes em uma pasta."""
    import re
    from spotdl.utils.metadata import embed_metadata
    from spotdl.utils.search import get_simple_songs

    audio_exts = {".mp3", ".m4a", ".flac", ".ogg", ".opus"}
    files = sorted(
        [p for p in folder.iterdir() if p.is_file() and p.suffix.lower() in audio_exts],
        key=lambda p: p.name.lower(),
    )
    total = len(files)
    fixed = 0
    failed = 0

    for idx, audio_path in enumerate(files, 1):
        if cancel_event and cancel_event.is_set():
            break
        clean_query = re.sub(r"^\s*\d{1,3}\s*[\.\-_]\s*", "", audio_path.stem).strip()
        if progress_cb:
            progress_cb(idx, total, audio_path.name)
        try:
            songs = get_simple_songs([clean_query])
            if not songs:
                failed += 1
                continue
            embed_metadata(output_file=audio_path, song=songs[0], skip_album_art=False)
            if optimize_pioneer_cover:
                optimize_cover_for_pioneer(audio_path, max_size=500)
            fixed += 1
        except Exception:
            failed += 1

    return fixed, failed
