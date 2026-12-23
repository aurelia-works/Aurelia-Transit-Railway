"""Shared helpers of the road vehicle model scripts (tools/road_bike.py): cubes in named groups, written as a .bbmodel."""

import base64
import json
import math
import os
import uuid

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PX = 16.0  # pixels per metre


def uid(name, space):
	return str(uuid.uuid5(uuid.NAMESPACE_URL, "atr/" + space + "/" + name))


class Model:
	"""Cubes in named groups, with the script's own texture regions and uuid space."""

	def __init__(self, regions, space):
		self.elements = []
		self.groups = {}
		self._n = 0
		self.regions = regions
		self.space = space

	def group(self, name, origin):
		self.groups[name] = {"uuid": uid("group/" + name, self.space), "name": name, "origin": list(origin), "children": []}

	def add(self, group, name, frm, to, material, rotation=(0, 0, 0), origin=None, skip=(), flip_u=False, face_material=None):
		self._n += 1
		name = "%s_%d" % (name, self._n)
		frm = [round(float(v), 4) for v in frm]
		to = [round(float(v), 4) for v in to]
		# Keep from <= to on each axis. Swapping mirrors a rotated box, so callers pass min/max.
		for i in range(3):
			if frm[i] > to[i]:
				frm[i], to[i] = to[i], frm[i]
		if origin is None:
			origin = [(frm[i] + to[i]) / 2 for i in range(3)]
		origin = [round(float(v), 4) for v in origin]
		faces = {}
		for face in ("north", "south", "east", "west", "up", "down"):
			if face in skip:
				continue
			region = face_material.get(face, material) if face_material else material
			if region is None:
				continue
			x, y, w, h = self.regions[region]
			uv = [x + w, y, x, y + h] if flip_u else [x, y, x + w, y + h]
			faces[face] = {"uv": uv, "texture": 0}
		element = {
			"name": name, "type": "cube", "uuid": uid(name, self.space),
			"from": frm, "to": to, "origin": origin, "rotation": [round(v, 4) for v in rotation],
			"faces": faces,
		}
		self.elements.append(element)
		self.groups[group]["children"].append(element["uuid"])
		return element


def box(model, group, name, x0, y0, z0, x1, y1, z1, material, **kw):
	if abs(x1 - x0) < 0.02 or abs(y1 - y0) < 0.02 or abs(z1 - z0) < 0.02:
		return
	model.add(group, name, (x0, y0, z0), (x1, y1, z1), material, **kw)


def slope_x(model, group, name, y0, z0, y1, z1, x0, x1, material, thick=0.30, **kw):
	"""A panel from (y0, z0) to (y1, z1), spanning x, tilted about X. Thickness is along the panel normal."""
	dy, dz = y1 - y0, z1 - z0
	length = math.hypot(dy, dz)
	if length < 0.05 or abs(x1 - x0) < 0.02:
		return
	theta = math.degrees(math.atan2(-dy, dz))
	model.add(group, name, (x0, y0 - thick / 2, z0), (x1, y0 + thick / 2, z0 + length), material,
			rotation=(theta, 0, 0), origin=((x0 + x1) / 2, y0, z0), **kw)


def ring(model, group, name, cx, cy, cz, r_out, r_in, x0, x1, n, material, ang0, ang1, **kw):
	"""Cubes whose outer corners sit on a circle about the X axis. ang 0 is up, positive swings toward +z."""
	if n <= 0 or abs(ang1 - ang0) < 0.1 or r_out - r_in < 0.05:
		return
	step = (ang1 - ang0) / n
	half = abs(step) / 2
	hr = math.radians(half)
	zh = r_out * math.sin(hr)
	for i in range(n):
		ang = ang0 + step * (i + 0.5)
		y_out = cy + r_out * math.cos(hr)
		y_in = cy + r_in * math.cos(hr)
		model.add(group, "%s_%d" % (name, i), (x0, y_in, cz - zh), (x1, y_out, cz + zh), material,
				rotation=(ang, 0, 0), origin=(cx, cy, cz), **kw)


def write_bbmodel(model, texture_png, model_path, title, tex):
	encoded = base64.b64encode(texture_png).decode()
	outliner = []
	for name, group in model.groups.items():
		outliner.append({
			"name": name, "uuid": group["uuid"], "origin": [round(v, 4) for v in group["origin"]],
			"rotation": [0, 0, 0], "visibility": True, "export": True, "children": group["children"],
		})
	document = {
		"meta": {"format_version": "4.10", "model_format": "free", "box_uv": False},
		"name": title, "model_identifier": "", "visible_box": [1, 1, 0],
		"resolution": {"width": tex, "height": tex},
		"elements": model.elements,
		"groups": [],
		"outliner": outliner,
		"textures": [{
			"path": "", "name": title, "folder": "", "namespace": "", "id": "0",
			"width": tex, "height": tex, "uv_width": tex, "uv_height": tex,
			"particle": False, "use_as_default": True, "visible": True, "internal": True,
			"saved": False, "uuid": uid("texture", model.space),
			"source": "data:image/png;base64," + encoded,
		}],
	}
	path = os.path.join(ROOT, model_path)
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "w") as handle:
		json.dump(document, handle, separators=(",", ":"))
	return path


def baked_bounds(model):
	"""Axis-aligned bounds after each cube's own rotation, matching BlockbenchMesh.readCube."""
	mins = [1e9, 1e9, 1e9]
	maxs = [-1e9, -1e9, -1e9]

	def rotate(point, origin, rotation):
		x, y, z = point[0] - origin[0], point[1] - origin[1], point[2] - origin[2]
		rx, ry, rz = [math.radians(a) for a in rotation]
		y, z = y * math.cos(rx) - z * math.sin(rx), y * math.sin(rx) + z * math.cos(rx)
		x, z = x * math.cos(ry) + z * math.sin(ry), -x * math.sin(ry) + z * math.cos(ry)
		x, y = x * math.cos(rz) - y * math.sin(rz), x * math.sin(rz) + y * math.cos(rz)
		return (x + origin[0], y + origin[1], z + origin[2])

	for element in model.elements:
		frm, to, origin = element["from"], element["to"], element["origin"]
		for ix in (0, 1):
			for iy in (0, 1):
				for iz in (0, 1):
					point = rotate((frm[0] if ix == 0 else to[0], frm[1] if iy == 0 else to[1], frm[2] if iz == 0 else to[2]), origin, element["rotation"])
					for axis in range(3):
						mins[axis] = min(mins[axis], point[axis])
						maxs[axis] = max(maxs[axis], point[axis])
	return mins, maxs
