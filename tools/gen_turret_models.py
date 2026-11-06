"""Generate the turrets: OBJ meshes, materials, textures, blockstates, item models.

    python tools/gen_turret_models.py            write everything
    python tools/gen_turret_models.py --preview  also render preview PNGs into build/model_previews/

One shared base and yoke, and a barrel per weapon. Everything is modelled mounted upright with the barrel along -Z, in
pixels (16 = one block): a base three blocks across, one block high overall. The head pivots at (8, 10, 8), which
TurretRenderer and TurretMount.PIVOT_LIFT rely on; the barrels end where TurretType.muzzle says they do.

Uses the mesh tools and the machine texture sheet from gen_machine_models.py, with the glow recoloured per weapon.
"""
import json
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import gen_machine_models as gm
from gen_machine_models import Mesh, MODELS, TEXTURES, ROOT, A
from PIL import Image

# (dark, bright, white-hot) glow per weapon. The coil keeps the machines' own teal.
GLOW = {
    "plasma": ((176, 84, 24), (255, 160, 60), (255, 236, 190)),
    "laser": ((116, 150, 190), (196, 224, 255), (255, 255, 255)),
    "coil": (gm.TEAL, gm.TEAL_HI, gm.TEAL_WHITE),
}
PIVOT = (8, 10, 8)
RING_LIFT = 0.02       # px: invisible, but off the block boundary (the loader compares to 1e-5 of a block)
HIDDEN_RING_LIFT = 0.3  # px: far enough behind the drawn ring not to flicker against it
RING_OVERLAP = 0.5     # px
_planar_uv = gm.planar_uv


def underside_ring(m, lift):
    """The part of the disc's bottom outside the block's footprint, a little above the block's boundary plane."""
    def point(k, r):
        a = 2 * math.pi * k / 24
        c, s = math.cos(a), math.sin(a)
        d = r if r else (8 - RING_OVERLAP) / max(abs(c), abs(s))    # r None: out to the edge of the square
        return (8 + d * c, lift, 8 + d * s)

    for k in range(24):
        m.face([point(k, None), point(k + 1, None), point(k + 1, 24), point(k, 24)], "metal", (0, -1, 0))


def underside():
    """The ring as the renderer draws it. Why the disc's bottom is in parts:

    NeoForge's OBJ loader marks a face lying on the block's boundary as a block face, however far it reaches, and such a
    face is culled whole when a solid block is next to it: as one piece, the overhanging disc vanished with it. So the
    block-sized centre stays on the boundary in the block model and culls as normal, and the ring around it is lifted off
    the boundary, where nothing culls it.

    Lifting alone leaves the ring black, though: a block model's downward face takes its light from the block below, and a
    solid block has none. So the ring is drawn by TurretRenderer with the turret's own light. The block model keeps a copy
    just above this one, hidden behind it, which only shows past the renderer's range and keeps the disc closed there.
    """
    m = Mesh()
    underside_ring(m, RING_LIFT)
    # The centre too, so a turret with nothing behind it has one even underside; with a block there, the block covers it.
    m.face([(0, RING_LIFT, 0), (16, RING_LIFT, 0), (16, RING_LIFT, 16), (0, RING_LIFT, 16)], "metal", (0, -1, 0))
    return m


def base():
    """A wide disc, tapering to the collar the head turns on."""
    m = Mesh()
    m.cylinder("y", (8, 0, 8), 24, 0, 2.5, 24, "panel", cap_mats=("panel", "metal"), caps=(False, True))
    m.face([(0, 0, 0), (16, 0, 0), (16, 0, 16), (0, 0, 16)], "metal", (0, -1, 0))
    underside_ring(m, HIDDEN_RING_LIFT)
    m.frustum(8, 8, 2.5, 22, 4.5, 14, 24, "metal", caps=(False, True), cap_mats=("metal", "panel"))
    m.ring("y", (8, 3.1, 8), 19.2, 20.0, 0.25, 24, "glow", "glow")
    m.cylinder("y", (8, 0, 8), 11, 4.5, 6, 20, "steel", cap_mats=("trim", "trim"), caps=(False, True))
    for k in range(8):       # bolts round the rim
        a = 2 * math.pi * (k + 0.5) / 8
        x, z = 8 + 22.6 * math.cos(a), 8 + 22.6 * math.sin(a)
        m.box(x - 1, 2.5, z - 1, x + 1, 3.1, z + 1, "steel", skip=("-y",))
    return m


def yoke():
    """The part that turns with yaw: a plate and two cheeks carrying the barrel's trunnions."""
    m = Mesh()
    m.cylinder("y", (8, 0, 8), 9.5, 6, 7, 16, "trim", caps=(False, True))
    for x0 in (1.5, 12):
        m.box(x0, 7, 3.5, x0 + 2.5, 14, 12.5, "panel")
        m.box(x0 + 0.4, 14, 5, x0 + 2.1, 14.6, 11, "steel", skip=("-y",))
    m.cylinder("x", (0, 10, 8), 2.2, 0.9, 1.5, 12, "steel", cap_mats=("trim", "trim"), caps=(True, False))
    m.cylinder("x", (0, 10, 8), 2.2, 14.5, 15.1, 12, "steel", cap_mats=("trim", "trim"), caps=(False, True))
    return m


def housing():
    """The breech every barrel grows from."""
    m = Mesh()
    m.box(4.2, 6.6, 2.5, 11.8, 13.4, 13, "panel")
    m.box(6.2, 13.4, 4, 9.8, 13.8, 11, "glow", skip=("-y",))
    m.cylinder("x", (0, 10, 8), 1.7, 4, 12, 10, "trim", caps=(False, False))
    return m


def plasma_barrel():
    """Twin rapid-fire barrels with cooling bands."""
    m = housing()
    for x in (5.8, 10.2):
        m.cylinder("z", (x, 10, 0), 1.45, -19, 2.5, 12, "metal", caps=(False, False))
        m.cylinder("z", (x, 10, 0), 2.0, -22, -18.5, 12, "steel", cap_mats=("glow", "trim"))
        for z in (-2, -7, -12):
            m.ring("z", (x, 10, z), 1.45, 2.05, 0.8, 12, "trim", "steel")
    m.box(7.2, 9, -16, 8.8, 11, 2.5, "trim")      # a web between the barrels
    return m


def laser_barrel():
    """One long stepped tube ending in a lens."""
    m = housing()
    m.cylinder("z", (8, 10, 0), 2.7, -8, 2.5, 16, "metal", caps=(False, False))
    m.cylinder("z", (8, 10, 0), 1.9, -19.5, -8, 16, "steel", caps=(False, False))
    m.cylinder("z", (8, 10, 0), 2.6, -22, -19.5, 16, "trim", cap_mats=("core", "trim"))
    m.ring("z", (8, 10, -8), 1.9, 3.1, 0.6, 16, "panel", "trim")
    for z in (-3, -13):
        m.ring("z", (8, 10, z), 1.9 if z < -8 else 2.7, 3.3, 0.4, 16, "glow", "glow")
    return m


def coil_barrel():
    """The Coil Weapon's idea on a mount: a short core wound with discharge rings."""
    m = housing()
    m.cylinder("z", (8, 10, 0), 2.0, -12, 2.5, 16, "trim", caps=(False, False))
    for i, z in enumerate((-1, -4, -7, -10)):
        m.ring("z", (8, 10, z), 2.0, 5.2 - i * 0.7, 0.8, 16, "steel", "glow" if i % 2 else "panel")
    m.cylinder("z", (8, 10, 0), 1.0, -13, -12, 12, "core", cap_mats=("core", "core"))
    return m


BARRELS = {"plasma": plasma_barrel, "laser": laser_barrel, "coil": coil_barrel}


def sheet(seed, active, glow):
    gm.TEAL, gm.TEAL_HI, gm.TEAL_WHITE = glow
    return gm.sheet(seed, active)


def quads_only(mesh):
    """NeoForge's OBJ loader keeps only the first four corners of a face, so cylinder caps must be cut into a quad fan."""
    m = Mesh()
    for pts, mat, n, uvs in mesh.faces:
        if len(pts) <= 4:
            m.faces.append((pts, mat, n, uvs))
            continue
        for i in range(1, len(pts) - 1, 2):
            fan = [pts[0], pts[i], pts[i + 1]] + ([pts[i + 2]] if i + 2 < len(pts) else [])
            m.faces.append((fan, mat, n, None))
    return m


def write_mesh(mesh, name, sheet_name, wide=False):
    """`wide`: maps the disc's three-block span onto the texture once, as flat faces would otherwise run off it."""
    gm.planar_uv = (lambda p, n: _planar_uv(((p[0] + 16) / 3, p[1], (p[2] + 16) / 3), n)) if wide else _planar_uv
    gm.write_obj(quads_only(mesh), name)
    gm.planar_uv = _planar_uv
    gm.write_model_json(name, name, sheet_name)


def blockstate(name):
    rot = {"up": (0, 0), "down": (180, 0), "north": (90, 0), "south": (90, 180), "west": (90, 270), "east": (90, 90)}
    variants = {}
    for facing, (x, y) in rot.items():
        for powered, model in (("false", "turret_base"), ("true", "turret_base_active")):
            v = {"model": f"aeronautics_ik:block/{model}"}
            if x: v["x"] = x
            if y: v["y"] = y
            variants[f"facing={facing},powered={powered}"] = v
    (A / f"blockstates/{name}.json").write_text(json.dumps({"variants": variants}, indent=2) + "\n", encoding="utf-8")


def plasma_bolt_texture():
    """A tracer, tapering to the tail: white-hot along the middle, orange at the edges, fading out."""
    w, h = 16, 48
    im = Image.new("RGBA", (w, h))
    white, orange = GLOW["plasma"][2], GLOW["plasma"][1]
    for y in range(h):
        along = y / (h - 1)                         # 0 at the tail, 1 at the nose (v runs tail to nose)
        half = 0.25 + 0.75 * math.sin(along * math.pi / 2)
        for x in range(w):
            d = abs(x - 7.5) / 7.5 / half
            if d >= 1:
                continue
            c = tuple(int(white[i] * (1 - d) + orange[i] * d) for i in range(3))
            im.putpixel((x, y), c + (int(255 * (1 - d * d) * (0.25 + 0.75 * along)),))
    (A / "textures/entity").mkdir(exist_ok=True)
    im.save(A / "textures/entity/plasma_bolt.png")


def main():
    sheet(21, False, GLOW["coil"]).save(TEXTURES / "turret_base.png")
    sheet(21, True, GLOW["coil"]).save(TEXTURES / "turret_base_active.png")
    write_mesh(base(), "turret_base", "turret_base", wide=True)
    gm.write_model_json("turret_base_active", "turret_base", "turret_base_active")
    write_mesh(yoke(), "turret_yoke", "turret_base_active")
    write_mesh(underside(), "turret_underside", "turret_base_active", wide=True)

    for i, (name, build) in enumerate(BARRELS.items()):
        tex = f"turret_{name}"
        sheet(30 + i, True, GLOW[name]).save(TEXTURES / f"{tex}.png")
        write_mesh(build(), f"turret_barrel_{name}", tex)

        # The item: the whole turret at rest in one mesh.
        whole = Mesh()
        whole.faces = base().faces + yoke().faces + build().faces
        write_mesh(whole, f"turret_item_{name}", tex)

        block = f"{name}_turret"
        blockstate(block)
        (A / f"models/item/{block}.json").write_text(
            json.dumps({"parent": f"aeronautics_ik:block/turret_item_{name}"}, indent=2) + "\n", encoding="utf-8")

    plasma_bolt_texture()
    print("[models] wrote the turrets; run tools/fit_item_models.py to size the items")
    if "--preview" in sys.argv:
        import preview_obj
        out = ROOT / "build/model_previews"
        for name in BARRELS:
            preview_obj.render(MODELS / f"turret_item_{name}.obj", TEXTURES / f"turret_{name}.png", out / f"turret_{name}.png")


if __name__ == "__main__":
    main()
