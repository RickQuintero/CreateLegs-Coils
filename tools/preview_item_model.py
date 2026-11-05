"""Write a 3D preview page for a JSON item model (opens in any browser).

    python tools/preview_item_model.py [model_name] [out.html]      default: coil_weapon

Open with #single for one large 3/4 view (the website render). Otherwise shows the model three ways: a plain 3/4 view, the inventory slot (display.gui) and an approximation of the
first-person view (display.firstperson_righthand placed at the vanilla hand anchor with a 70° camera), applying
display transforms the way Minecraft does: translate, rotate X·Y·Z, scale, then centre the model.
"""
import base64
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
A = ROOT / "src/main/resources/assets/aeronautics_ik"


def main():
    name = sys.argv[1] if len(sys.argv) > 1 else "coil_weapon"
    out = Path(sys.argv[2]) if len(sys.argv) > 2 else ROOT / f"build/{name}_preview.html"
    out.parent.mkdir(parents=True, exist_ok=True)
    model = json.loads((A / f"models/item/{name}.json").read_text(encoding="utf-8"))
    tex_ref = model["textures"]["0"].split(":")[1]
    tex = "data:image/png;base64," + base64.b64encode((A / f"textures/{tex_ref}.png").read_bytes()).decode()
    out.write_text(TEMPLATE.replace("__MODEL__", json.dumps(model)).replace("__TEX__", tex), encoding="utf-8")
    print(f"[preview] wrote {out}")


TEMPLATE = r"""<!doctype html><html><head><meta charset="utf-8"><title>item preview</title>
<style>html,body{margin:0;background:#222;font:13px system-ui;color:#ddd}#row{display:flex}.v{position:relative}
.v span{position:absolute;left:8px;top:6px}</style></head><body><div id="row"></div>
<script src="https://cdnjs.cloudflare.com/ajax/libs/three.js/r128/three.min.js"></script>
<script>
const M = __MODEL__, DEG = Math.PI / 180;
const tex = new THREE.TextureLoader().load("__TEX__"); tex.magFilter = tex.minFilter = THREE.NearestFilter;
const ts = (M.texture_size || [16, 16])[0];
function faceMat(glow) {
  return glow ? new THREE.MeshBasicMaterial({ map: tex })
              : new THREE.MeshLambertMaterial({ map: tex });
}
function buildModel() {   // returns a group in block units (1 = 16 px), model origin at (0,0,0)
  const g = new THREE.Group();
  for (const el of M.elements) {
    const [x0, y0, z0] = el.from, [x1, y1, z1] = el.to;
    const geo = new THREE.BoxGeometry((x1 - x0) / 16, (y1 - y0) / 16, (z1 - z0) / 16);
    const uv = geo.attributes.uv;
    ["east", "west", "up", "down", "south", "north"].forEach((f, i) => {
      const r = el.faces[f].uv.map(v => v / 16);
      [[r[0], 1 - r[1]], [r[2], 1 - r[1]], [r[0], 1 - r[3]], [r[2], 1 - r[3]]].forEach((p, k) => uv.setXY(i * 4 + k, p[0], p[1]));
    });
    const mesh = new THREE.Mesh(geo, faceMat(!!el.neoforge_data));
    mesh.position.set((x0 + x1) / 32, (y0 + y1) / 32, (z0 + z1) / 32);
    if (el.rotation) {
      const o = el.rotation.origin.map(v => v / 16), holder = new THREE.Group();
      holder.position.set(...o);
      mesh.position.sub(new THREE.Vector3(...o));
      holder.rotation[el.rotation.axis] = el.rotation.angle * DEG;
      holder.add(mesh); g.add(holder);
    } else g.add(mesh);
  }
  return g;
}
// Minecraft display transform: translate(t/16) · rotationXYZ(r) · scale(s) · translate(-0.5)
function displayed(name) {
  const d = (M.display || {})[name] || {}, t = d.translation || [0,0,0], r = d.rotation || [0,0,0], s = d.scale || [1,1,1];
  const outer = new THREE.Group(); outer.position.set(t[0]/16, t[1]/16, t[2]/16);
  const rot = new THREE.Group(); rot.quaternion.setFromEuler(new THREE.Euler(r[0]*DEG, r[1]*DEG, r[2]*DEG, "XYZ"));
  const sc = new THREE.Group(); sc.scale.set(...s);
  const m = buildModel(); m.position.set(-0.5, -0.5, -0.5);
  sc.add(m); rot.add(sc); outer.add(rot); return outer;
}
function view(w, h, label, setup) {
  const r = new THREE.WebGLRenderer({ antialias: true, preserveDrawingBuffer: true }); r.setSize(w, h);
  const scene = new THREE.Scene(); scene.background = new THREE.Color(0x8fa7bf);
  scene.add(new THREE.AmbientLight(0xffffff, 0.55));
  const sun = new THREE.DirectionalLight(0xffffff, 0.75); sun.position.set(-0.4, 1, 0.8); scene.add(sun);
  const cam = setup(scene, w / h);
  const div = document.createElement("div"); div.className = "v"; div.appendChild(r.domElement);
  const sp = document.createElement("span"); sp.textContent = label; div.appendChild(sp);
  document.getElementById("row").appendChild(div);
  const draw = () => r.render(scene, cam); draw(); setInterval(draw, 300);
}
if (location.hash === "#single") {   // one large 3/4 view, used for the website render
  view(innerWidth, innerHeight, "", (scene, a) => {
    scene.background = new THREE.Color(0x1a1a1a);
    const m = buildModel(); m.position.set(-0.5, -0.5, -0.8); scene.add(m);
    const c = new THREE.PerspectiveCamera(30, a, 0.01, 50); c.position.set(-2.6, 1.3, -1.9); c.lookAt(0, -0.05, 0.05); return c;
  });
  throw "single";
}
const W = Math.floor(innerWidth / 3), H = innerHeight;
view(W, H, "Model (3/4 view)", (scene, a) => {
  const m = buildModel(); m.position.set(-0.5, -0.5, -0.5); scene.add(m);
  const c = new THREE.PerspectiveCamera(35, a, 0.01, 50); c.position.set(-2.2, 1.3, -1.2); c.lookAt(0, 0, 0.3); return c;
});
view(W, H, "Inventory slot (gui)", (scene, a) => {
  scene.background = new THREE.Color(0x8b8b8b);
  const slot = new THREE.Mesh(new THREE.PlaneGeometry(1, 1), new THREE.MeshBasicMaterial({ color: 0x6f6f6f }));
  slot.position.z = -2; scene.add(slot); scene.add(displayed("gui"));
  const c = new THREE.OrthographicCamera(-0.9 * a, 0.9 * a, 0.9, -0.9, 0.01, 10); c.position.set(0, 0, 3); return c;
});
view(W, H, "First person (approx.)", (scene, a) => {
  const hand = new THREE.Group(); hand.position.set(0.56, -0.52, -0.72); hand.add(displayed("firstperson_righthand"));
  scene.add(hand);
  const cross = new THREE.Mesh(new THREE.RingGeometry(0.004, 0.007, 16), new THREE.MeshBasicMaterial({ color: 0xffffff }));
  cross.position.set(0, 0, -0.5); scene.add(cross);
  const c = new THREE.PerspectiveCamera(70, a, 0.05, 50); c.position.set(0, 0, 0); c.lookAt(0, 0, -1); return c;
});
</script></body></html>"""

if __name__ == "__main__":
    main()
