"""Render an OBJ block model to a PNG (three views), to check a model without starting the game.

    python tools/preview_obj.py model.obj texture.png out.png

Faces are drawn back-to-front, lit by one light, coloured by their texture. A face whose stored normal disagrees with
its winding (it would be culled from the wrong side in game) is drawn magenta, so inverted faces stand out.
"""
import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw


def load(obj):
    vs, vts, vns, faces = [], [], [], []
    for line in Path(obj).read_text(encoding="utf-8").splitlines():
        p = line.split()
        if not p:
            continue
        if p[0] == "v": vs.append(tuple(map(float, p[1:4])))
        elif p[0] == "vt": vts.append(tuple(map(float, p[1:3])))
        elif p[0] == "vn": vns.append(tuple(map(float, p[1:4])))
        elif p[0] == "f":
            idx = [tuple(int(x) - 1 for x in q.split("/")) for q in p[1:]]
            faces.append(([vs[i[0]] for i in idx], [vts[i[1]] for i in idx], vns[idx[0][2]]))
    return faces


def rot(p, yaw, pitch):
    x, y, z = p
    x, z = x * math.cos(yaw) - z * math.sin(yaw), x * math.sin(yaw) + z * math.cos(yaw)
    y, z = y * math.cos(pitch) - z * math.sin(pitch), y * math.sin(pitch) + z * math.cos(pitch)
    return x, y, z


def view(faces, tex, yaw, pitch, size):
    img = Image.new("RGB", (size, size), (34, 36, 40))
    d = ImageDraw.Draw(img)
    tw, th = tex.size
    pts_all = [p for f in faces for p in f[0]]
    cx = sum(p[0] for p in pts_all) / len(pts_all)
    cy = sum(p[1] for p in pts_all) / len(pts_all)
    cz = sum(p[2] for p in pts_all) / len(pts_all)
    scale = size * 0.55
    light = (0.45, 0.8, 0.4)
    drawn = []
    for pts, uvs, n in faces:
        q = [rot((p[0] - cx, p[1] - cy, p[2] - cz), yaw, pitch) for p in pts]
        nn = rot(n, yaw, pitch)
        if nn[2] >= 0:       # camera looks along -Z (from +Z): faces must point toward +Z... after rotation, toward viewer = -z
            pass
        # Screen winding vs stored normal: both must face the camera for the face to be seen.
        a, b, c = q[0], q[1], q[2]
        wz = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])   # >0: counter-clockwise on screen
        facing = nn[2] > 1e-6
        if not facing and wz <= 0:
            continue                                                         # back face, correctly culled
        u = sum(t[0] for t in uvs) / len(uvs)
        v = sum(t[1] for t in uvs) / len(uvs)
        r, g, bl = tex.getpixel((min(tw - 1, int(u * tw)), min(th - 1, int(v * th))))[:3]
        k = 0.42 + 0.58 * max(0.0, nn[0] * light[0] + nn[1] * light[1] + nn[2] * light[2])
        colour = (int(r * k), int(g * k), int(bl * k))
        if facing != (wz > 0):
            colour = (255, 0, 255)                                           # normal and winding disagree
        depth = sum(p[2] for p in q) / len(q)
        drawn.append((depth, [(size / 2 + p[0] * scale, size / 2 - p[1] * scale) for p in q], colour))
    for _, poly, colour in sorted(drawn, key=lambda t: t[0]):
        d.polygon(poly, fill=colour)
    return img


def render(obj, texture, out):
    faces = load(obj)
    tex = Image.open(texture).convert("RGBA")
    size = 360
    views = [(math.radians(35), math.radians(28)), (math.radians(215), math.radians(28)), (math.radians(125), math.radians(-20))]
    strip = Image.new("RGB", (size * len(views), size))
    for i, (yaw, pitch) in enumerate(views):
        strip.paste(view(faces, tex, yaw, pitch, size), (i * size, 0))
    Path(out).parent.mkdir(parents=True, exist_ok=True)
    strip.save(out)
    bad = 0
    for pts, _, n in faces:
        a, b, c = pts[0], pts[1], pts[2]
        g = ((b[1] - a[1]) * (c[2] - a[2]) - (b[2] - a[2]) * (c[1] - a[1]),
             (b[2] - a[2]) * (c[0] - a[0]) - (b[0] - a[0]) * (c[2] - a[2]),
             (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]))
        if g[0] * n[0] + g[1] * n[1] + g[2] * n[2] < 0:
            bad += 1
    print(f"[preview] {Path(out).name}: {len(faces)} faces, {bad} wound against their normal")


if __name__ == "__main__":
    render(sys.argv[1], sys.argv[2], sys.argv[3])
