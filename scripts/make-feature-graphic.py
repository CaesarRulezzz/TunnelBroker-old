#!/usr/bin/env python3
"""Генерирует featureGraphic для F-Droid: 1024x500, ru и en.

Палитра совпадает с темой приложения (#3A5B92 primary, #D8E2FF контейнер).
Запуск: python3 scripts/make-feature-graphic.py
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "fastlane" / "metadata" / "android"

W, H = 1024, 500
BOLD = "/usr/share/fonts/TTF/DejaVuSans-Bold.ttf"
REGULAR = "/usr/share/fonts/TTF/DejaVuSans.ttf"

TOP = (44, 70, 117)
BOTTOM = (58, 91, 146)
ACCENT = (174, 198, 255)
MUTED = (216, 226, 255)

VARIANTS = {
    "ru-RU": ("TunnelBroker", "Ваш прокси — всегда на связи"),
    "en-US": ("TunnelBroker", "Your proxy stays reachable"),
}


def gradient(w: int, h: int) -> Image.Image:
    img = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(h - 1, 1)
        d.line(
            [(0, y), (w, y)],
            fill=tuple(round(a + (b - a) * t) for a, b in zip(TOP, BOTTOM)),
        )
    return img


def route_motif(img: Image.Image) -> None:
    """Две точки и линия между ними: основной и резервный путь."""
    d = ImageDraw.Draw(img, "RGBA")
    # Тонкая сетка точек справа — глубина фона.
    for gx in range(700, W, 46):
        for gy in range(40, H, 46):
            d.ellipse([gx, gy, gx + 3, gy + 3], fill=(255, 255, 255, 18))

    ax, ay = 760, 250
    bx, by = 930, 250
    d.line([(ax, ay), (bx, by)], fill=ACCENT + (110,), width=3)
    # Пунктирная дуга ниже — резервный маршрут.
    for i in range(0, 101, 8):
        t = i / 100
        px = ax + (bx - ax) * t
        py = ay + 62 * (4 * t * (1 - t))
        d.ellipse([px - 2, py - 2, px + 2, py + 2], fill=ACCENT + (90,))

    for cx, cy, r in ((ax, ay, 13), (bx, by, 13)):
        d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=ACCENT, width=3)
        d.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill=ACCENT)


def build(locale: str, title: str, tagline: str) -> Path:
    img = gradient(W, H)
    route_motif(img)
    d = ImageDraw.Draw(img)

    f_title = ImageFont.truetype(BOLD, 68)
    f_tag = ImageFont.truetype(REGULAR, 30)

    d.text((72, 132), title, font=f_title, fill=(255, 255, 255))
    # Акцентная черта под заголовком, с воздухом до подзаголовка.
    d.rectangle([74, 232, 74 + 96, 237], fill=ACCENT)
    d.text((74, 268), tagline, font=f_tag, fill=MUTED)

    out = OUT / locale / "images" / "featureGraphic.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    img.save(out, "PNG", optimize=True)
    print(f"{out.relative_to(ROOT)}: {img.size[0]}x{img.size[1]}")
    return out


if __name__ == "__main__":
    for loc, (t, tag) in VARIANTS.items():
        build(loc, t, tag)
