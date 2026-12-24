"""The film in Blender (Cycles). blender -b --factory-startup --python scene.py -- <art dir> <out dir> <frames: 1,5,9 or 1-40/3> <percent> <samples>"""
import math, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy, bmesh
import numpy as np
from mathutils import Matrix
import timeline as T

ART, OUT, WHICH, PERCENT, SAMPLES = sys.argv[sys.argv.index('--') + 1:]
FRAMES = []
for part in WHICH.split(','):
    span, _, step = part.partition('/')
    a, _, b = span.partition('-')
    FRAMES += range(int(a), int(b or a) + 1, int(step or 1))
FRAMES = [f for f in FRAMES if f < round(T.DUR * T.FPS)]

bpy.ops.wm.read_factory_settings(use_empty=True)
S = bpy.context.scene
S.render.engine = 'CYCLES'
S.render.fps = T.FPS
S.render.resolution_x, S.render.resolution_y, S.render.resolution_percentage = *T.SIZE, int(PERCENT)
S.render.use_persistent_data = True
S.render.use_motion_blur, S.render.motion_blur_shutter = True, 0.5
S.render.image_settings.file_format = 'PNG'
S.render.image_settings.color_depth = '16'
S.view_settings.view_transform = 'Khronos PBR Neutral'
S.view_settings.exposure = -.05
c = S.cycles
c.device, c.samples, c.use_adaptive_sampling, c.adaptive_threshold = 'CPU', int(SAMPLES), True, 0.014
c.use_denoising, c.denoiser, c.denoising_input_passes, c.denoising_prefilter = True, 'OPENIMAGEDENOISE', 'RGB_ALBEDO_NORMAL', 'ACCURATE'
c.max_bounces, c.diffuse_bounces, c.glossy_bounces, c.transmission_bounces, c.transparent_max_bounces = 16, 2, 5, 14, 12
c.sample_clamp_indirect, c.sample_clamp_direct, c.blur_glossy = 6, 0, 0.3
c.caustics_reflective = c.caustics_refractive = True

def rgb(h, k=1.0):
    v = [int(h[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    return tuple((x / 12.92 if x <= .04045 else ((x + .055) / 1.055) ** 2.4) * k for x in v) + (1,)

class Nodes:
    """Short way to write a material."""
    def __init__(self, name):
        self.m = bpy.data.materials.new(name); self.m.use_nodes = True
        self.t = self.m.node_tree; self.t.nodes.clear()
    def __call__(self, kind, sets=None, out=0, **attrs):
        n = self.t.nodes.new(kind)
        for k, v in attrs.items(): setattr(n, k, v)
        for k, v in (sets or {}).items():
            s = n.inputs[k]
            if isinstance(v, bpy.types.NodeSocket): self.t.links.new(v, s)
            else: s.default_value = v
        n_out = n.outputs[out] if n.outputs else n
        return n_out
    def math(self, op, a, b=0.0, clamp=False): return self('ShaderNodeMath', {0: a, 1: b}, operation=op, use_clamp=clamp)
    def color(self, f, a, b):
        n = self.t.nodes.new('ShaderNodeMix'); n.data_type = 'RGBA'
        for i, v in ((0, f), (6, a), (7, b)):
            if isinstance(v, bpy.types.NodeSocket): self.t.links.new(v, n.inputs[i])
            else: n.inputs[i].default_value = v
        return n.outputs[2]
    def shade(self, f, a, b): return self('ShaderNodeMixShader', {0: f, 1: a, 2: b})
    def add(self, a, b): return self('ShaderNodeAddShader', {0: a, 1: b})
    def done(self, s): self('ShaderNodeOutputMaterial', {'Surface': s}); return self.m
    def value(self, name, v=0.0):
        n = self.t.nodes.new('ShaderNodeValue'); n.name = name; n.outputs[0].default_value = v
        return n.outputs[0]

def glass(n, ior=1.46, spread=0.022, rough=0.0, tint=(1, 1, 1), lens=.86):
    """Glass that breaks light into colours: red, green and blue bend by a different amount. Lets most light through to the shadow."""
    if not spread: g = n('ShaderNodeBsdfGlass', {'Color': (*tint, 1), 'Roughness': rough, 'IOR': ior})
    else:
      parts = [n('ShaderNodeBsdfGlass', {'Color': col, 'Roughness': rough, 'IOR': ior + d}) for col, d in
             (((tint[0], 0, 0, 1), -spread), ((0, tint[1], 0, 1), 0), ((0, 0, tint[2], 1), spread))]
      g = n.add(n.add(parts[0], parts[1]), parts[2])
    way = n('ShaderNodeLayerWeight', {'Blend': .5}, out='Facing')
    k = n.math('ADD', .16, n.math('MULTIPLY', n.math('POWER', n.math('SUBTRACT', 1.0, way), 1.9), lens))
    see = n('ShaderNodeBsdfTransparent', {'Color': n('ShaderNodeCombineColor', {0: k, 1: k, 2: k})})
    return n.shade(n('ShaderNodeLightPath', out='Is Shadow Ray'), g, see)

def add(name, mesh, mat, smooth=True):
    ob = bpy.data.objects.new(name, mesh); S.collection.objects.link(ob)
    if mat: mesh.materials.append(mat)
    if smooth: mesh.polygons.foreach_set('use_smooth', [True] * len(mesh.polygons))
    return ob

def lathe(name, prof, seg=96):
    bm = bmesh.new(); rings = []
    for r, z in prof:
        rings.append([bm.verts.new((0, 0, z))] if r < 1e-5 else [bm.verts.new((r * math.cos(2 * math.pi * i / seg), r * math.sin(2 * math.pi * i / seg), z)) for i in range(seg)])
    for a, b in zip(rings, rings[1:]):
        for i in range(seg):
            j = (i + 1) % seg
            q = [a[0]] if len(a) == 1 else [a[i], a[j]]
            q = q + ([b[0]] if len(b) == 1 else [b[j], b[i]])
            bm.faces.new(q)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    me = bpy.data.meshes.new(name); bm.to_mesh(me); bm.free(); return me

def slab(name, w, h, r, z0, z1, bevel, seg=24):
    """A plate with round corners and a soft edge."""
    pts = []
    for cx, cy, a0 in ((w / 2 - r, h / 2 - r, 0), (-w / 2 + r, h / 2 - r, 90), (-w / 2 + r, -h / 2 + r, 180), (w / 2 - r, -h / 2 + r, 270)):
        for i in range(seg + 1):
            a = math.radians(a0 + 90 * i / seg); pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    bm = bmesh.new()
    lo, hi = [[bm.verts.new((x, y, z)) for x, y in pts] for z in (z0, z1)]
    bm.faces.new(hi); bm.faces.new(lo[::-1])
    for i in range(len(pts)): bm.faces.new((lo[i], lo[(i + 1) % len(pts)], hi[(i + 1) % len(pts)], hi[i]))
    if bevel:
        rim = [e for e in bm.edges if abs(e.verts[0].co.z - e.verts[1].co.z) < 1e-6]
        bmesh.ops.bevel(bm, geom=rim, offset=bevel, segments=10, profile=.5, affect='EDGES')
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    me = bpy.data.meshes.new(name); bm.to_mesh(me); bm.free(); return me

def picture(name):
    im = bpy.data.images.load(os.path.join(os.path.abspath(ART), name)); im.colorspace_settings.name = 'Non-Color'
    return im

# ---------------------------------------------------------------- the page of the app
page_im, ground_im = picture('page.png'), picture('ground.png')
LAST = (T.P[7][0], T.P[7][1], 0)
def print_of_page(name, power=(.20, .50), edge=False):
    """The page as it is printed: day and night, with the circle of dark that opens from the last note."""
    n = Nodes(name)
    pos = n('ShaderNodeNewGeometry', out='Position')
    q = n.t.nodes.new('ShaderNodeSeparateXYZ'); n.t.links.new(pos, q.inputs[0])
    uv = n('ShaderNodeCombineXYZ', {0: n.math('ADD', n.math('DIVIDE', q.outputs[0], T.W), .5), 1: n.math('ADD', n.math('DIVIDE', q.outputs[1], T.H), .5)})
    def read(im):
        x = n.t.nodes.new('ShaderNodeTexImage'); x.image = im; x.interpolation = 'Cubic'; x.extension = 'EXTEND'; n.t.links.new(uv, x.inputs[0])
        y = n.t.nodes.new('ShaderNodeSeparateColor'); n.t.links.new(x.outputs[0], y.inputs[0]); return y.outputs
    ink, hand = read(page_im)[0], read(ground_im)
    night = n.value('night')
    far = n('ShaderNodeVectorMath', {0: pos, 1: LAST}, out='Value', operation='DISTANCE')
    dark = n.math('MULTIPLY', n.math('SUBTRACT', night, far), 9.0, True)
    shade = n.math('ADD', n.math('MULTIPLY', hand[0], .62), n.math('MULTIPLY', hand[1], .80))
    day_c = n.color(ink, n.color(shade, rgb(T.YELLOW), rgb('#D98200')), rgb(T.INK))
    night_c = n.color(ink, n.color(n.math('MULTIPLY', hand[0], .17), rgb(T.INK, .35), rgb('#D97A06')), rgb(T.YELLOW, .85))
    rim = n.math('MULTIPLY', n.math('SUBTRACT', 1.0, n.math('MULTIPLY', n.math('ABSOLUTE', n.math('SUBTRACT', night, far)), 2.6), True), n.math('GREATER_THAN', night, .05))
    col = n.color(dark, day_c, night_c)
    if edge:                                    # under the thick glass, thin lines that run along the rim. The edge breaks them into streaks of light
        r0, sx, sy = 1.46, T.W / 2 + .33, T.H / 2 + .33
        ax = n.math('SUBTRACT', n.math('ABSOLUTE', q.outputs[0]), sx - r0); ay = n.math('SUBTRACT', n.math('ABSOLUTE', q.outputs[1]), sy - r0)
        px, py = n.math('MAXIMUM', ax, 0.0), n.math('MAXIMUM', ay, 0.0)
        out = n.math('ADD', n.math('SQRT', n.math('ADD', n.math('MULTIPLY', px, px), n.math('MULTIPLY', py, py))), n.math('MINIMUM', n.math('MAXIMUM', ax, ay), 0.0))
        inside = n.math('SUBTRACT', r0, out)      # distance from the rim of the slab
        band = lambda a, b: n.math('MULTIPLY', n.math('GREATER_THAN', inside, a), n.math('LESS_THAN', inside, b))
        col = n.color(band(.235, .285), n.color(band(.40, .52), col, rgb(T.PAPER)), n.color(dark, rgb(T.INK), rgb(T.YELLOW)))
    diff = n('ShaderNodeBsdfDiffuse', {'Color': col})
    glow = n.math('ADD', n.math('ADD', power[0], n.math('MULTIPLY', dark, power[1])), n.math('MULTIPLY', rim, 1.0))
    shine = n('ShaderNodeEmission', {'Color': n.color(n.math('MULTIPLY', rim, .8), col, rgb(T.PAPER)), 'Strength': glow})
    return n, n.add(diff, shine)
n, face = print_of_page('page')
page_mat = n.done(n.shade(.02, face, n('ShaderNodeBsdfGlossy', {'Color': (1, 1, 1, 1), 'Roughness': .30})))
prints = [page_mat]
add('page', slab('page', T.W, T.H, 1.15, -.02, 0, 0), page_mat, False)

def plate(name, w, h, r, z0, z1, bevel, y, ior, spread):
    """Thick glass with the page printed on its underside."""
    n = Nodes(name); clear = n.done(glass(n, ior, spread))
    n, face = print_of_page(name + ' print', (.34, .62), name == 'body'); under = n.done(face); prints.append(under)
    me = slab(name, w, h, r, z0, z1, bevel); ob = add(name, me, clear); me.materials.append(under); ob.location.y = y
    for q in me.polygons:
        flat = abs(q.normal.z) > .999
        if flat and (q.center.z < z0 + 1e-4 or name == 'body'): q.material_index, q.use_smooth = 1, False
    return ob
plate('body', T.W + .66, T.H + .66, 1.46, -.52, -.03, .17, 0, 1.5, .035)      # the page lies on a slab of glass, its edge carries the light of the page
plate('bar', 8.25, 1.75, .55, .012, .46, .17, -8.4, 1.45, .03)               # over the button
plate('plate', 5.9, 1.75, .55, .012, .46, .17, 7.98, 1.45, .03)              # over the name

# ---------------------------------------------------------------- the line of the voice: a glossy tube, shown up to where the marble is
def page_uv(n):
    q = n.t.nodes.new('ShaderNodeSeparateXYZ'); n.t.links.new(n('ShaderNodeNewGeometry', out='Position'), q.inputs[0])
    return q, n('ShaderNodeCombineXYZ', {0: n.math('ADD', n.math('DIVIDE', q.outputs[0], T.W), .5), 1: n.math('ADD', n.math('DIVIDE', q.outputs[1], T.H), .5)})
p, u = T.path(4200)
tan = np.gradient(p, axis=0); tan /= np.linalg.norm(tan, axis=1)[:, None]
length = float(np.linalg.norm(np.diff(p, axis=0), axis=1).sum())
teeth = np.abs((u * length / .52) % 2 - 1) * 2 - 1
k = np.ones(9) / 9; teeth = np.convolve(np.pad(teeth, 4, mode='edge'), k, 'valid')
z = p + np.stack([-tan[:, 1], tan[:, 0]], 1) * (teeth * .33)[:, None]
z = z[(np.abs(z[:, 0]) < T.W / 2 - .12)][::3]
cu = bpy.data.curves.new('voice', 'CURVE'); cu.dimensions = '3D'; cu.bevel_depth, cu.bevel_resolution, cu.use_fill_caps = .15, 10, True
sp = cu.splines.new('POLY'); sp.points.add(len(z) - 1); sp.points.foreach_set('co', np.column_stack([z, np.full(len(z), 0), np.ones(len(z))]).ravel()); sp.use_smooth = True
voice = bpy.data.objects.new('voice', cu); S.collection.objects.link(voice); voice.location.z, voice.scale.z = .085, .62
n = Nodes('voice'); drawn, night = n.value('drawn'), n.value('night')
nite = n.math('MULTIPLY', n.math('SUBTRACT', night, n('ShaderNodeVectorMath', {0: n('ShaderNodeNewGeometry', out='Position'), 1: LAST}, out='Value', operation='DISTANCE')), 3.0, True)
_, vuv = page_uv(n)
vt = n.t.nodes.new('ShaderNodeTexImage'); vt.image = page_im; vt.extension = 'EXTEND'; n.t.links.new(vuv, vt.inputs[0])
vs = n.t.nodes.new('ShaderNodeSeparateColor'); n.t.links.new(vt.outputs[0], vs.inputs[0])
shown = n.math('MULTIPLY', n.math('MULTIPLY', n.math('SUBTRACT', drawn, vs.outputs[2]), 90.0, True), vs.outputs[1])
enamel = n('ShaderNodeBsdfPrincipled', {'Base Color': rgb(T.INK), 'Roughness': .16, 'IOR': 1.5, 'Coat Weight': 1.0, 'Coat Roughness': .03})
neon = n('ShaderNodeEmission', {'Color': rgb(T.YELLOW), 'Strength': 1.25})
voice_mat = n.done(n.shade(shown, n('ShaderNodeBsdfTransparent', {'Color': (1, 1, 1, 1)}), n.shade(nite, enamel, neon)))
cu.materials.append(voice_mat)

# ---------------------------------------------------------------- notes: paperweights, the hand sign is printed underneath and the glass makes it larger
R, TOPZ = T.R, T.TOP
prof = [(0, .025), (R * .50, .025), (R * .93, .025)]
for a in np.linspace(-60, 0, 10)[1:]: prof.append((R * .93 + R * .07 * math.cos(math.radians(a)), .12 + .095 * math.sin(math.radians(a))))
for a in np.linspace(3, 90, 40):
    k = math.radians(a); prof.append((R * max(0, math.cos(k)) ** .90, .12 + (TOPZ - .12) * math.sin(k)))
prof[-1] = (0, TOPZ)
dome = lathe('dome', prof, 128)

domes, lamps = [], []
for i, (_, pose, x, y, _) in enumerate(T.NOTES):
    n = Nodes(f'glass{i}'); clear = n.done(glass(n, 1.46, 0))
    n = Nodes(f'note{i}')
    glow, low, nite = n.value('glow'), n.value('low'), n.value('nite')
    s = n.t.nodes.new('ShaderNodeSeparateXYZ'); n.t.links.new(n('ShaderNodeTexCoord', out='Object'), s.inputs[0])
    size = R * 1.78
    suv = n('ShaderNodeCombineXYZ', {0: n.math('ADD', n.math('DIVIDE', s.outputs[0], size), .5), 1: n.math('ADD', n.math('DIVIDE', s.outputs[1], size), .5)})
    st = n.t.nodes.new('ShaderNodeTexImage'); st.image = picture(f'sign-{pose}.png'); st.extension = 'CLIP'; st.interpolation = 'Cubic'; n.t.links.new(suv, st.inputs[0])
    sc = n.t.nodes.new('ShaderNodeSeparateColor'); n.t.links.new(st.outputs[0], sc.inputs[0])
    on = n.math('MAXIMUM', glow, low)
    rest_c = n.color(nite, rgb(T.YELLOW), rgb(T.INK, .8))
    lit_c = n.color(n.math('GREATER_THAN', low, .02), n.color(nite, rgb(T.PAPER), rgb(T.YELLOW)), rgb(T.SKY))
    ground = n.color(on, rest_c, lit_c)
    hand_c = n.color(n.math('MULTIPLY', nite, n.math('SUBTRACT', 1.0, on, True)), rgb(T.INK), rgb(T.YELLOW))
    cuff_c = n.color(on, rgb(T.PAPER), hand_c)
    # A thin ring of ink at the edge of the print. The glass pulls it up into a dark rim, so a clear note stands out from the page.
    away = n.math('SQRT', n.math('ADD', n.math('MULTIPLY', s.outputs[0], s.outputs[0]), n.math('MULTIPLY', s.outputs[1], s.outputs[1])))
    ring = n.math('MULTIPLY', n.math('SUBTRACT', away, R * .745), 60.0, True)
    ground = n.color(ring, ground, n.color(nite, rgb(T.INK), n.color(on, rgb('#A85A00'), rgb(T.INK))))
    c1 = n.color(sc.outputs[0], ground, hand_c); c2 = n.color(sc.outputs[1], c1, cuff_c)
    power = n.math('ADD', .20, n.math('MULTIPLY', on, n.math('ADD', n.math('SUBTRACT', .62, n.math('MULTIPLY', low, .15)), n.math('MULTIPLY', nite, .42))))
    card = n.done(n.add(n('ShaderNodeBsdfDiffuse', {'Color': c2}), n('ShaderNodeEmission', {'Color': c2, 'Strength': power})))
    me = dome.copy(); d = add(f'note{i}', me, clear); me.materials.append(card)
    for q in me.polygons:
        if q.center.z < .03: q.material_index, q.use_smooth = 1, False
    d.location = (x, y, 0); domes.append((d, n.t))
    L = bpy.data.lights.new(f'lamp{i}', 'POINT'); L.shadow_soft_size = .4; L.energy = 0
    lo = bpy.data.objects.new(f'lamp{i}', L); lo.location = (x, y, TOPZ + .8); lo.visible_camera = lo.visible_transmission = lo.visible_glossy = False
    S.collection.objects.link(lo); lamps.append(L)

# ---------------------------------------------------------------- marble
bm = bmesh.new(); bmesh.ops.create_uvsphere(bm, u_segments=128, v_segments=64, radius=T.BALL)
me = bpy.data.meshes.new('ball'); bm.to_mesh(me); bm.free()
n = Nodes('ball'); ball = add('ball', me, n.done(glass(n, 1.5, .020, lens=1.12)))

# ---------------------------------------------------------------- light: soft boxes that only the glass and the page can see
def box(name, at, to, w, h, watt, color=(1, 1, 1)):
    L = bpy.data.lights.new(name, 'AREA'); L.shape = 'RECTANGLE'; L.size, L.size_y, L.energy, L.color = w, h, watt, color
    ob = bpy.data.objects.new(name, L); S.collection.objects.link(ob); ob.visible_camera = False
    d = np.array(at, float) - np.array(to, float); d /= np.linalg.norm(d)
    r = np.cross([0, 0, 1.0], d); r /= np.linalg.norm(r); u = np.cross(d, r)
    ob.matrix_world = Matrix(((r[0], u[0], d[0], at[0]), (r[1], u[1], d[1], at[1]), (r[2], u[2], d[2], at[2]), (0, 0, 0, 1)))
    return L
DAY = (4700, 800, 900)
key = box('key', (-12.5, 8.5, 11.5), (0, 1, 0), 2.0, 2.0, DAY[0], (1, .96, .90))
strip = box('strip', (13, 3, 9), (0, 0, 0), 1.6, 18, DAY[1], (.92, .96, 1))
back = box('back', (0, 21, 7), (0, 2, 0), 14, 2.2, DAY[2])
W = bpy.data.worlds.new('w'); S.world = W; W.use_nodes = True
wn = W.node_tree; bg = wn.nodes['Background']
lp, mx, gl, out = wn.nodes.new('ShaderNodeLightPath'), wn.nodes.new('ShaderNodeMixShader'), wn.nodes.new('ShaderNodeBackground'), wn.nodes['World Output']
bg.inputs[0].default_value = (.045, .045, .048, 1); gl.inputs[0].default_value = (0, 0, 0, 1)
wn.links.new(lp.outputs['Is Camera Ray'], mx.inputs[0]); wn.links.new(bg.outputs[0], mx.inputs[1]); wn.links.new(gl.outputs[0], mx.inputs[2]); wn.links.new(mx.outputs[0], out.inputs[0])

# ---------------------------------------------------------------- camera
cam_d = bpy.data.cameras.new('cam'); cam = bpy.data.objects.new('cam', cam_d); S.collection.objects.link(cam); S.camera = cam
cam_d.sensor_fit, cam_d.sensor_width, cam_d.lens = 'HORIZONTAL', 24, 22 if T.WIDE else 50
if T.WIDE: cam_d.shift_x, cam_d.shift_y = .15, -.065
cam_d.clip_end = 300
cam_d.dof.use_dof, cam_d.dof.aperture_blades = True, 0
cam.rotation_mode = 'QUATERNION'

# ---------------------------------------------------------------- every frame gets its own keys, with a neighbour on each side for the motion blur
want = sorted({g for f in FRAMES for g in (f - 1, f, f + 1)})
prev = None
def key_value(tree, name, v, f):
    s = tree.nodes[name].outputs[0]; s.default_value = v; s.keyframe_insert('default_value', frame=f)
for f in want:
    t = max(0, f / T.FPS)
    ball.location = T.marble(t); ball.keyframe_insert('location', frame=f)
    p, r, u, fw, focus, blur = T.camera(t)
    q = Matrix(((r[0], u[0], -fw[0]), (r[1], u[1], -fw[1]), (r[2], u[2], -fw[2]))).to_quaternion()
    if prev and prev.dot(q) < 0: q.negate()
    prev = q.copy()
    cam.location, cam.rotation_quaternion = p, q
    cam.keyframe_insert('location', frame=f); cam.keyframe_insert('rotation_quaternion', frame=f)
    cam_d.dof.focus_distance, cam_d.dof.aperture_fstop = focus, cam_d.lens / 2000 / blur
    cam_d.dof.keyframe_insert('focus_distance', frame=f); cam_d.dof.keyframe_insert('aperture_fstop', frame=f)
    key_value(voice_mat.node_tree, 'drawn', T.drawn(t), f); key_value(voice_mat.node_tree, 'night', T.night(t), f)
    for m in prints: key_value(m.node_tree, 'night', T.night(t), f)
    lvl = T.mix(.045, .025, T.smooth((t - T.NIGHT) / .7)); bg.inputs[0].default_value = (lvl, lvl, lvl * 1.06, 1); bg.inputs[0].keyframe_insert('default_value', frame=f)
    dim = T.smooth((t - T.NIGHT) / .7)
    for L, e, left in zip((key, strip, back), DAY, (.07, .55, .55)):
        L.energy = e * T.mix(1, left, dim); L.keyframe_insert('energy', frame=f)
    for i, (d, tree) in enumerate(domes):
        d.scale.z = T.squash(i, t); d.keyframe_insert('scale', frame=f)
        g, low = T.glow(i, t), T.too_low(t) if i == 5 else 0.0
        reach = float(np.linalg.norm(T.P[i] - T.P[7]))
        dark_here = T.smooth((T.night(t) - reach) / 1.0)
        for k, v in (('glow', g), ('low', low), ('nite', dark_here)): key_value(tree, k, v, f)
        L = lamps[i]; L.energy = 26 * g * (.5 + dark_here * 1.3) + 22 * low
        L.color = rgb(T.SKY)[:3] if low > .02 else (rgb(T.YELLOW)[:3] if dark_here > .5 else (1, .93, .80))
        L.keyframe_insert('energy', frame=f); L.keyframe_insert('color', frame=f)
for a in bpy.data.actions:
    for fc in a.fcurves:
        for k in fc.keyframe_points: k.interpolation = 'LINEAR'

os.makedirs(OUT, exist_ok=True)
for f in FRAMES:
    S.frame_set(f)
    S.render.filepath = os.path.join(os.path.abspath(OUT), f'{f:04d}.png')
    bpy.ops.render.render(write_still=True)
