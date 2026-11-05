"""Generate the Locomotion Core, Brain Controller and Advanced Gyroscope models: OBJ meshes, materials, textures.

    python tools/gen_machine_models.py            write models + textures
    python tools/gen_machine_models.py --preview  also render preview PNGs into build/model_previews/

The meshes are built from solids (boxes, frustums, cylinders, rings, a gem) in pixel units (16 = one block), with
every face wound counter-clockwise around an outward normal, so back-face culling always keeps the outside.
Textures are 64x64 sheets of 16x16 swatches in the mod's machine language: riveted gunmetal, dark trim, bright
steel, black glass and teal glow. Surfaces are mapped at 16 texels per block like any Minecraft block.

Glowing materials get an ambient colour of 1 in their .mtl: NeoForge's OBJ loader turns that into full brightness.
"""
import math
import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
A = ROOT / "src/main/resources/assets/aeronautics_ik"
MODELS = A / "models/block"
TEXTURES = A / "textures/block"

# Swatch grid (column, row) on the 64x64 sheet.
SWATCH = {
    "panel": (0, 0),   # gunmetal, seams and rivets
    "metal": (1, 0),   # gunmetal, brushed
    "trim": (2, 0),    # dark trim
    "steel": (3, 0),   # bright steel edges, bolts
    "glow": (0, 1),    # teal glow
    "glass": (1, 1),   # black glass
    "core": (2, 1),    # white-hot core
    "socket": (3, 1),  # dark socket with a ring
}
GLOWING = {"glow", "core"}

# The mod's palette, from the existing machines.
GUNMETAL = (76, 82, 79)
GUNMETAL_HI = (88, 96, 91)
TRIM = (40, 44, 43)
STEEL = (121, 129, 124)
STEEL_HI = (150, 158, 152)
BLACK = (14, 15, 15)
TEAL = (78, 140, 132)
TEAL_HI = (142, 189, 180)
TEAL_WHITE = (205, 245, 236)


# ── Mesh building ───────────────────────────────────────────────────────────

def sub(a, b): return (a[0] - b[0], a[1] - b[1], a[2] - b[2])
def add(a, b): return (a[0] + b[0], a[1] + b[1], a[2] + b[2])
def mul(a, k): return (a[0] * k, a[1] * k, a[2] * k)
def dot(a, b): return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
def cross(a, b): return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def norm(a):
    l = math.sqrt(dot(a, a))
    return (a[0] / l, a[1] / l, a[2] / l) if l > 1e-12 else (0.0, 1.0, 0.0)


class Mesh:
    def __init__(self):
        self.faces = []   # (points, material, normal, uvs or None)

    def face(self, pts, mat, outward=None, uvs=None):
        """A planar polygon. Wound CCW around its normal; with `outward` given, the normal is made to agree."""
        n = norm(cross(sub(pts[1], pts[0]), sub(pts[2], pts[0])))
        if outward is not None and dot(n, outward) < 0:
            pts = pts[::-1]
            uvs = uvs[::-1] if uvs else None
            n = mul(n, -1)
        self.faces.append((pts, mat, n, uvs))

    def box(self, x0, y0, z0, x1, y1, z1, mat, skip=()):
        c = ((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2)
        P = lambda i: (x1 if i & 1 else x0, y1 if i & 2 else y0, z1 if i & 4 else z0)
        for name, idx, d in (("-x", (0, 2, 6, 4), (-1, 0, 0)), ("+x", (1, 5, 7, 3), (1, 0, 0)),
                             ("-y", (0, 4, 5, 1), (0, -1, 0)), ("+y", (2, 3, 7, 6), (0, 1, 0)),
                             ("-z", (0, 1, 3, 2), (0, 0, -1)), ("+z", (4, 6, 7, 5), (0, 0, 1))):
            if name in skip:
                continue
            self.face([P(i) for i in idx], mat, d)

    def frustum(self, cx, cz, y0, r0, y1, r1, sides, mat, rot=0.0, caps=(True, True), cap_mats=None):
        """A pyramid frustum / prism around the vertical axis: `sides` corners at circumradius r0 (bottom) → r1."""
        ring = lambda y, r: [(cx + r * math.cos(rot + 2 * math.pi * k / sides), y, cz + r * math.sin(rot + 2 * math.pi * k / sides)) for k in range(sides)]
        lo, hi = ring(y0, r0), ring(y1, r1)
        centre = (cx, (y0 + y1) / 2, cz)
        for k in range(sides):
            j = (k + 1) % sides
            pts = [lo[k], lo[j], hi[j], hi[k]] if r1 > 1e-6 else [lo[k], lo[j], hi[k]]
            mid = mul(add(lo[k], lo[j]), 0.5)
            self.face(pts, mat, sub(mid, centre))
        cm = cap_mats or (mat, mat)
        if caps[0]:
            self.face(lo, cm[0], (0, -1, 0))
        if caps[1] and r1 > 1e-6:
            self.face(hi, cm[1], (0, 1, 0))

    def cylinder(self, axis, c, r, a0, a1, sides, mat, cap_mats=None, caps=(True, True)):
        """Cylinder along axis 'x', 'y' or 'z' through point c (other two coordinates), from a0 to a1."""
        def P(t, ang):
            u, v = r * math.cos(ang), r * math.sin(ang)
            if axis == "x": return (t, c[1] + u, c[2] + v)
            if axis == "y": return (c[0] + u, t, c[2] + v)
            return (c[0] + u, c[1] + v, t)
        ax = {"x": (1, 0, 0), "y": (0, 1, 0), "z": (0, 0, 1)}[axis]
        circ = 2 * math.pi * r
        for k in range(sides):
            g0, g1 = 2 * math.pi * k / sides, 2 * math.pi * (k + 1) / sides
            pts = [P(a0, g0), P(a0, g1), P(a1, g1), P(a1, g0)]
            mid = mul(add(pts[0], pts[1]), 0.5)
            onaxis = (a0, c[1], c[2]) if axis == "x" else (c[0], a0, c[2]) if axis == "y" else (c[0], c[1], a0)
            # Wrap the texture around: u along the circumference, v along the axis.
            u0, u1 = circ * k / sides % 16, circ * k / sides % 16 + circ / sides
            uvs = [(u0, a0), (u1, a0), (u1, a1), (u0, a1)]
            self.face(pts, mat, sub(mid, onaxis), uvs)
        cm = cap_mats or (mat, mat)
        for i, (t, d) in enumerate(((a0, -1), (a1, 1))):
            if caps[i]:
                self.face([P(t, 2 * math.pi * k / sides) for k in range(sides)], cm[i], mul(ax, d))

    def ring(self, axis, c, r_in, r_out, half, sides, mat, side_mat=None):
        """A flat ring (washer) around `axis` through c, `half` thick either side: outer, inner and two flat faces."""
        def P(r, t, ang):
            u, v = r * math.cos(ang), r * math.sin(ang)
            if axis == "x": return (c[0] + t, c[1] + u, c[2] + v)
            if axis == "y": return (c[0] + u, c[1] + t, c[2] + v)
            return (c[0] + u, c[1] + v, c[2] + t)
        ax = {"x": (1, 0, 0), "y": (0, 1, 0), "z": (0, 0, 1)}[axis]
        sm = side_mat or mat
        for k in range(sides):
            g0, g1 = 2 * math.pi * k / sides, 2 * math.pi * (k + 1) / sides
            gm = (g0 + g1) / 2
            radial = sub(P(1, 0, gm), P(0, 0, gm))
            self.face([P(r_out, -half, g0), P(r_out, -half, g1), P(r_out, half, g1), P(r_out, half, g0)], mat, radial)
            self.face([P(r_in, -half, g0), P(r_in, -half, g1), P(r_in, half, g1), P(r_in, half, g0)], mat, mul(radial, -1))
            self.face([P(r_in, half, g0), P(r_in, half, g1), P(r_out, half, g1), P(r_out, half, g0)], sm, ax)
            self.face([P(r_in, -half, g0), P(r_in, -half, g1), P(r_out, -half, g1), P(r_out, -half, g0)], sm, mul(ax, -1))

    def gem(self, c, r, h, sides, mat, rot=0.0):
        """A double pyramid (bipyramid) gem: `sides` around at radius r, tips h above and below."""
        ring = [(c[0] + r * math.cos(rot + 2 * math.pi * k / sides), c[1], c[2] + r * math.sin(rot + 2 * math.pi * k / sides)) for k in range(sides)]
        top, bottom = (c[0], c[1] + h, c[2]), (c[0], c[1] - h, c[2])
        for k in range(sides):
            j = (k + 1) % sides
            mid = mul(add(ring[k], ring[j]), 0.5)
            self.face([ring[k], ring[j], top], mat, sub(add(mid, (0, h / 2, 0)), c))
            self.face([ring[j], ring[k], bottom], mat, sub(add(mid, (0, -h / 2, 0)), c))

    def transformed(self, fn):
        m = Mesh()
        for pts, mat, n, uvs in self.faces:
            m.faces.append(([fn(p) for p in pts], mat, n, uvs))
        return m


def planar_uv(p, n):
    """Block-style mapping: project on the plane the face mostly faces, 1 texel per pixel."""
    ax = max(range(3), key=lambda i: abs(n[i]))
    if ax == 0: return (p[2], 16 - p[1]) if n[0] < 0 else (16 - p[2], 16 - p[1])
    if ax == 1: return (p[0], p[2]) if n[1] > 0 else (p[0], 16 - p[2])
    return (16 - p[0], 16 - p[1]) if n[2] < 0 else (p[0], 16 - p[1])


def write_obj(mesh, name, offset=(0, 0, 0)):
    """OBJ in block units, plus its .mtl. offset (px) is added to every vertex (e.g. to centre a BER mesh)."""
    lines = [f"# {name}: generated by tools/gen_machine_models.py", f"mtllib {name}.mtl", f"o {name}"]
    vi = vti = vni = 0
    by_mat = {}
    for f in mesh.faces:
        by_mat.setdefault(f[1], []).append(f)
    body = []
    for mat, faces in by_mat.items():
        body.append(f"usemtl {mat}")
        col, row = SWATCH[mat]
        for pts, _, n, uvs in faces:
            idx = []
            for k, p in enumerate(pts):
                u, v = uvs[k] if uvs else planar_uv(p, n)
                if uvs:   # wrapped (cylinders): v is a coordinate along the axis
                    v = 16 - (v % 16 if v % 16 else (16 if v > 0 else 0))
                u = min(15.95, max(0.05, u % 16 if u > 16 else u))
                v = min(15.95, max(0.05, v))
                q = add(p, offset)
                lines_v = f"v {q[0] / 16:.5f} {q[1] / 16:.5f} {q[2] / 16:.5f}"
                body.append(lines_v)
                body.append(f"vt {(col * 16 + u) / 64:.5f} {(row * 16 + v) / 64:.5f}")
                vi += 1
                vti += 1
                idx.append(vi)
            body.append(f"vn {n[0]:.5f} {n[1]:.5f} {n[2]:.5f}")
            vni += 1
            body.append("f " + " ".join(f"{i}/{i}/{vni}" for i in idx))
    (MODELS / f"{name}.obj").write_text("\n".join(lines + body) + "\n", encoding="utf-8")
    mtl = [f"# {name}: generated by tools/gen_machine_models.py"]
    for mat in by_mat:
        ka = "1.0 1.0 1.0" if mat in GLOWING else "0.0 0.0 0.0"
        mtl += [f"newmtl {mat}", f"Ka {ka}", "Kd 1.0 1.0 1.0", "d 1.0", "map_Kd #sheet", ""]
    (MODELS / f"{name}.mtl").write_text("\n".join(mtl), encoding="utf-8")


def write_model_json(name, obj, sheet):
    (MODELS / f"{name}.json").write_text(
        '{\n  "loader": "neoforge:obj",\n  "render_type": "minecraft:solid",\n'
        f'  "model": "aeronautics_ik:models/block/{obj}.obj",\n  "flip_v": false,\n'
        f'  "textures": {{\n    "sheet": "aeronautics_ik:block/{sheet}",\n    "particle": "aeronautics_ik:block/{sheet}"\n  }}\n}}\n',
        encoding="utf-8")


# ── Textures ────────────────────────────────────────────────────────────────

def shade(c, k): return tuple(max(0, min(255, int(v * k))) for v in c)


def sheet(seed, active):
    rnd = random.Random(seed)
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 255))
    px = im.load()

    def fill(sw, fn):
        cx, cy = SWATCH[sw]
        for y in range(16):
            for x in range(16):
                px[cx * 16 + x, cy * 16 + y] = fn(x, y) + (255,)

    def noisy(base, amt):
        return lambda x, y: shade(base, 1 + rnd.uniform(-amt, amt))

    # Riveted panel: seams on the border, a rivet in each corner, a faint highlight top-left.
    def panel(x, y):
        if x in (0, 15) or y in (0, 15): return shade(TRIM, 1.1)
        if (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)): return STEEL_HI
        if (x, y) in ((3, 3), (14, 3), (3, 14), (14, 14)): return shade(TRIM, 0.9)
        k = 1.06 if x + y < 12 else 1.0
        return shade(GUNMETAL, k * (1 + rnd.uniform(-0.035, 0.035)))
    fill("panel", panel)
    fill("metal", lambda x, y: shade(GUNMETAL_HI if (y % 4 == 0) else GUNMETAL, 1 + rnd.uniform(-0.04, 0.04)))
    fill("trim", noisy(TRIM, 0.06))
    fill("steel", lambda x, y: shade(STEEL_HI if y < 3 else STEEL, 1 + rnd.uniform(-0.05, 0.05)))

    glow_lo, glow_hi = (TEAL, TEAL_HI) if active else (shade(TEAL, 0.62), shade(TEAL_HI, 0.62))

    def glow(x, y):
        d = abs(y - 7.5) / 7.5
        base = tuple(int(glow_hi[i] * (1 - d) + glow_lo[i] * d) for i in range(3))
        return shade(base, 1 + rnd.uniform(-0.04, 0.04))
    fill("glow", glow)

    def glass(x, y):
        if active and (x == 4 or y == 11 or (x > 4 and y == 4) or (x == 11 and y > 4)):
            return shade(TEAL, 0.55)   # faint circuit traces, lit while running
        return shade(BLACK, 1 + 0.5 * (x + y < 6) + rnd.uniform(-0.1, 0.1))
    fill("glass", glass)

    core_hi = TEAL_WHITE if active else shade(TEAL_HI, 0.8)

    def core(x, y):
        d = math.hypot(x - 7.5, y - 7.5) / 10.6
        return tuple(int(core_hi[i] * (1 - d) + TEAL_HI[i] * d * (1 if active else 0.7)) for i in range(3))
    fill("core", core)

    def socket(x, y):
        d = math.hypot(x - 7.5, y - 7.5)
        if 4.5 < d < 6: return STEEL
        if d <= 2.2: return glow_hi if active else shade(TRIM, 0.8)
        return shade(TRIM, 0.85)
    fill("socket", socket)
    return im


# ── The models ──────────────────────────────────────────────────────────────

def locomotion_core():
    """A technological pyramid: plinth, terraced pyramid with a glowing seam, a hovering gem, an arrow forward.

    Model space faces south (the block's FACING): the ship walks toward -Z, the arrow's way.
    """
    m = Mesh()
    # Plinth with a steel lip and four corner feet.
    m.box(1, 0, 1, 15, 2, 15, "panel")
    m.box(1.5, 2, 1.5, 14.5, 2.6, 14.5, "steel", skip=("-y",))
    for x, z in ((0.5, 0.5), (13, 0.5), (0.5, 13), (13, 13)):
        m.box(x, 0, z, x + 2.5, 3, z + 2.5, "trim")
    # Lower body: a four-sided frustum (corners on the diagonals, so its faces look along the axes).
    d = math.sqrt(2)
    base, waist, y0, y1 = 5.2, 3.2, 2.6, 8.2
    m.frustum(8, 8, y0, base * d, y1, waist * d, 4, "panel", rot=math.pi / 4, caps=(False, False))
    # The glowing seam, slightly inset, then the dark glass cap rising to a point short of the tip.
    m.frustum(8, 8, y1, (waist - 0.25) * d, y1 + 1, (waist - 0.45) * d, 4, "glow", rot=math.pi / 4, caps=(False, False))
    m.frustum(8, 8, y1 + 1, waist * d, 12.4, 0.9 * d, 4, "glass", rot=math.pi / 4, caps=(False, True), cap_mats=("glass", "steel"))
    # Ledges where the seam meets the body.
    m.frustum(8, 8, y1, waist * d, y1, (waist - 0.25) * d, 4, "steel", rot=math.pi / 4, caps=(False, False))
    m.frustum(8, 8, y1 + 1, (waist - 0.45) * d, y1 + 1, waist * d, 4, "steel", rot=math.pi / 4, caps=(False, False))
    # The hovering gem over the tip.
    m.gem((8, 14.3, 8), 1.25, 1.5, 4, "core", rot=math.pi / 4)
    # The way it walks (-Z): a glowing arrow on the plinth, and an eye inlaid flat on that face of the pyramid.
    m.face([(8, 2.62, 1.15), (10.4, 2.62, 2.75), (5.6, 2.62, 2.75)], "glow", (0, 1, 0))
    m.face([(8, 2.63, 2.0), (9.1, 2.63, 2.75), (6.9, 2.63, 2.75)], "trim", (0, 1, 0))
    apothem = lambda y: base + (waist - base) * (y - y0) / (y1 - y0)
    slope = (base - waist) / (y1 - y0)
    out = norm((0, slope, -1))
    face_z = lambda y: 8 - apothem(y) - 0.06
    for (xa, xb, ya, yb, mat) in ((6.9, 9.1, 3.4, 7.6, "trim"), (7.4, 8.6, 3.9, 7.1, "glow")):
        lift = 0.0 if mat == "trim" else 0.03
        m.face([(xa, ya, face_z(ya) - lift), (xb, ya, face_z(ya) - lift), (xb, yb, face_z(yb) - lift), (xa, yb, face_z(yb) - lift)], mat, out)
    # Redstone port on the back (+Z): a socket.
    m.box(6, 0.4, 14.9, 10, 1.9, 15.2, "socket")
    return m


def brain_controller():
    """A robotic arm axis: mounting plate, yoke, an actuator drum turning across the leg, glowing status ring.

    Model space faces south: the leg reaches out of +Z and down.
    """
    m = Mesh()
    # Mounting plate (the ship side) on a steel lip.
    m.box(1, 14, 1, 15, 16, 15, "panel")
    m.box(2, 13.4, 2, 14, 14, 14, "steel", skip=("+y",))
    # Yoke cheeks hanging from the plate.
    for x0 in (1.5, 12.5):
        m.box(x0, 3.4, 3, x0 + 2, 13.4, 13, "metal")
        m.box(x0 - 0.01, 10, 3.5, x0 + 2.01, 13, 12.5, "trim", skip=("+y", "-y"))
    # Actuator drum across the leg (axis X), hubs through the cheeks, glowing rings on the hub faces.
    m.cylinder("x", (0, 8, 8), 5.0, 3.5, 12.5, 16, "panel", cap_mats=("trim", "trim"))
    m.ring("x", (8, 8, 8), 5.0, 5.4, 0.55, 16, "glow")
    for xr in (5.0, 11.0):
        m.ring("x", (xr, 8, 8), 5.0, 5.25, 0.3, 16, "steel")                     # status band round the middle
    for x0, x1, face in ((0.4, 1.5, 0.4), (14.5, 15.6, 15.6)):
        m.cylinder("x", (0, 8, 8), 3.2, x0, x1, 12, "steel", cap_mats=("steel", "steel"))
        m.ring("x", (face, 8, 8), 1.4, 2.4, 0.06, 12, "glow")
    # Output collar where the leg leaves the drum: angled out and down toward +Z.
    m.box(5.5, 0.8, 9.5, 10.5, 4.5, 14.5, "trim")
    m.box(6.2, 0.1, 10.2, 9.8, 0.8, 13.8, "socket", skip=("+y",))
    # Two hydraulic lines from the plate to the collar.
    for x in (4.2, 11.8):
        m.cylinder("y", (x, 0, 13.8), 0.45, 2.5, 13.4, 6, "steel")
    return m


def humanoid_controller():
    """A hip joint: the ship plate on top, a pelvis housing, hip hubs either side and a ball socket underneath where
    the leg hangs straight down. A glowing strip marks the front (the way the robot faces), a socket the back.

    Model space faces south: the robot's front is +Z. Kept under the 74-quad standard (Locomotion Core).
    """
    m = Mesh()
    m.box(1.5, 14, 1.5, 14.5, 16, 14.5, "panel")
    m.box(2.5, 13.4, 2.5, 13.5, 14, 13.5, "steel", skip=("+y",))
    m.box(3, 6.5, 3.5, 13, 13.4, 12.5, "metal", skip=("+y",))
    # Hip hubs on the sides (axis X), like a human hip's swing axis.
    for x0, x1 in ((1.6, 3.0), (13.0, 14.4)):
        m.cylinder("x", (0, 9.5, 8), 2.4, x0, x1, 8, "steel", cap_mats=("trim", "trim"))
    # Front: a glowing strip; back: a socket.
    m.box(4.5, 9, 12.5, 11.5, 11, 13.1, "glow", skip=("-z",))
    m.box(5.5, 8.5, 2.9, 10.5, 11.5, 3.5, "socket", skip=("+z",))
    # The ball socket the leg leaves from, straight down.
    m.frustum(8, 8, 3.5, 3.6, 6.5, 4.2, 8, "trim", rot=math.pi / 8, caps=(True, False), cap_mats=("socket", "socket"))
    return m


def gyro_frame():
    """Static frame: round base, two pylons holding the outer gimbal on its X pivots."""
    m = Mesh()
    m.cylinder("y", (8, 0, 8), 7.2, 0, 1.5, 24, "panel", cap_mats=("trim", "metal"))
    m.ring("y", (8, 1.7, 8), 5.4, 6.6, 0.2, 24, "steel")
    m.cylinder("y", (8, 0, 8), 2.2, 1.5, 2.6, 12, "trim", caps=(False, True))
    for x0 in (0.4, 13.6):
        m.box(x0, 1.5, 6.6, x0 + 2, 9.2, 9.4, "metal")
        m.box(x0 + 0.3, 9.2, 6.9, x0 + 1.7, 10, 9.1, "steel")
        m.cylinder("x", (0, 8.4, 8), 1.0, x0 - 0.2, x0 + 2.2, 8, "trim")
    return m


def gyro_outer():
    """Outer gimbal: a ring in the YZ plane with its pivot stubs on X."""
    m = Mesh()
    m.ring("x", (8, 8.4, 8), 5.2, 6.2, 0.7, 28, "panel", side_mat="metal")
    m.ring("x", (8, 8.4, 8), 6.2, 6.45, 0.25, 28, "glow")
    m.cylinder("x", (0, 8.4, 8), 0.8, 2.2, 3.0, 8, "steel")
    m.cylinder("x", (0, 8.4, 8), 0.8, 13.0, 13.8, 8, "steel")
    return m


def gyro_inner():
    """Inner gimbal: a ring in the XY plane, pivoting on Z inside the outer one."""
    m = Mesh()
    m.ring("z", (8, 8.4, 8), 3.6, 4.4, 0.55, 24, "metal", side_mat="trim")
    m.ring("z", (8, 8.4, 8), 4.4, 4.62, 0.2, 24, "glow")
    m.cylinder("z", (8, 8.4, 0), 0.6, 3.3, 3.9, 6, "steel")
    m.cylinder("z", (8, 8.4, 0), 0.6, 12.1, 12.7, 6, "steel")
    return m


def gyro_core():
    """The rotor: a flywheel disc on Y with a white-hot gem at its heart."""
    m = Mesh()
    m.cylinder("y", (8, 0, 8), 2.9, 8.05, 8.75, 16, "trim", cap_mats=("metal", "metal"))
    m.ring("y", (8, 8.4, 8), 2.9, 3.15, 0.3, 16, "glow")
    m.gem((8, 8.4, 8), 1.5, 2.2, 6, "core")
    return m


def main():
    preview = "--preview" in sys.argv
    TEXTURES.mkdir(parents=True, exist_ok=True)
    # Locomotion Core (registry name gait_clock) and Brain Controller: blockstate models, idle + active sheets.
    for name, build, seed in (("gait_clock", locomotion_core, 7), ("brain_controller", brain_controller, 11),
                              ("humanoid_brain_controller", humanoid_controller, 13)):
        mesh = build()
        write_obj(mesh, name)
        sheet(seed, False).save(TEXTURES / f"{name}.png")
        sheet(seed, True).save(TEXTURES / f"{name}_active.png")
        write_model_json(name, name, name)
        write_model_json(f"{name}_active", name, f"{name}_active")
    # Advanced Gyroscope: drawn by its renderer in parts, centred on X = Z = 0 like the old mesh.
    centre = (-8, 0, -8)
    parts = {"advanced_gyroscope_frame": gyro_frame(), "advanced_gyroscope_outer": gyro_outer(),
             "advanced_gyroscope_inner": gyro_inner(), "advanced_gyroscope_core": gyro_core()}
    sheet(5, False).save(TEXTURES / "advanced_gyroscope_sheet.png")
    sheet(5, True).save(TEXTURES / "advanced_gyroscope_sheet_active.png")
    for name, mesh in parts.items():
        write_obj(mesh, name, centre)
        write_model_json(name, name, "advanced_gyroscope_sheet")
    write_model_json("advanced_gyroscope_core_active", "advanced_gyroscope_core", "advanced_gyroscope_sheet_active")
    # The item: all parts at rest in one block-space mesh.
    whole = Mesh()
    for mesh in parts.values():
        whole.faces += mesh.faces
    write_obj(whole, "advanced_gyroscope_item")
    write_model_json("advanced_gyroscope_item", "advanced_gyroscope_item", "advanced_gyroscope_sheet")
    print("[models] wrote gait_clock, brain_controller, humanoid_brain_controller, advanced_gyroscope parts")
    if preview:
        import preview_obj
        out = ROOT / "build/model_previews"
        for name, tex in (("gait_clock", "gait_clock_active"), ("brain_controller", "brain_controller_active"),
                          ("humanoid_brain_controller", "humanoid_brain_controller_active"),
                          ("advanced_gyroscope_item", "advanced_gyroscope_sheet_active")):
            preview_obj.render(MODELS / f"{name}.obj", TEXTURES / f"{tex}.png", out / f"{name}.png")


if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).parent))
    main()
