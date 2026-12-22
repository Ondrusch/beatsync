"""Gera o ícone personalizado assets/app.ico do spotDL GUI."""

from __future__ import annotations

from pathlib import Path
from PIL import Image, ImageDraw


def generate_app_icon(output_path: Path) -> Path:
    size = 256
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    # Círculo principal verde Spotify
    pad = 12
    draw.ellipse((pad, pad, size - pad, size - pad), fill=(29, 185, 84, 255))

    # Anel interno sutil
    draw.ellipse((pad + 10, pad + 10, size - pad - 10, size - pad - 10), outline=(30, 215, 96, 255), width=4)

    # Seta de download estilizada em branco
    white = (255, 255, 255, 255)
    # Haste vertical
    draw.rounded_rectangle((110, 56, 146, 146), radius=12, fill=white)
    # Ponta da seta
    draw.polygon([(74, 128), (182, 128), (128, 184)], fill=white)
    # Barra base
    draw.rounded_rectangle((72, 192, 184, 210), radius=9, fill=white)

    output_path.parent.mkdir(parents=True, exist_ok=True)
    img.save(
        str(output_path),
        format="ICO",
        sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
    )
    return output_path


if __name__ == "__main__":
    target = Path(__file__).resolve().parent.parent / "assets" / "app.ico"
    generate_app_icon(target)
    print(f"Ícone gerado em: {target}")
