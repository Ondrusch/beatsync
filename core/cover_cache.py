"""Cache em disco para miniaturas de capas com cantos arredondados anti-aliased."""

from __future__ import annotations

import hashlib
import tempfile
from pathlib import Path
from typing import Optional

from PIL import Image, ImageDraw

MAX_CACHE_FILES = 400


def round_corners(image: Image.Image, radius: int = 8) -> Image.Image:
    """Aplica cantos arredondados suaves (anti-aliased 2x) a uma imagem PIL."""
    img = image.convert("RGBA")
    w, h = img.size
    scale = 2
    mask = Image.new("L", (w * scale, h * scale), 0)
    draw = ImageDraw.Draw(mask)
    draw.rounded_rectangle(
        (0, 0, w * scale - 1, h * scale - 1),
        radius=radius * scale,
        fill=255,
    )
    mask = mask.resize((w, h), Image.Resampling.LANCZOS)
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out


class CoverDiskCache:
    """Armazena capas já redimensionadas e arredondadas em disco para carregamento instantâneo."""

    def __init__(self, cache_dir: Optional[Path] = None) -> None:
        self._dir = cache_dir or (Path(tempfile.gettempdir()) / "spotdl-gui-covers")
        try:
            self._dir.mkdir(parents=True, exist_ok=True)
        except OSError:
            pass

    def _path_for(self, url: str) -> Path:
        digest = hashlib.md5(url.encode("utf-8", errors="ignore")).hexdigest()
        return self._dir / f"{digest}.png"

    def get(self, url: str) -> Optional[Image.Image]:
        path = self._path_for(url)
        if not path.is_file():
            return None
        try:
            with Image.open(path) as img:
                return img.convert("RGBA")
        except OSError:
            try:
                path.unlink(missing_ok=True)
            except OSError:
                pass
            return None

    def put(self, url: str, image: Image.Image) -> None:
        path = self._path_for(url)
        try:
            self._dir.mkdir(parents=True, exist_ok=True)
            image.save(path, format="PNG", optimize=True)
            self._prune_if_needed()
        except OSError:
            pass

    def get_stats(self) -> tuple[int, float]:
        """Retorna (quantidade_de_arquivos, tamanho_total_em_mb)."""
        try:
            files = list(self._dir.glob("*.png"))
            total_mb = sum(p.stat().st_size for p in files if p.is_file()) / (1024 * 1024)
            return len(files), total_mb
        except OSError:
            return 0, 0.0

    def clear(self) -> int:
        """Remove todos os arquivos de cache em disco."""
        removed = 0
        try:
            for p in list(self._dir.glob("*.png")):
                try:
                    p.unlink()
                    removed += 1
                except OSError:
                    pass
        except OSError:
            pass
        return removed

    def _prune_if_needed(self) -> None:
        try:
            files = list(self._dir.glob("*.png"))
            if len(files) <= MAX_CACHE_FILES:
                return
            files.sort(key=lambda p: p.stat().st_mtime)
            for old in files[: len(files) - MAX_CACHE_FILES]:
                try:
                    old.unlink()
                except OSError:
                    pass
        except OSError:
            pass
