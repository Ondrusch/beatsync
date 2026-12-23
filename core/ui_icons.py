"""Gerador de ícones vetoriais limpos (HiDPI 4x supersampled) para CustomTkinter.

Substitui emojis por ícones minimalistas nítidos (estilo Lucide/Feather),
com suporte automático a modo Claro e Escuro via ctk.CTkImage.
"""

from __future__ import annotations

from typing import Dict, Tuple

import customtkinter as ctk
from PIL import Image, ImageDraw

_CACHE: Dict[Tuple[str, int, str, str], ctk.CTkImage] = {}


def _draw_icon(name: str, color: str, size: int) -> Image.Image:
    scale = 4
    s = size * scale
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    w = max(2, int(round(s * 0.085)))

    def p(x: float, y: float) -> Tuple[float, float]:
        return (x * s, y * s)

    if name == "download":
        d.line([p(0.5, 0.16), p(0.5, 0.66)], fill=color, width=w)
        d.line([p(0.30, 0.48), p(0.50, 0.68), p(0.70, 0.48)], fill=color, width=w, joint="curve")
        d.line([p(0.18, 0.72), p(0.18, 0.84), p(0.82, 0.84), p(0.82, 0.72)], fill=color, width=w, joint="curve")
    elif name == "queue":
        for y in (0.28, 0.50, 0.72):
            d.line([p(0.18, y), p(0.82, y)], fill=color, width=w)
    elif name == "tools":
        d.ellipse([p(0.24, 0.24), p(0.76, 0.76)], outline=color, width=w)
        d.line([p(0.35, 0.65), p(0.65, 0.35)], fill=color, width=w)
        d.ellipse([p(0.43, 0.43), p(0.57, 0.57)], fill=color)
    elif name == "history":
        d.arc([p(0.18, 0.18), p(0.82, 0.82)], start=30, end=330, fill=color, width=w)
        d.line([p(0.50, 0.32), p(0.50, 0.52), p(0.66, 0.60)], fill=color, width=w, joint="curve")
    elif name == "settings":
        d.ellipse([p(0.26, 0.26), p(0.74, 0.74)], outline=color, width=w)
        d.ellipse([p(0.41, 0.41), p(0.59, 0.59)], outline=color, width=w)
        for dx, dy in ((0, -0.34), (0, 0.34), (-0.34, 0), (0.34, 0)):
            d.line([p(0.5 + dx * 0.72, 0.5 + dy * 0.72), p(0.5 + dx, 0.5 + dy)], fill=color, width=w)
    elif name == "globe":
        d.ellipse([p(0.16, 0.16), p(0.84, 0.84)], outline=color, width=w)
        d.ellipse([p(0.34, 0.16), p(0.66, 0.84)], outline=color, width=max(2, w - 1))
        d.line([p(0.18, 0.50), p(0.82, 0.50)], fill=color, width=max(2, w - 1))
    elif name == "bolt":
        d.polygon([p(0.55, 0.12), p(0.22, 0.54), p(0.48, 0.54), p(0.42, 0.88), p(0.78, 0.44), p(0.52, 0.44)], fill=color)
    elif name == "file":
        d.polygon([p(0.24, 0.14), p(0.60, 0.14), p(0.78, 0.32), p(0.78, 0.86), p(0.24, 0.86)], outline=color, width=w)
        d.line([p(0.36, 0.52), p(0.66, 0.52)], fill=color, width=max(2, w - 1))
        d.line([p(0.36, 0.68), p(0.66, 0.68)], fill=color, width=max(2, w - 1))
    elif name == "music":
        d.line([p(0.38, 0.74), p(0.38, 0.26), p(0.78, 0.18), p(0.78, 0.66)], fill=color, width=w, joint="curve")
        d.ellipse([p(0.22, 0.64), p(0.42, 0.84)], fill=color)
        d.ellipse([p(0.62, 0.56), p(0.82, 0.76)], fill=color)
    elif name == "star":
        d.polygon(
            [
                p(0.50, 0.12), p(0.61, 0.37), p(0.88, 0.40), p(0.67, 0.58),
                p(0.73, 0.86), p(0.50, 0.72), p(0.27, 0.86), p(0.33, 0.58),
                p(0.12, 0.40), p(0.39, 0.37),
            ],
            outline=color,
            width=w,
        )
    elif name == "star_filled":
        d.polygon(
            [
                p(0.50, 0.12), p(0.61, 0.37), p(0.88, 0.40), p(0.67, 0.58),
                p(0.73, 0.86), p(0.50, 0.72), p(0.27, 0.86), p(0.33, 0.58),
                p(0.12, 0.40), p(0.39, 0.37),
            ],
            fill=color,
        )
    elif name == "upload":
        d.line([p(0.5, 0.66), p(0.5, 0.18)], fill=color, width=w)
        d.line([p(0.30, 0.36), p(0.50, 0.16), p(0.70, 0.36)], fill=color, width=w, joint="curve")
        d.line([p(0.18, 0.72), p(0.18, 0.84), p(0.82, 0.84), p(0.82, 0.72)], fill=color, width=w, joint="curve")
    elif name == "copy":
        d.rectangle([p(0.32, 0.32), p(0.82, 0.82)], outline=color, width=w)
        d.line([p(0.66, 0.32), p(0.66, 0.18), p(0.18, 0.18), p(0.18, 0.66), p(0.32, 0.66)], fill=color, width=w)
    elif name == "trash":
        d.line([p(0.18, 0.28), p(0.82, 0.28)], fill=color, width=w)
        d.rectangle([p(0.26, 0.28), p(0.74, 0.84)], outline=color, width=w)
        d.line([p(0.38, 0.16), p(0.62, 0.16)], fill=color, width=w)
    elif name == "refresh":
        d.arc([p(0.18, 0.18), p(0.82, 0.82)], start=40, end=320, fill=color, width=w)
        d.polygon([p(0.72, 0.14), p(0.88, 0.32), p(0.66, 0.34)], fill=color)
    elif name == "heart":
        d.polygon([p(0.50, 0.82), p(0.16, 0.46), p(0.28, 0.22), p(0.50, 0.36), p(0.72, 0.22), p(0.84, 0.46)], fill=color)
    elif name == "wifi":
        d.arc([p(0.10, 0.20), p(0.90, 0.98)], start=225, end=315, fill=color, width=w)
        d.arc([p(0.24, 0.36), p(0.76, 0.88)], start=225, end=315, fill=color, width=w)
        d.ellipse([p(0.43, 0.68), p(0.57, 0.82)], fill=color)
    elif name == "search":
        d.ellipse([p(0.16, 0.16), p(0.66, 0.66)], outline=color, width=w)
        d.line([p(0.59, 0.59), p(0.84, 0.84)], fill=color, width=w)
    elif name == "ytmusic":
        d.ellipse([p(0.06, 0.06), p(0.94, 0.94)], fill="#FF0033")
        d.ellipse([p(0.22, 0.22), p(0.78, 0.78)], outline="#FFFFFF", width=max(2, w - 1))
        d.polygon([p(0.42, 0.34), p(0.68, 0.50), p(0.42, 0.66)], fill="#FFFFFF")
    elif name == "spotify":
        d.ellipse([p(0.06, 0.06), p(0.94, 0.94)], fill="#1DB954")
        d.arc([p(0.18, 0.26), p(0.82, 0.72)], start=210, end=330, fill="#000000", width=max(3, w))
        d.arc([p(0.24, 0.42), p(0.76, 0.82)], start=210, end=330, fill="#000000", width=max(2, w - 1))
        d.arc([p(0.30, 0.56), p(0.70, 0.90)], start=210, end=330, fill="#000000", width=max(2, w - 1))
    elif name == "deezer":
        d.ellipse([p(0.06, 0.06), p(0.94, 0.94)], fill="#A238FF")
        bw = max(3, w)
        d.line([p(0.30, 0.70), p(0.30, 0.48)], fill="#FFFFFF", width=bw)
        d.line([p(0.50, 0.70), p(0.50, 0.28)], fill="#FFFFFF", width=bw)
        d.line([p(0.70, 0.70), p(0.70, 0.38)], fill="#FFFFFF", width=bw)
    else:
        d.ellipse([p(0.24, 0.24), p(0.76, 0.76)], fill=color)

    return img.resize((size, size), Image.Resampling.LANCZOS)


def ui_icon(
    name: str,
    size: int = 16,
    light_color: str = "#16181D",
    dark_color: str = "#F5F5F7",
) -> ctk.CTkImage:
    key = (name, size, light_color, dark_color)
    cached = _CACHE.get(key)
    if cached is not None:
        return cached
    img = ctk.CTkImage(
        light_image=_draw_icon(name, light_color, size),
        dark_image=_draw_icon(name, dark_color, size),
        size=(size, size),
    )
    _CACHE[key] = img
    return img
