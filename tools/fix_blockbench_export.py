"""Make a Blockbench export of the Coil Weapon model safe for Minecraft.

    python tools/fix_blockbench_export.py [exported.json]

Defaults to src/main/resources/assets/aeronautics_ik/models/item/coil_weapon.json and fixes it in place
(or reads exported.json and writes the fixed result to that path in src/). Run it after every export:

1. Rotations: Minecraft only accepts 0, ±22.5 and ±45 degrees per element; any other angle makes the whole model
   fail to load (missing-model cube). Each angle is snapped to the nearest allowed one, and the change is printed.
2. Glow: Blockbench drops NeoForge's per-element light ("neoforge_data") on export. It is put back on the
   glowing parts, matched by element name (GLOWING below), with "shade": false so they stay bright.

Nothing else in the model is touched.
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TARGET = ROOT / "src/main/resources/assets/aeronautics_ik/models/item/coil_weapon.json"

ALLOWED_ANGLES = (-45.0, -22.5, 0.0, 22.5, 45.0)
GLOWING = ("muzzle", "coil_cell", "display_screen")
FULL_LIGHT = {"block_light": 15, "sky_light": 15}


def main():
    source = Path(sys.argv[1]) if len(sys.argv) > 1 else TARGET
    model = json.loads(source.read_text(encoding="utf-8"))

    for el in model.get("elements", []):
        name = el.get("name", "?")
        rot = el.get("rotation")
        if rot and float(rot.get("angle", 0)) not in ALLOWED_ANGLES:
            snapped = min(ALLOWED_ANGLES, key=lambda a: abs(a - float(rot["angle"])))
            print(f"[fix] {name}: rotation {rot['angle']} -> {snapped} (Minecraft allows only 0, ±22.5, ±45)")
            rot["angle"] = snapped
        if name in GLOWING and el.get("neoforge_data") != FULL_LIGHT:
            el["shade"] = False
            el["neoforge_data"] = dict(FULL_LIGHT)
            print(f"[fix] {name}: glow restored")

    missing = [g for g in GLOWING if g not in {el.get("name") for el in model.get("elements", [])}]
    if missing:
        print(f"[fix] warning: no element named {', '.join(missing)}; those parts won't glow")
    if "muzzle" not in {el.get("name") for el in model.get("elements", [])}:
        print("[fix] warning: no element named 'muzzle'; the beam will start at the front-most element")

    TARGET.write_text(json.dumps(model, indent=1), encoding="utf-8")
    print(f"[fix] wrote {TARGET.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
