"""Superconductor textures: a plain full block, built to be stacked by the thousand.

    python tools/gen_superconductor.py            write the textures (+ .mcmeta)
    python tools/gen_superconductor.py --preview  also write build/superconductor_preview.png

The block is two layers of six faces (12 quads, all culled against neighbours):
  * body  - superconductor_side / superconductor_end: lit by the world like any block.
            Light frame and corner bolts, dark panel, three coil windings (sides) or a pole ring (ends).
  * field - superconductor_field_side / superconductor_field_end: transparent except the glowing parts, drawn
            full bright through NeoForge's per-face light (neoforge_data in the model). Animated by the texture
            itself (.mcmeta), so the electromagnetic shimmer costs the same for one block or ten thousand:
            Minecraft animates the sprite once, not each block.
            Sides: field lines running between the windings, flowing along the block and continuing seamlessly
            into the next one; a pulsing inner frame. Ends: a ring pulse radiating from the pole.
"""
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
TEX = ROOT / "src/main/resources/assets/aeronautics_ik/textures/block"
N = 32           # texture size
FRAMES = 32      # animation frames (one pixel of flow per frame)
FRAMETIME = 1    # ticks per frame

FRAME_HI = (176, 236, 238)
FRAME_MID = (120, 178, 182)
FRAME_LO = (62, 98, 104)
PANEL = (18, 34, 38)
PANEL_HI = (28, 50, 55)
WIND = (52, 84, 90)
WIND_HI = (88, 132, 138)
WIND_LO = (30, 52, 57)
BOLT = (40, 64, 70)
CYAN = np.array((64, 216, 255), float)
WHITE = np.array((235, 255, 255), float)

WIND_ROWS = [(7, 11), (14, 18), (21, 25)]   # coil windings on the sides (y0, y1), inside the panel
FIELD_ROWS = [12, 19]                        # glowing field lines in the gaps between windings


def rgba(c, a=255):
    return (*c, a)


def frame(img):
    """Light bevelled frame round the edge, bolts in the corners, dark panel inside."""
    px = img.load()
    rng = np.random.default_rng(7)
    for y in range(N):
        for x in range(N):
            edge = min(x, y, N - 1 - x, N - 1 - y)
            if edge == 0:
                c = FRAME_LO
            elif edge == 1:
                c = FRAME_HI if (x == 1 or y == 1) else FRAME_MID   # lit from the top left
            elif edge == 2:
                c = FRAME_MID
            elif edge == 3:
                c = FRAME_LO
            else:
                n = rng.integers(-3, 4)
                c = tuple(int(np.clip(v + n, 0, 255)) for v in PANEL)
            px[x, y] = rgba(c)
    for cx, cy in ((5, 5), (N - 6, 5), (5, N - 6), (N - 6, N - 6)):
        for dy in range(-1, 2):
            for dx in range(-1, 2):
                px[cx + dx, cy + dy] = rgba(BOLT if (dx or dy) else FRAME_MID)


def side():
    img = Image.new("RGBA", (N, N))
    frame(img)
    px = img.load()
    for y0, y1 in WIND_ROWS:
        for y in range(y0, y1):
            for x in range(6, N - 6):
                c = WIND_HI if y == y0 else WIND_LO if y == y1 - 1 else WIND
                if (x - 6) % 4 == 3:   # turns of the winding
                    c = tuple(max(0, v - 14) for v in c)
                px[x, y] = rgba(c)
    # Grooves the field lines run in.
    for y in FIELD_ROWS:
        for x in range(4, N - 4):
            px[x, y] = rgba(PANEL_HI)
    return img


def end():
    img = Image.new("RGBA", (N, N))
    frame(img)
    px = img.load()
    c = (N - 1) / 2
    for y in range(4, N - 4):
        for x in range(4, N - 4):
            r = math.hypot(x - c, y - c)
            if 9.5 <= r < 12:
                px[x, y] = rgba(WIND_HI if r < 10.5 else WIND)
            elif 4 <= r < 6:
                px[x, y] = rgba(WIND)
            elif r < 4:
                px[x, y] = rgba(WIND_LO)
            elif 6 <= r < 7:
                px[x, y] = rgba(PANEL_HI)
    return img


def glow(px, x, y, k):
    """A glowing pixel: cyan at k=0 to near white at k=1."""
    col = CYAN + (WHITE - CYAN) * max(0.0, min(1.0, k))
    px[x, y] = (int(col[0]), int(col[1]), int(col[2]), 255)


def inner_frame(px, f):
    pulse = 0.5 + 0.5 * math.sin(2 * math.pi * f / FRAMES)
    for i in range(4, N - 4):
        for x, y in ((i, 3), (i, N - 4), (3, i), (N - 4, i)):
            glow(px, x, y, 0.15 + 0.35 * pulse)


def field_side():
    sheet = Image.new("RGBA", (N, N * FRAMES), (0, 0, 0, 0))
    for f in range(FRAMES):
        img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        px = img.load()
        inner_frame(px, f)
        for row, y in enumerate(FIELD_ROWS):
            # Streaks repeating every N pixels, so they flow on into the next block seamlessly.
            for x in range(4, N - 4):
                for head, length in ((0, 9), (16, 5)):
                    d = (x - f - head - row * 11) % N   # distance behind the streak's head
                    if d < length:
                        glow(px, x, y, 1.0 - d / length)
        sheet.paste(img, (0, f * N))
    return sheet


def field_end():
    sheet = Image.new("RGBA", (N, N * FRAMES), (0, 0, 0, 0))
    c = (N - 1) / 2
    for f in range(FRAMES):
        img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        px = img.load()
        inner_frame(px, f)
        ring = 2 + 10.5 * f / FRAMES    # a ring growing from the pole to the frame
        for y in range(4, N - 4):
            for x in range(4, N - 4):
                r = math.hypot(x - c, y - c)
                if abs(r - ring) < 0.75:
                    glow(px, x, y, 1.0 - f / FRAMES)
                elif r < 1.6:
                    glow(px, x, y, 0.9)   # the pole itself
        sheet.paste(img, (0, f * N))
    return sheet


def write(name, img, animated=False):
    img.save(TEX / f"{name}.png")
    meta = TEX / f"{name}.png.mcmeta"
    if animated:
        meta.write_text(json.dumps({"animation": {"frametime": FRAMETIME, "interpolate": False}}, indent=2) + "\n")
    print(f"[superconductor] {name}.png {img.size[0]}x{img.size[1]}")


def preview(textures, out):
    """A wall of 4 x 3 blocks (sides), one end face and the frames of the field animation, side by side."""
    s, e, fs, fe = textures
    scale = 6
    wall = Image.new("RGBA", (N * 4, N * 3))
    for by in range(3):
        for bx in range(4):
            wall.alpha_composite(s, (bx * N, by * N))
            wall.alpha_composite(fs.crop((0, 0, N, N)), (bx * N, by * N))
    end_img = e.copy()
    end_img.alpha_composite(fe.crop((0, 8 * N, N, 9 * N)))
    strip = Image.new("RGBA", (N * 8, N), (20, 20, 24, 255))
    for i in range(8):
        tile = s.copy()
        tile.alpha_composite(fs.crop((0, i * 4 * N, N, (i * 4 + 1) * N)))
        strip.paste(tile, (i * N, 0))
    canvas = Image.new("RGBA", ((N * 4 + N + 24) * scale, (N * 3 + N + 24) * scale), (24, 26, 30, 255))
    canvas.paste(wall.resize((N * 4 * scale, N * 3 * scale), Image.NEAREST), (0, 0))
    canvas.paste(end_img.resize((N * scale, N * scale), Image.NEAREST), ((N * 4 + 24) * scale, 0))
    canvas.paste(strip.resize((N * 8 * scale // 2, N * scale // 2), Image.NEAREST), (0, (N * 3 + 24) * scale))
    canvas.save(out)
    print(f"[superconductor] preview -> {out}")


def main():
    s, e, fs, fe = side(), end(), field_side(), field_end()
    write("superconductor_side", s)
    write("superconductor_end", e)
    write("superconductor_field_side", fs, animated=True)
    write("superconductor_field_end", fe, animated=True)
    if "--preview" in sys.argv:
        out = ROOT / "build" / "superconductor_preview.png"
        out.parent.mkdir(exist_ok=True)
        preview((s, e, fs, fe), out)


if __name__ == "__main__":
    main()
