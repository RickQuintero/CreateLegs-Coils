"""Fit every block item's display transforms to its real model bounds.

    python tools/fit_item_models.py          rewrite models/item/*.json in place (block items only)

Why: OBJ block models don't all live in the unit block. The Heavy Electro Lift's mesh spans 3x3 blocks, others are
centred on the block corner; with vanilla's block transforms they drew far bigger than their inventory slot and
off-centre, spilling over the neighbouring slots. The inventory grid itself is vanilla and fixed; what has to be
right is each icon's own size.

For each item model whose parent is one of our block models, this reads the model's bounds (OBJ vertices, or JSON
elements), then writes vanilla's standard block display transforms scaled down so the model's largest side is one
block, and translated so its centre sits where a block's centre would. Any model, of any size or origin, then fills
its slot (hand, ground, item frame) like an ordinary block. Parts no bigger than a block keep their height in it
(a flat coil sits low like a slab); only bigger ones are re-centred vertically as they're scaled down.

Minecraft applies a display transform as: translate(t / 16), rotate X, Y, Z (degrees), scale(s), then the model is
drawn shifted by -0.5 on every axis. So a model point p lands at t/16 + R * s * (p - 0.5).
"""
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
A = ROOT / "src/main/resources/assets/aeronautics_ik"

# Vanilla's block/block.json display (rotation, translation in 1/16, scale).
BLOCK_DISPLAY = {
    "gui": ([30, 225, 0], [0, 0, 0], 0.625),
    "ground": ([0, 0, 0], [0, 3, 0], 0.25),
    "fixed": ([0, 0, 0], [0, 0, 0], 0.5),
    "thirdperson_righthand": ([75, 45, 0], [0, 2.5, 0], 0.375),
    "thirdperson_lefthand": ([75, 45, 0], [0, 2.5, 0], 0.375),
    "firstperson_righthand": ([0, 45, 0], [0, 0, 0], 0.40),
    "firstperson_lefthand": ([0, 225, 0], [0, 0, 0], 0.40),
}


def rot_xyz(deg, v):
    """JOML rotationXYZ: R = Rx * Ry * Rz, applied to v."""
    x, y, z = (math.radians(a) for a in deg)
    vx, vy, vz = v
    # Rz
    vx, vy = vx * math.cos(z) - vy * math.sin(z), vx * math.sin(z) + vy * math.cos(z)
    # Ry
    vx, vz = vx * math.cos(y) + vz * math.sin(y), -vx * math.sin(y) + vz * math.cos(y)
    # Rx
    vy, vz = vy * math.cos(x) - vz * math.sin(x), vy * math.sin(x) + vz * math.cos(x)
    return vx, vy, vz


def model_json(ref):
    ns, path = ref.split(":", 1) if ":" in ref else ("minecraft", ref)
    if ns != "aeronautics_ik":
        return None
    f = A / "models" / f"{path}.json"
    return json.loads(f.read_text(encoding="utf-8")) if f.exists() else None


def bounds(ref):
    """(min, max) of a block model in block units, following parents; None if unknown."""
    m = model_json(ref)
    if m is None:
        return None
    if m.get("loader") == "neoforge:obj":
        obj = A / m["model"].split(":", 1)[1]
        vs = [tuple(map(float, line.split()[1:4])) for line in obj.read_text(encoding="utf-8").splitlines() if line.startswith("v ")]
        return tuple(min(v[i] for v in vs) for i in range(3)), tuple(max(v[i] for v in vs) for i in range(3))
    if "elements" in m:
        lo, hi = [9e9] * 3, [-9e9] * 3
        for e in m["elements"]:
            for i in range(3):
                lo[i] = min(lo[i], e["from"][i] / 16, e["to"][i] / 16)
                hi[i] = max(hi[i], e["from"][i] / 16, e["to"][i] / 16)
        return tuple(lo), tuple(hi)
    return bounds(m["parent"]) if "parent" in m else None


def fit(lo, hi):
    size = max(hi[i] - lo[i] for i in range(3))
    k = 1.0 / size if size > 1.0 else 1.0          # only shrink: small parts stay their real size
    c = [(lo[i] + hi[i]) / 2 - 0.5 for i in range(3)]
    if k == 1.0:
        c[1] = 0.0   # a block-sized part keeps its own height (a flat coil sits low, like a slab)
    display = {}
    for ctx, (r, t, s) in BLOCK_DISPLAY.items():
        scale = s * k
        off = rot_xyz(r, [scale * ci for ci in c])
        tr = [round(max(-80, min(80, t[i] - 16 * off[i])), 3) for i in range(3)]
        display[ctx] = {"rotation": r, "translation": tr, "scale": [round(scale, 4)] * 3}
    return display, size


def main():
    for f in sorted((A / "models/item").glob("*.json")):
        m = json.loads(f.read_text(encoding="utf-8"))
        parent = m.get("parent", "")
        if not parent.startswith("aeronautics_ik:block/"):
            continue
        b = bounds(parent)
        if b is None:
            print(f"[fit] {f.stem}: no bounds, left as is")
            continue
        m["display"], size = fit(*b)
        f.write_text(json.dumps({"parent": parent, "display": m["display"]}, indent=2) + "\n", encoding="utf-8")
        print(f"[fit] {f.stem}: largest side {size:.2f} blocks, centre {[round((b[0][i] + b[1][i]) / 2, 2) for i in range(3)]}")


if __name__ == "__main__":
    main()
