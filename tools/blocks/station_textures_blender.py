"""Station fitting and wall tile textures, modelled in Blender and rendered straight down on to a 16 by 16 plane.

    blender -b --factory-startup -P tools/blocks/station_textures_blender.py -- <out folder> [name...]

Every texture is a small relief: tiles with rounded, glazed edges, raised studs, keys, type. One sun from the top left and an even
sky light it, set so that a flat face keeps its own colour. `station_textures.py` runs this, shrinks the renders and writes them
into the mod. Coordinates are a texture's own: x to the right and y down, both 0 to 16; z towards the viewer.
"""
import math
import os
import random
import sys

import bpy
import numpy as np

ARGS = sys.argv[sys.argv.index("--") + 1:]
OUT, WANTED = ARGS[0], ARGS[1:]
SIZE = 256
LARGE = {"tower_clock_dial": 512}
FONT = os.path.join(bpy.utils.system_resource("DATAFILES"), "fonts", "Inter.woff2")

NAVY = (20, 46, 92)
WHITE = (240, 242, 243)
INK = (30, 36, 46)


def linear(c):
    return tuple(((v / 255) / 12.92 if v / 255 <= .04045 else ((v / 255 + .055) / 1.055) ** 2.4) for v in c)


def tint(c, d):
    return tuple(max(0, min(255, v + d)) for v in c)


def reset(size=SIZE):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    s.render.engine = "CYCLES"
    s.cycles.samples = 48
    s.cycles.use_denoising = False
    s.cycles.max_bounces = 3
    s.render.threads_mode = "FIXED"
    s.render.threads = 3
    s.render.resolution_x = s.render.resolution_y = size
    s.view_settings.view_transform = "Standard"
    s.render.image_settings.file_format = "PNG"
    w = bpy.data.worlds.new("sky")
    s.world = w
    w.use_nodes = True
    w.node_tree.nodes["Background"].inputs[0].default_value = (1, 1, 1, 1)
    w.node_tree.nodes["Background"].inputs[1].default_value = .5
    light = bpy.data.objects.new("sun", bpy.data.lights.new("sun", "SUN"))
    light.rotation_euler = (math.radians(-38), math.radians(-38), 0)
    light.data.angle = math.radians(12)
    light.data.energy = .5 * math.pi / math.cos(math.radians(38)) ** 2
    s.collection.objects.link(light)
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
    cam.data.type = "ORTHO"
    cam.data.ortho_scale = 16
    cam.location = (8, -8, 40)
    s.collection.objects.link(cam)
    s.camera = cam


def material(colour, rough=.85, gloss=0, glow=False, image=None):
    m = bpy.data.materials.new("m")
    m.use_nodes = True
    t = m.node_tree
    n = t.nodes["Principled BSDF"]
    if glow:
        t.nodes.remove(n)
        e = t.nodes.new("ShaderNodeEmission")
        e.inputs[0].default_value = (*linear(colour), 1)
        t.links.new(e.outputs[0], t.nodes["Material Output"].inputs[0])
        return m
    n.inputs["Base Color"].default_value = (*linear(colour), 1)
    n.inputs["Roughness"].default_value = rough
    n.inputs["Specular IOR Level"].default_value = gloss
    if image is not None:
        i = t.nodes.new("ShaderNodeTexImage")
        i.image = image
        i.interpolation = "Closest"
        c = t.nodes.new("ShaderNodeTexCoord")
        t.links.new(c.outputs["UV"], i.inputs[0])
        t.links.new(i.outputs[0], n.inputs["Base Color"])
    return m


def box(x0, y0, x1, y1, z0, z1, colour, bevel=0, segments=3, **look):
    bpy.ops.mesh.primitive_cube_add(size=1, location=((x0 + x1) / 2, -(y0 + y1) / 2, (z0 + z1) / 2))
    o = bpy.context.object
    o.scale = (x1 - x0, y1 - y0, z1 - z0)
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if bevel:
        b = o.modifiers.new("bevel", "BEVEL")
        b.width = bevel
        b.segments = segments
        bpy.ops.object.shade_smooth()
    o.data.materials.append(material(colour, **look))
    return o


def disc(x, y, r, z0, z1, colour, bevel=0, **look):
    bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=r, depth=z1 - z0, location=(x, -y, (z0 + z1) / 2))
    o = bpy.context.object
    if bevel:
        b = o.modifiers.new("bevel", "BEVEL")
        b.width = bevel
        b.segments = 4
    o.data.materials.append(material(colour, **look))
    return o


def text(words, x, y, size, colour, z=.4, align="LEFT", stretch=1, heavy=.012):
    """Type with its middle at height `y`; `size` is the height of a capital."""
    d = bpy.data.curves.new("t", "FONT")
    d.body = words
    d.font = bpy.data.fonts.load(FONT, check_existing=True)
    d.size = size / .73
    d.align_x = align
    d.offset = heavy * size
    o = bpy.data.objects.new("t", d)
    o.location = (x, -y - size / 2, z)
    o.scale = (stretch, 1, 1)
    d.materials.append(material(colour, glow=True))
    bpy.context.scene.collection.objects.link(o)
    return o


def line(points, wide, colour, z=.3):
    d = bpy.data.curves.new("l", "CURVE")
    d.dimensions = "3D"
    d.bevel_depth = wide / 2
    s = d.splines.new("POLY")
    s.points.add(len(points) - 1)
    for p, (x, y) in zip(s.points, points):
        p.co = (x, -y, 0, 1)
    o = bpy.data.objects.new("l", d)
    o.location.z = z
    o.scale.z = .05
    d.materials.append(material(colour, glow=True))
    bpy.context.scene.collection.objects.link(o)


def grain(colour, seed, fine, broad=0, streak=0, size=64):
    """A sheet whose tone varies a little and which repeats without a seam: fine speckle, soft clouds, vertical brush strokes."""
    r = np.random.default_rng(seed)

    def soft(a, n, axes=(0, 1)):
        for _ in range(n):
            for ax in axes:
                a = (np.roll(a, 1, ax) + a * 2 + np.roll(a, -1, ax)) / 4
        return a / a.std()

    v = r.normal(size=(size, size)) * fine
    if broad:
        v += soft(r.normal(size=(size, size)), 60) * broad
    if streak:
        v += np.repeat(r.normal(size=(1, size)), size, 0) * streak * .5 + soft(r.normal(size=(size, size)), 80, (0,)) * streak
    px = np.ones((size, size, 4), np.float32)
    px[..., :3] = np.clip((np.array(colour) + (v - v.mean())[..., None]) / 255, 0, 1)
    i = bpy.data.images.new("grain", size, size)
    i.pixels.foreach_set(px.ravel())
    return i


def sheet(colour, seed=1, fine=1.2, broad=0, streak=0):
    box(-2, -2, 18, 18, -1, 0, colour)
    bpy.ops.mesh.primitive_plane_add(size=16, location=(8, -8, .001))
    bpy.context.object.data.materials.append(material(colour, image=grain(colour, seed, fine, broad, streak)))


def tiles(colour, across, down, grout, seed, gap=.34, tone=7, bond=False):
    """Glazed tiles on a bed of grout, their edges rounded; the pattern goes on past the texture's edges so that it repeats."""
    r = random.Random(seed)
    sheet(grout, seed, 2.5)
    w, h = 16 / across, 16 / down
    tones = {(a, b): r.uniform(-tone, tone) for a in range(across) for b in range(down)}
    for b in range(-1, down + 1):
        for a in range(-1, across + 1):
            shift = w / 2 if bond and b % 2 else 0
            c = tint(colour, tones[a % across, b % down])
            box(a * w + gap / 2 + shift, b * h + gap / 2, (a + 1) * w - gap / 2 + shift, (b + 1) * h - gap / 2, -.4, .42, c, bevel=.34, rough=.22, gloss=.35)


# Materials

def steel():
    sheet((163, 168, 172), 3, .9, .8, 3.2)


def steel_dark():
    sheet((62, 67, 72), 4, 1.5, 1.4)


def live_body():
    sheet((49, 53, 58), 5, 1.6, 1.0)


def sign_charcoal():
    sheet((45, 48, 53), 6, .7, .9)


def tvm_body():
    sheet((197, 202, 205), 7, 1.0, 1.1)


def pendant_shade():
    sheet((34, 74, 60), 8, .6, .8)
    box(-1, 0, 17, 2.2, 0, .02, (48, 92, 76), rough=.3)
    box(-1, 14.6, 17, 17, 0, .02, (24, 52, 42))
    box(-1, 13.9, 17, 14.6, 0, .25, (196, 172, 112), bevel=.1, rough=.35)


def stair_tread():
    sheet((82, 87, 92), 9, 1.4, 1.2)
    for a in range(-1, 9):
        for b in range(-1, 9):
            o = box(-1.3, -.34, 1.3, .34, -.2, .34, (112, 118, 123), bevel=.3, segments=4, rough=.4, gloss=.3)
            o.location = (a * 2 + 1, -(b * 2 + 1), .05)
            o.rotation_euler.z = math.radians(45 if (a + b) % 2 else -45)


def metro_ochre_tile():
    tiles((190, 128, 52), 4, 4, (122, 104, 84), 11, tone=9)


def metro_blue_grey_tile():
    tiles((94, 120, 140), 2, 4, (150, 154, 156), 12, bond=True)


def metro_tile_cream():
    tiles((228, 221, 200), 2, 4, (168, 160, 146), 13, tone=5, bond=True)


def metro_tile_blue():
    tiles((38, 88, 172), 4, 2, (186, 186, 182), 14)


def metro_tile_green():
    tiles((32, 122, 74), 4, 2, (186, 186, 182), 15)


def metro_tile_orange():
    tiles((222, 106, 34), 4, 2, (186, 186, 182), 16)


def metro_tile_yellow():
    tiles((232, 184, 38), 4, 2, (186, 186, 182), 17)


def metro_tactile_edge_top():
    sheet((120, 119, 114), 18, 3)
    box(-1, -1, 17, 1.9, -.5, .22, (238, 238, 232), bevel=.12)
    box(-1, 2.0, 17, 5.6, -.5, .18, (222, 172, 32), bevel=.1)
    for a in range(-1, 9):
        for b in range(2):
            disc(a * 2 + 1, 2.9 + b * 1.8, .56, 0, .52, (236, 188, 46), bevel=.26, rough=.5)
    stone = grain((160, 159, 153), 19, 5, 2.5)
    for a in range(-1, 3):
        o = box(a * 8 + .14, 5.86, a * 8 + 7.86, 15.86, -.5, .2, (160, 159, 153), bevel=.12)
        bpy.ops.mesh.primitive_plane_add(size=1, location=(a * 8 + 4, -10.86, .205))
        p = bpy.context.object
        p.scale = (7.4, 9.7, 1)
        p.data.materials.append(material((160, 159, 153), image=stone))


# The ticket machine. Its faces are far wider than high, so type is drawn narrow here and comes out right on the block

def tvm_header():
    """14 by 3.5 sixteenths on the block: a shape here is four times as wide there."""
    box(-1, -1, 17, 17, -1, 0, (24, 70, 142), glow=True)
    box(-1, 13.6, 17, 17, 0, .1, (246, 190, 44), glow=True)
    # a ticket with its torn notches and stub
    box(1.0, 2.6, 4.0, 11.4, .1, .2, WHITE, glow=True)
    for y in (2.6, 11.4):
        o = disc(3.05, y, 1, .2, .3, (24, 70, 142), glow=True)
        o.scale = (.3, 1.2, 1)
    box(2.96, 4.6, 3.14, 9.4, .2, .3, (24, 70, 142), glow=True)
    text("Tickets", 5.0, 7, 7.4, WHITE, stretch=.27, heavy=.03)
    text("Cards", 15.2, 7, 4.6, (176, 204, 238), align="RIGHT", stretch=.27, heavy=.02)


def tvm_screen():
    """11 by 9 on the block."""
    s = .84
    box(-1, -1, 17, 17, -1, 0, (12, 15, 20), glow=True)
    box(.5, .6, 15.5, 15.4, 0, .1, (236, 240, 244), glow=True)
    box(.5, .6, 15.5, 3.5, .1, .2, NAVY, glow=True)
    text("Buy a ticket", 1.2, 2.05, 1.25, WHITE, stretch=s, heavy=.02)
    text("10:24", 14.8, 2.05, 1.1, (190, 206, 228), align="RIGHT", stretch=s)
    for n, (a, b) in enumerate((("City", "2.40"), ("Airport", "6.80"), ("Harbour", "3.10"))):
        y = 4.3 + n * 2.5
        box(1.1, y, 9.9, y + 2.1, .1, .2, (24, 92, 176) if n else (242, 182, 36), glow=True)
        text(a, 1.6, y + 1.05, 1.05, INK if not n else WHITE, stretch=s, heavy=.02)
        text(b, 9.5, y + 1.05, 1.05, INK if not n else WHITE, align="RIGHT", stretch=s)
    box(10.5, 4.3, 14.9, 11.4, .1, .2, (212, 220, 228), glow=True)
    line([(11.4, 10.3), (11.4, 7.8), (14, 5.4)], .38, (206, 48, 48))
    line([(11.0, 6.2), (14.2, 9.4)], .38, (30, 130, 78))
    for x, y in ((11.4, 10.3), (12.4, 7.0), (14, 5.4), (11.0, 6.2), (14.2, 9.4)):
        disc(x, y, .42, .42, .5, INK, glow=True)
        disc(x, y, .22, .5, .55, WHITE, glow=True)
    box(1.1, 12.4, 7.0, 14.6, .1, .2, (206, 60, 52), glow=True)
    text("Cancel", 4.05, 13.5, 1.05, WHITE, align="CENTER", stretch=s, heavy=.02)
    box(8.3, 12.4, 14.9, 14.6, .1, .2, (34, 140, 82), glow=True)
    text("Pay", 11.6, 13.5, 1.05, WHITE, align="CENTER", stretch=s, heavy=.02)


def tvm_keypad():
    """10 by 4 on the block: keys on the left, the contactless reader, the card slot."""
    sheet((38, 42, 48), 20, 1)
    for a in range(3):
        for b in range(4):
            c = ((198, 60, 52), (236, 186, 52), (50, 150, 88))[a] if b == 3 else (212, 216, 218)
            box(.8 + a * 1.55, 1.3 + b * 3.5, 2.05 + a * 1.55, 4.1 + b * 3.5, 0, .4, c, bevel=.14, rough=.5)
    box(6.1, 1.4, 10.6, 14.6, 0, .35, (22, 66, 134), bevel=.2, rough=.4)
    for n in range(3):
        r = 1.0 + n * .75
        line([(7.0 + r * math.cos(t) * .9, 8 + r * math.sin(t) * 2.3) for t in [math.radians(d) for d in range(-52, 53, 8)]], .42, WHITE, .5)
    box(11.6, 2.2, 15.2, 13.8, 0, .3, (120, 126, 132), bevel=.2, rough=.4)
    box(12.2, 6.8, 14.6, 9.2, .3, .32, (8, 9, 11), glow=True)
    disc(13.4, 4.4, .42, .3, .5, (72, 214, 118), glow=True)


def tvm_slot():
    """9 by 3.5 on the block, from the middle half of the texture: the tray tickets and change fall into."""
    box(-1, -1, 17, 17, -3, -2.6, (16, 18, 21))
    for y0, y1 in ((-1, 4.7), (11.3, 17)):
        box(-1, y0, 17, y1, -2.6, .3, (150, 156, 161), bevel=.25, rough=.35)
    for x0, x1 in ((-1, .5), (15.5, 17)):
        box(x0, -1, x1, 17, -2.6, .3, (150, 156, 161), rough=.35)
    o = box(2.0, 6.6, 5.2, 9.8, -2.5, -2.3, (246, 226, 190), glow=True)
    o.rotation_euler.z = math.radians(5)
    box(2.4, 7.3, 4.8, 7.9, -2.3, -2.2, (208, 92, 40), glow=True)
    text("TICKETS", 14.6, 8.1, 1.7, (150, 158, 166), z=-2, align="RIGHT", stretch=.42)


# Screens, posters and signs

def live_screen():
    box(-1, -1, 17, 17, -1, 0, (9, 11, 15), glow=True)
    for a in range(32):
        for b in range(32):
            box(a * .5 + .1, b * .5 + .1, a * .5 + .4, b * .5 + .4, 0, .02, (17, 20, 26), glow=True)


def wf_terminal_screen():
    """A kiosk shows y 3 to 15 of it, a wall terminal y 2 to 14: the header lies where both show it."""
    box(-1, -1, 17, 17, -1, 0, (24, 29, 34), glow=True)
    box(1, 1, 15, 15.6, 0, .1, (10, 14, 20), glow=True)
    box(1, 1, 15, 5.0, .1, .2, (24, 126, 128), glow=True)
    disc(5, 4.0, .72, .2, .3, WHITE, glow=True)
    text("i", 5, 4.0, .9, (24, 126, 128), align="CENTER", heavy=.05)
    for n in range(5):
        y = 5.5 + n * 1.9
        box(1.5, y, 14.5, y + 1.6, .1, .15, (17, 24, 33) if n % 2 else (24, 34, 46), glow=True)


def wf_help_face():
    """The block shows x 4 to 12 and y 2 to 13 of it."""
    box(-1, -1, 17, 17, -1, 0, (22, 78, 158))
    box(4.35, 2.35, 11.65, 12.65, -.5, .12, (28, 90, 176), bevel=.3, rough=.4)
    disc(8, 5.6, 2.5, .1, .3, WHITE, bevel=.1)
    text("?", 8, 5.6, 3.1, (22, 78, 158), z=.5, align="CENTER", heavy=.04)
    for a in range(5):
        for b in range(2):
            disc(6.2 + a * .9, 8.9 + b * .8, .24, .1, .16, (12, 34, 72), glow=True)
    disc(8, 11.4, .95, .1, .55, (222, 58, 48), bevel=.25, rough=.35)


def information_poster():
    """The case shows x 1 to 15 and y 1 to 14: a line map over a timetable, behind glass in a steel frame."""
    sheet((158, 163, 167), 21, 1, 0, 2)
    box(1.7, 1.7, 14.3, 13.3, 0, .1, (246, 245, 239), glow=True)
    box(1.7, 1.7, 14.3, 3.5, .1, .2, NAVY, glow=True)
    text("Your network", 2.2, 2.6, .9, WHITE, heavy=.02)
    routes = (((206, 48, 48), [(2.4, 7.6), (5.4, 7.6), (7.6, 5.4), (13.6, 5.4)]), ((30, 130, 78), [(3.0, 4.4), (6.4, 7.8), (13.4, 7.8)]), ((238, 168, 34), [(10.2, 4.2), (10.2, 6.6), (8.4, 8.6), (2.6, 8.6)]))
    for n, (c, p) in enumerate(routes):
        line(p, .42, c, .3 + n * .03)
    for x, y in ((2.4, 7.6), (4.2, 7.6), (9.0, 5.4), (12.0, 5.4), (13.6, 5.4), (3.0, 4.4), (8.2, 7.8), (11.6, 7.8), (13.4, 7.8), (4.6, 8.6), (2.6, 8.6)):
        disc(x, y, .3, .5, .55, INK, glow=True)
        disc(x, y, .16, .55, .6, WHITE, glow=True)
    for x, y in ((10.2, 5.4), (5.9, 7.3)):
        disc(x, y, .52, .5, .55, INK, glow=True)
        disc(x, y, .34, .55, .6, WHITE, glow=True)
    r = random.Random(4)
    for c in range(3):
        x = 2.2 + c * 4.1
        box(x, 9.5, x + 3.6, 10.1, .1, .2, [q[0] for q in routes][c], glow=True)
        for n in range(4):
            y = 10.5 + n * .65
            box(x, y, x + r.uniform(1.4, 2.2), y + .28, .1, .2, (88, 94, 104), glow=True)
            box(x + 2.7, y, x + 3.6, y + .28, .1, .2, (134, 140, 148), glow=True)


def dial(r, rim):
    """An enamel face with bar hours in a metal rim; the clock's renderer draws the hands."""
    disc(8, 8, r, 0, .9, rim, bevel=.12, rough=.4, gloss=.4)
    disc(8, 8, r * .9, .9, .95, (236, 233, 222), rough=.4)
    for n in range(60):
        a = math.radians(n * 6)
        hour, quarter = n % 5 == 0, n % 15 == 0
        inner, outer = r * (.58 if quarter else .64 if hour else .8), r * .85
        wide = r * (.1 if quarter else .065 if hour else .018)
        o = box(8 - wide / 2, 8 - outer, 8 + wide / 2, 8 - inner, .95, 1, (28, 31, 36), glow=True)
        bpy.context.scene.cursor.location = (8, -8, 0)
        bpy.ops.object.origin_set(type="ORIGIN_CURSOR")
        o.rotation_euler.z = -a


def clock_dial():
    """The wall clock shows x 1 to 15 and y 1 to 15."""
    box(-1, -1, 17, 17, -1, 0, (44, 48, 53), rough=.5)
    dial(6.7, (70, 75, 81))


def tower_clock_dial():
    """`station_textures.py` cuts it out along its rim."""
    box(-1, -1, 17, 17, -1, 0, (44, 48, 53))
    dial(8, (52, 55, 58))


def tvm_side():
    """The machine's flank: a stripe in the header's blue, a panel with its lock, a vent at the foot. Both halves use it."""
    box(-1, -1, 17, 17, -1, 0, (205, 209, 212), rough=.5)
    box(-1, 5.5, 17, 10.5, 0, .12, (28, 82, 168), rough=.4)
    box(-1, 10.5, 17, 11.1, 0, .12, WHITE, rough=.4)
    for x in (.4, 15.6):
        for y in (1.2, 14.8):
            disc(x + (.8 if x < 8 else -.8), y, .35, 0, .2, (150, 155, 160), bevel=.1)


def counter_front():
    """A service counter: a pale worktop over reeded oak on a dark plinth."""
    box(-1, -1, 17, 17, -1, 0, (92, 62, 36))
    for n in range(8):
        box(n * 2 + .1, 1, n * 2 + 1.9, 14.5, -.2, .35, (158, 112, 68), bevel=.3, rough=.6)
    box(-1, -1, 17, 2.4, 0, .9, (232, 230, 224), bevel=.15, rough=.4)
    box(-1, 13.8, 17, 17, 0, .6, (44, 47, 51), rough=.5)


def counter_top():
    box(-1, -1, 17, 17, -1, 0, (232, 230, 224), rough=.4)
    r = random.Random(8)
    for n in range(90):
        x, y, s = r.uniform(0, 16), r.uniform(0, 16), r.uniform(.12, .3)
        box(x - s, y - s, x + s, y + s, 0, .01, (206, 202, 194), glow=True)


NAMES = [n for n, f in list(globals().items()) if callable(f) and getattr(f, "__module__", "") == __name__ and f.__code__.co_argcount == 0]

for name in WANTED or NAMES:
    reset(LARGE.get(name, SIZE))
    globals()[name]()
    bpy.context.scene.render.filepath = os.path.join(OUT, name + ".png")
    bpy.ops.render.render(write_still=True)
