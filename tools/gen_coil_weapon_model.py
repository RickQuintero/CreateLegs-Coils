"""Generate the Coil Weapon item model and its texture.

    python tools/gen_coil_weapon_model.py --force     (needs Pillow: pip install pillow)

The model is now maintained in Blockbench, so this refuses to overwrite an existing model unless given --force.
It only exists to recreate the first version from scratch.

Writes:
    src/main/resources/assets/aeronautics_ik/models/item/coil_weapon.json   (JSON elements, opens in Blockbench)
    src/main/resources/assets/aeronautics_ik/textures/item/coil_weapon.png  (64x64 material atlas)

Layout (pixels, item model space): the barrel points north (-Z), the top is +Y, the gun's axis runs along
x = 8, y = 8. Front to back: emitter tip and perforated shroud, the square emitter housing with three ports,
the body with a ring of eight capacitor cells, the red coil cell inside a rod cage, the rear frame, the pistol grip
and the skeletal stock. A tilted display and a ribbed coolant tube sit on top; a hose loop runs underneath.
Glowing parts use NeoForge's per-element light ("neoforge_data") so they stay bright in the dark.
"""
import json
import math
import random
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/aeronautics_ik"
TEX = 64
REGION = 16                       # px per material swatch â†’ 4 uv units
rng = random.Random(1999)

# â”€â”€ Materials: one 16Ã—16 swatch each on the atlas â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
MATERIALS = ["gunmetal", "camo", "rubber", "capacitor", "coil_cell", "shroud", "screen", "ports",
             "copper", "steel", "ribbed", "glow", "frame_holes", "dark"]
GLOWING = {"coil_cell", "screen", "glow"}


def uv_rect(material):
    i = MATERIALS.index(material)
    u, v = (i % 4) * 4, (i // 4) * 4
    return [u + 0.25, v + 0.25, u + 3.75, v + 3.75]   # inset a little so filtering never bleeds between swatches


# â”€â”€ Elements â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
elements = []


def box(name, frm, to, material, faces=None, rotation=None):
    """faces: optional {face: material} overrides, e.g. {"north": "glow"}."""
    faces = faces or {}
    el = {"name": name, "from": frm, "to": to, "faces": {}}
    glow = False
    for f in ("north", "east", "south", "west", "up", "down"):
        m = faces.get(f, material)
        face = {"uv": uv_rect(m), "texture": "#0"}
        el["faces"][f] = face
        glow |= m in GLOWING
    if rotation:
        el["rotation"] = rotation
    if glow:
        el["shade"] = False
        el["neoforge_data"] = {"block_light": 15, "sky_light": 15}
    elements.append(el)


# Emitter tip and perforated shroud
box("muzzle", [7, 7, -6], [9, 9, -4], "steel", {"north": "glow"})
box("shroud_ring_front", [5.5, 5.5, -4.5], [10.5, 10.5, -3.5], "steel", {"north": "dark"})
box("shroud", [6, 6, -3.5], [10, 10, 0.5], "shroud")
box("shroud_ring_back", [5.5, 5.5, 0.5], [10.5, 10.5, 1.5], "steel")
box("neck", [6.5, 6.5, 1.5], [9.5, 9.5, 4], "dark")
box("neck_band", [6, 6, 2.25], [10, 10, 3.25], "copper")

# Emitter housing: square block with three ports on each side
box("emitter_housing", [4.5, 4.5, 4], [11.5, 11.5, 9], "camo", {"east": "ports", "west": "ports"})

# Body and capacitor ring
box("body", [5.5, 5.5, 9], [10.5, 10.5, 21], "gunmetal")
box("capacitor_plate_front", [2.5, 2.5, 11], [13.5, 13.5, 12], "dark")
box("capacitor_plate_back", [2.5, 2.5, 17], [13.5, 13.5, 18], "dark")
for k in range(8):
    a = math.radians(k * 45 + 22.5)
    cx, cy = 8 + 4.6 * math.cos(a), 8 + 4.6 * math.sin(a)
    box(f"capacitor_{k}", [round(cx - 1, 3), round(cy - 1, 3), 12], [round(cx + 1, 3), round(cy + 1, 3), 17],
        "capacitor", {"north": "copper", "south": "copper"})

# Red coil cell in its rod cage, rear frame
box("coil_cell", [6, 6, 18], [10, 10, 22.5], "coil_cell", {"north": "copper", "south": "copper"})
box("coil_cell_cap", [5.5, 5.5, 22.5], [10.5, 10.5, 23.5], "steel")
for x, y in ((3.5, 3.5), (11.5, 3.5), (3.5, 11.5), (11.5, 11.5)):
    box("cage_rod", [x, y, 18], [x + 1, y + 1, 24], "steel")
box("rear_frame", [3, 3, 24], [13, 13, 25], "camo")

# Skeletal stock
box("stock_top", [7, 8, 25], [9, 10, 31], "camo")
box("stock_bottom", [7, 2, 25], [9, 4, 31], "camo")
box("stock_web", [7.25, 4, 26], [8.75, 8, 30], "frame_holes")
box("stock_butt", [6.5, 1, 31], [9.5, 11, 32], "rubber")

# Pistol grip, trigger and guard
box("grip", [6.75, -3, 19], [9.25, 5, 22], "rubber",
    rotation={"origin": [8, 5, 20.5], "axis": "x", "angle": -22.5})
box("trigger_guard", [7.5, 0, 15], [8.5, 1, 19.5], "dark")
box("trigger_guard_post", [7.5, 0, 15], [8.5, 5.5, 16], "dark")
box("trigger", [7.5, 2.5, 17], [8.5, 5.5, 17.75], "steel")

# Hose loop under the front
box("hose_front", [7, 1, 6], [9, 4.5, 8], "rubber")
box("hose_bottom", [7, 0, 6], [9, 2, 14], "rubber")
box("hose_back", [7, 1, 12], [9, 2.5, 14], "rubber")

# Display on top, tilted toward the shooter
display_rot = {"origin": [8, 13.5, 10.5], "axis": "x", "angle": 22.5}
box("display_mount", [7, 11.5, 9.5], [9, 13.5, 11.5], "dark")
box("display", [4.5, 13.5, 8], [11.5, 19, 13], "dark", rotation=display_rot)
box("display_screen", [5.5, 14.5, 13], [10.5, 18, 13.25], "screen", rotation=display_rot)

# Ribbed coolant tube along the top
box("tube", [8.5, 12, 14.5], [11, 14.5, 23], "ribbed")
box("tube_coupler_front", [8, 11.5, 13.5], [11.5, 15, 14.5], "steel")
box("tube_coupler_back", [8, 11.5, 23], [11.5, 15, 24], "steel")

model = {
    "credit": "Generated by tools/gen_coil_weapon_model.py",
    "texture_size": [TEX, TEX],
    "gui_light": "front",
    "textures": {"0": "aeronautics_ik:item/coil_weapon", "particle": "aeronautics_ik:item/coil_weapon"},
    "elements": elements,
    "display": {
        # Third person: the barrel points forward and the grip sits in the hand.
        "thirdperson_righthand": {"rotation": [85, 0, 0], "translation": [0, 10.5, 6], "scale": [0.85, 0.85, 0.85]},
        "thirdperson_lefthand": {"rotation": [85, 0, 0], "translation": [0, 10.5, 6], "scale": [0.85, 0.85, 0.85]},
        # First person: lower right of the screen, angled slightly toward the crosshair.
        "firstperson_righthand": {"rotation": [4, 8, 0], "translation": [-4, 3, -4], "scale": [0.45, 0.45, 0.45]},
        "firstperson_lefthand": {"rotation": [4, 8, 0], "translation": [-4, 3, -4], "scale": [0.45, 0.45, 0.45]},
        # Inventory: diagonal, barrel up and to the right.
        "gui": {"rotation": [90, -55, 90], "translation": [2, 1.4, 0], "scale": [0.5, 0.5, 0.5]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 3, -2], "scale": [0.35, 0.35, 0.35]},
        "fixed": {"rotation": [0, 90, 0], "translation": [-2, 0, 0], "scale": [0.5, 0.5, 0.5]},
        "head": {"rotation": [0, 180, 0], "translation": [0, 10, -6], "scale": [0.8, 0.8, 0.8]},
    },
}


# â”€â”€ Texture â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

def shade(c, k):
    return tuple(max(0, min(255, int(ch * k))) for ch in c)


def paint(img, material, ox, oy):
    S = REGION
    for y in range(S):
        for x in range(S):
            n = 1 + rng.uniform(-0.06, 0.06)
            edge = x in (0, S - 1) or y in (0, S - 1)
            if material == "gunmetal":
                c = shade((84, 88, 94), n + (0.18 if y in (3, 4) else 0) - (0.2 if y == 11 else 0))
            elif material == "camo":
                blob = math.sin(x * 0.7 + rng.random() * 0.3) + math.cos(y * 0.6 + x * 0.2)
                c = shade((92, 86, 76) if blob > 0.6 else (64, 64, 66) if blob > -0.4 else (48, 47, 50), n)
            elif material == "rubber":
                c = shade((30, 30, 33) if y % 3 else (46, 46, 52), n)
            elif material == "capacitor":
                d = math.hypot(x - 7.5, y - 7.5)
                c = (196, 118, 78) if d < 2.2 else shade((54, 62, 104), n + 0.25 * (1 - x / S))
            elif material == "coil_cell":
                c = (205, 128, 80) if x % 5 == 0 else shade((206, 38, 34), n + 0.2 * math.sin(y * 0.8))
            elif material == "shroud":
                hole = (x % 5 in (1, 2)) and (y % 5 in (1, 2))
                c = (22, 22, 26) if hole else shade((160, 160, 154), n)
            elif material == "screen":
                c = (34, 38, 42) if edge else shade((40, 128, 160) if y % 2 else (30, 96, 124), n)
            elif material == "ports":
                port = any(math.hypot(x - 7.5, y - cy) < 2.4 for cy in (3, 7.5, 12))
                c = (16, 16, 18) if port else shade((70, 68, 66), n)
            elif material == "copper":
                c = shade((192, 112, 70), n + (0.25 if y < 4 else 0))
            elif material == "steel":
                c = shade((176, 180, 186), n + (0.15 if y < 5 else -0.08 if y > 11 else 0))
            elif material == "ribbed":
                c = shade((128, 132, 138) if y % 4 < 2 else (78, 82, 88), n)
            elif material == "glow":
                d = math.hypot(x - 7.5, y - 7.5) / 8
                c = (int(235 - 150 * d), int(245 - 90 * d), 255)
            elif material == "frame_holes":
                hole = math.hypot(x - 7.5, (y % 8) - 3.5) < 2.2
                c = (18, 18, 20) if hole else shade((70, 68, 64), n)
            else:  # dark
                c = shade((42, 44, 48), n)
            if edge and material not in ("glow", "screen"):
                c = shade(c, 0.8)
            img.putpixel((ox + x, oy + y), c + (255,))


def main():
    import sys
    target = ASSETS / "models/item/coil_weapon.json"
    if target.exists() and "--force" not in sys.argv:
        raise SystemExit("[gen] coil_weapon.json already exists and may have been edited in Blockbench. "
                         "Edit it in Blockbench instead, or run with --force to overwrite it and its texture.")
    img = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 0))
    for i, m in enumerate(MATERIALS):
        paint(img, m, (i % 4) * REGION, (i // 4) * REGION)
    (ASSETS / "models/item").mkdir(parents=True, exist_ok=True)
    (ASSETS / "textures/item").mkdir(parents=True, exist_ok=True)
    (ASSETS / "models/item/coil_weapon.json").write_text(json.dumps(model, indent=1), encoding="utf-8")
    img.save(ASSETS / "textures/item/coil_weapon.png")
    print(f"[gen] coil_weapon: {len(elements)} elements")


if __name__ == "__main__":
    main()
