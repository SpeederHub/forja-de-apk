#!/usr/bin/env python3
"""Gera os ícones PNG do launcher (app e runtime) em todas as densidades.

Os PNGs não vão para o repositório; o build chama este script se faltarem.
Requer Pillow (pip install pillow).
"""
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
VIOLET = (91, 61, 245, 255)
TURQUOISE = (0, 184, 169, 255)
AMBER = (255, 176, 32, 255)
WHITE = (255, 255, 255, 255)


def icon(size: int) -> Image.Image:
    scale = 4
    s = size * scale
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, s - 1, s - 1], radius=int(s * 0.22), fill=VIOLET)
    # chama da forja: círculo âmbar com núcleo turquesa
    d.ellipse([s * 0.30, s * 0.16, s * 0.70, s * 0.56], fill=AMBER)
    d.ellipse([s * 0.41, s * 0.27, s * 0.59, s * 0.45], fill=TURQUOISE)
    # bigorna simplificada
    d.polygon([(s * 0.20, s * 0.62), (s * 0.80, s * 0.62),
               (s * 0.62, s * 0.74), (s * 0.38, s * 0.74)], fill=WHITE)
    d.rectangle([s * 0.42, s * 0.74, s * 0.58, s * 0.84], fill=WHITE)
    return img.resize((size, size), Image.LANCZOS)


def main() -> None:
    # Ícone da Forja: logo oficial em logo/forja-logo.png (bigorna + martelo
    # + faísca, gerada a pedido do dono em 2026-12-28). O runtime mantém o
    # ícone desenhado: app gerado usa o ícone do próprio projeto.
    logo_path = ROOT / "logo" / "forja-logo.png"
    logo = Image.open(logo_path).convert("RGB") if logo_path.exists() else None
    for module in ("app", "runtime"):
        for density, size in DENSITIES.items():
            target = ROOT / module / "res" / f"mipmap-{density}" / "ic_launcher.png"
            target.parent.mkdir(parents=True, exist_ok=True)
            if module == "app" and logo is not None:
                logo.resize((size, size), Image.LANCZOS).save(target)
            else:
                icon(size).save(target)
            print(target.relative_to(ROOT), size)


if __name__ == "__main__":
    main()
