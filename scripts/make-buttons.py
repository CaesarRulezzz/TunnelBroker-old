#!/usr/bin/env python3
"""Собирает пару кнопок для README в стиле «Get it on …».

Геометрия 270x80, скругление 10, чёрный фон — как у официальных кнопок
магазинов. Иконка Obtainium взята из официальной кнопки проекта Obtainium
(ImranR98/Obtainium, assets/graphics), поэтому остаётся фирменной.

Запуск: python3 scripts/make-buttons.py
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "docs" / "badges"
REFERENCE = ROOT / ".cache" / "btns" / "get-it-on-obtainium.svg"

W, H = 270, 80

# Официальный mark GitHub, viewBox 16x16.
GITHUB_MARK = (
    "M8 0C3.58 0 0 3.58 0 8c0 3.54 2.29 6.53 5.47 7.59.4.07.55-.17.55-.38 "
    "0-.19-.01-.82-.01-1.49-2.01.37-2.53-.49-2.69-.94-.09-.23-.48-.94-.82-1.13"
    "-.28-.15-.68-.52-.01-.53.63-.01 1.08.58 1.23.82.72 1.21 1.87.87 2.33.66"
    ".07-.52.28-.87.51-1.07-1.78-.2-3.64-.89-3.64-3.95 0-.87.31-1.59.82-2.15"
    "-.08-.2-.36-1.02.08-2.12 0 0 .67-.21 2.2.82.64-.18 1.32-.27 2-.27.68 0 "
    "1.36.09 2 .27 1.53-1.04 2.2-.82 2.2-.82.44 1.1.16 1.92.08 2.12.51.56.82 "
    "1.27.82 2.15 0 3.07-1.87 3.75-3.65 3.95.29.25.54.73.54 1.48 0 1.07-.01 "
    "1.93-.01 2.2 0 .21.15.46.55.38A8.01 8.01 0 0016 8c0-4.42-3.58-8-8-8z"
)

FONT = "Century Gothic, Futura, Montserrat, 'Segoe UI', Helvetica, Arial, sans-serif"


def obtainium_icon() -> str:
    """Фирменная иконка Obtainium из официальной кнопки проекта."""
    if not REFERENCE.exists():
        raise SystemExit(
            f"Нет {REFERENCE}. Скачайте кнопку Obtainium:\n"
            "  curl -sSL -o .cache/btns/get-it-on-obtainium.svg \\\n"
            "    https://raw.githubusercontent.com/ImranR98/Obtainium/main/"
            "assets/graphics/badge_obtainium.png"
        )
    s = REFERENCE.read_text(encoding="utf-8")
    i = s.find('<g transform="translate(17.84')
    j = s.find("</g>", i)
    return s[i : j + 4]


def github_icon() -> str:
    """Octocat в круге, как на официальных кнопках GitHub."""
    return (
        '<g transform="translate(20 18)">'
        '<circle cx="22" cy="22" r="22" fill="#fff"/>'
        f'<g transform="translate(9 9) scale(1.625)"><path d="{GITHUB_MARK}" fill="#000"/></g>'
        "</g>"
    )


def badge(path: Path, small: str, big: str, icon: str, defs: str = "") -> None:
    svg = f"""<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}"
     viewBox="0 0 {W} {H}" role="img" aria-label="{small} {big}">
  <title>{small} {big}</title>
{defs}  <rect width="{W}" height="{H}" rx="10" fill="#000"/>
{icon}
  <text x="82" y="30" fill="#fff" font-family="{FONT}" font-size="13"
        letter-spacing="1.6">{small}</text>
  <text x="82" y="62" fill="#fff" font-family="{FONT}" font-size="32">{big}</text>
</svg>
"""
    path.write_text(svg, encoding="utf-8")
    print(f"{path.relative_to(ROOT)}")


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)

    obt_defs = re.search(r"<defs>.*?</defs>", REFERENCE.read_text(encoding="utf-8"), re.S)
    defs = (obt_defs.group(0) + "\n") if obt_defs else ""

    # GitHub — для обоих языков подпись одинаковая, различается только верхняя строка.
    for loc, small in (("ru", "СКАЧАТЬ С"), ("en", "DOWNLOAD FROM")):
        badge(OUT / f"github-{loc}.svg", small, "GitHub", github_icon())

    # Obtainium — фирменная иконка и градиент из официальной кнопки.
    icon = obtainium_icon()
    for loc, small in (("ru", "ДОБАВИТЬ В"), ("en", "GET IT ON")):
        badge(OUT / f"obtainium-{loc}.svg", small, "Obtainium", icon, defs)
