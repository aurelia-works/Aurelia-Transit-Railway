import bpy, sys, math, colorsys
from mathutils import Vector
out = sys.argv[sys.argv.index("--") + 1]
CX, CY, CZ = 1030.0, 2000.0, 64.0  # Minecraft (1030, 64, -2000) in Blender axes

def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    sc.render.engine = 'CYCLES'; sc.cycles.device = 'CPU'; sc.cycles.samples = 24; sc.cycles.use_denoising = False
    sc.render.resolution_x, sc.render.resolution_y = 1600, 900
    sc.view_settings.view_transform = 'Standard'
    w = bpy.data.worlds.new("w"); sc.world = w; w.use_nodes = True
    w.node_tree.nodes["Background"].inputs[0].default_value = (0.62, 0.72, 0.86, 1); w.node_tree.nodes["Background"].inputs[1].default_value = 0.35
    bpy.ops.object.light_add(type='SUN', rotation=(math.radians(50), math.radians(10), math.radians(30))); bpy.context.object.data.energy = 3.5
    return sc

def mat(name, rgb, rough=0.5, metal=0.0):
    m = bpy.data.materials.new(name); m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]; b.inputs["Base Color"].default_value = (*rgb, 1); b.inputs["Roughness"].default_value = rough; b.inputs["Metallic"].default_value = metal
    return m

def ground(grid):
    bpy.ops.mesh.primitive_plane_add(size=800, location=(0, 0, -0.02)); bpy.context.object.data.materials.append(mat("ground", (0.16, 0.22, 0.13), 0.9))
    if grid:
        gm = mat("grid", (0.95, 0.95, 0.95), 0.6)
        for gx in range(992, 1073, 16):
            bpy.ops.mesh.primitive_cube_add(location=(gx - CX, 0, 0.0)); o = bpy.context.object; o.scale = (0.05, 60, 0.005); o.data.materials.append(gm)
        for gz in range(-2048, -1951, 16):
            bpy.ops.mesh.primitive_cube_add(location=(0, -gz - CY, 0.0)); o = bpy.context.object; o.scale = (50, 0.05, 0.005); o.data.materials.append(gm)

def load(path, by_cell):
    before = set(bpy.data.objects)
    bpy.ops.wm.obj_import(filepath=path, forward_axis='NEGATIVE_Z', up_axis='Y', use_split_objects=by_cell, use_split_groups=False)
    objs = [o for o in bpy.data.objects if o not in before]
    steel = mat("steel", (0.30, 0.30, 0.32), 0.35, 0.5)
    for i, o in enumerate(sorted(objs, key=lambda o: o.name)):
        o.location -= Vector((CX, CY, CZ))
        o.data.materials.clear()
        if by_cell:
            h = (i * 0.618) % 1.0
            o.data.materials.append(mat(f"cell{i}", colorsys.hsv_to_rgb(h, 0.65, 0.95), 0.5))
        else:
            o.data.materials.append(steel)

def camera(loc, target, lens=35):
    bpy.ops.object.camera_add(location=loc); cam = bpy.context.object
    d = Vector(target) - Vector(loc); cam.rotation_euler = d.to_track_quat('-Z', 'Y').to_euler(); cam.data.lens = lens
    bpy.context.scene.camera = cam

views = {"overview": ((0, -92, 82), (0, -6, 0), 30), "close": ((-13.0, 23.0, 5.0), (-6.0, 32.0, 0.0), 30)}
for kind, path, by_cell in (("before", out + "/before.obj", False), ("after", out + "/after.obj", True)):
    for view, (loc, tgt, lens) in views.items():
        sc = reset(); ground(by_cell); load(path, by_cell); camera(loc, tgt, lens)
        sc.render.filepath = f"{out}/{kind}-{view}.png"; bpy.ops.render.render(write_still=True)
