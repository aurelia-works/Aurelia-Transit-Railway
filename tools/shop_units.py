"""Draws ATR's own shop fittings and writes their models, so the station generator's shop units stop using barrels, hay
bales and concrete: a shelf unit per kind of shop, a lit-box fascia per colour, and a toilet wash basin.

Run from the repo root:  python3 tools/shop_units.py
Writes textures, block models, item models, blockstates, loot tables and recipes. Registration is in
registry/ShopBlocks.java and the names in lang/en_us.json; both are written by hand.
"""
import json
import os
import random

from PIL import Image, ImageDraw

MOD = "aurelia_transit_architecture"
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "fabric", "src", "main", "resources")
ASSETS = os.path.join(ROOT, "assets", MOD)
DATA = os.path.join(ROOT, "data", MOD)

# What each shop's shelves hold, and the vanilla item in its recipe.
SHELVES = {
	"coffee": "cocoa_beans",
	"bakery": "bread",
	"news": "paper",
	"flowers": "poppy",
	"snacks": "apple",
	"files": "book",
}

# Fascia colours (RGB) and the dye in each recipe.
FASCIAS = {
	"green": ((38, 122, 76), "green_dye"),
	"orange": ((222, 120, 32), "orange_dye"),
	"blue": ((34, 84, 160), "blue_dye"),
	"pink": ((214, 96, 150), "pink_dye"),
	"yellow": ((236, 190, 40), "yellow_dye"),
	"red": ((186, 40, 44), "red_dye"),
}


def noisy(colour, rng, amount=6):
	"""One pixel of a flat colour with a little noise, as ATR's other block textures have."""
	d = rng.randint(-amount, amount)
	return tuple(max(0, min(255, c + d)) for c in colour)


def flat(colour, seed, amount=6):
	rng = random.Random(seed)
	image = Image.new("RGBA", (16, 16))
	for y in range(16):
		for x in range(16):
			image.putpixel((x, y), noisy(colour, rng, amount) + (255,))
	return image


def rect(image, x0, y0, x1, y1, colour, rng, amount=8):
	"""Fills pixels x0..x1, y0..y1 (inclusive, cut at the edge) with a lightly noisy colour."""
	for y in range(max(0, y0), min(15, y1) + 1):
		for x in range(max(0, x0), min(15, x1) + 1):
			image.putpixel((x, y), noisy(colour, rng, amount) + (255,))


# ---- Goods textures -----------------------------------------------------------------------------------------------
# A shelf model shows this texture on its two goods boxes: pixel rows 1..7 are the upper shelf, rows 9..13 the lower one
# (the model maps them by height). Everything else is hidden behind the shelf boards.

SHADOW = (40, 36, 34)


def goods(kind):
	rng = random.Random("goods-" + kind)
	image = flat(SHADOW, "bg-" + kind, 4)
	if kind == "coffee":
		# bags of beans above, a row of cups below
		for x in range(0, 16, 4):
			rect(image, x, 2, x + 2, 7, rng.choice([(122, 78, 44), (92, 58, 34), (168, 120, 70)]), rng)
			rect(image, x, 2, x + 2, 2, (230, 220, 200), rng, 3)
		for x in range(0, 16, 3):
			rect(image, x, 10, x + 1, 13, (236, 236, 230), rng, 4)
			image.putpixel((x, 11), (150, 100, 60, 255))
	elif kind == "bakery":
		# loaves above, rolls in baskets below
		for x in range(0, 16, 5):
			rect(image, x, 4, x + 3, 7, (204, 150, 74), rng)
			rect(image, x + 1, 3, x + 2, 3, (226, 178, 98), rng, 4)
		rect(image, 0, 11, 15, 13, (150, 104, 56), rng)
		for x in range(1, 16, 3):
			rect(image, x, 10, x + 1, 11, (232, 186, 106), rng)
	elif kind == "news":
		# magazines face out above, folded papers below
		colours = [(200, 50, 50), (40, 90, 170), (240, 200, 50), (240, 240, 236), (60, 150, 90), (220, 120, 40)]
		for x in range(0, 16, 4):
			c = colours[(x // 4) % len(colours)]
			rect(image, x, 1, x + 2, 7, c, rng, 5)
			rect(image, x, 2, x + 2, 2, (250, 250, 250), rng, 2)
		for x in range(0, 16, 4):
			rect(image, x, 10, x + 3, 13, (226, 224, 216), rng, 4)
			rect(image, x, 11, x + 2, 11, (90, 90, 90), rng, 4)
	elif kind == "flowers":
		# bunches in buckets on both shelves
		petals = [(220, 60, 90), (250, 210, 60), (240, 240, 240), (160, 90, 200), (240, 130, 60)]
		for row, (top, bucket) in enumerate([(1, 6), (9, 12)]):
			for x in range(0, 16, 4):
				rect(image, x, bucket, x + 2, bucket + 1, (110, 116, 122), rng, 4)
				rect(image, x + 1, top + 2, x + 1, bucket - 1, (60, 120, 50), rng, 6)
				c = petals[(x // 4 + row * 2) % len(petals)]
				rect(image, x, top, x + 2, top + 1, c, rng, 10)
	elif kind == "snacks":
		# bottles above, crisp packets below
		for x in range(0, 16, 2):
			c = rng.choice([(200, 40, 40), (40, 120, 200), (60, 170, 80), (240, 160, 30)])
			rect(image, x, 3, x, 7, c, rng, 6)
			image.putpixel((x, 2), (220, 220, 220, 255))
		for x in range(0, 16, 4):
			c = rng.choice([(230, 190, 40), (200, 50, 60), (50, 110, 190), (90, 170, 70)])
			rect(image, x, 9, x + 2, 13, c, rng, 8)
			rect(image, x + 1, 11, x + 1, 11, (250, 250, 250), rng, 2)
	elif kind == "files":
		# ring binders above, boxed forms below
		for x in range(0, 16, 2):
			c = rng.choice([(40, 70, 140), (150, 40, 40), (60, 60, 64), (40, 110, 80)])
			rect(image, x, 1, x, 7, c, rng, 5)
			image.putpixel((x, 5), (230, 230, 226, 255))
		for x in range(0, 16, 5):
			rect(image, x, 10, x + 3, 13, (214, 200, 170), rng, 5)
			rect(image, x + 1, 11, x + 2, 11, (250, 250, 250), rng, 2)
	return image


def fascia(colour):
	"""A lit box sign: the colour with a pale trim along its top and bottom edges."""
	rng = random.Random("fascia-" + str(colour))
	image = flat(colour, "fascia-" + str(colour), 5)
	rect(image, 0, 0, 15, 1, (224, 226, 228), rng, 3)
	rect(image, 0, 14, 15, 15, (224, 226, 228), rng, 3)
	rect(image, 0, 13, 15, 13, tuple(max(0, c - 40) for c in colour), rng, 3)
	return image


def basin_top():
	"""The basin seen from above: a white rim round a shaded bowl and its drain."""
	rng = random.Random("basin")
	image = flat((236, 238, 238), "basin-rim", 3)
	draw = ImageDraw.Draw(image)
	# the model shows rows 5..15 (the basin's depth), so the bowl sits in those
	draw.ellipse((3, 6, 12, 13), fill=(196, 202, 206, 255))
	draw.ellipse((4, 7, 11, 12), fill=(214, 220, 222, 255))
	image.putpixel((7, 10), (120, 124, 128, 255))
	image.putpixel((8, 10), (120, 124, 128, 255))
	return image


# ---- Models ---------------------------------------------------------------------------------------------------------


def face(texture, uv, cull=None):
	result = {"uv": uv, "texture": texture}
	if cull:
		result["cullface"] = cull
	return result


def box(origin, to, faces):
	return {"from": origin, "to": to, "faces": faces}


def all_faces(texture, origin, to, skip=()):
	x0, y0, z0 = origin
	x1, y1, z1 = to
	faces = {
		"north": face(texture, [16 - x1, 16 - y1, 16 - x0, 16 - y0]),
		"south": face(texture, [x0, 16 - y1, x1, 16 - y0]),
		"west": face(texture, [z0, 16 - y1, z1, 16 - y0]),
		"east": face(texture, [16 - z1, 16 - y1, 16 - z0, 16 - y0]),
		"up": face(texture, [x0, z0, x1, z1]),
		"down": face(texture, [x0, 16 - z1, x1, 16 - z0]),
	}
	return box(origin, to, {k: v for k, v in faces.items() if k not in skip})


def shelf_model(kind):
	"""A shop's shelving against the back wall, front to the north: two side stiles, a kick plate, a middle shelf and a
	top, and the stock standing back on each shelf."""
	frame = "#frame"
	elements = [
		all_faces(frame, [0, 0, 14], [16, 16, 16]),  # back panel
		all_faces(frame, [0, 0, 4], [1, 16, 14]),  # left stile
		all_faces(frame, [15, 0, 4], [16, 16, 14]),  # right stile
		all_faces(frame, [1, 0, 4], [15, 2, 14]),  # kick plate
		all_faces(frame, [1, 7, 4], [15, 8, 14]),  # middle shelf
		all_faces(frame, [1, 15, 4], [15, 16, 14]),  # top
		# the stock: only its front shows between the boards
		box([1, 8, 6], [15, 15, 14], {"north": face("#goods", [1, 1, 15, 8])}),
		box([1, 2, 6], [15, 7, 14], {"north": face("#goods", [1, 9, 15, 14])}),
	]
	return {
		"parent": "block/block",
		"textures": {"particle": "%s:block/shop_shelf_frame" % MOD, "frame": "%s:block/shop_shelf_frame" % MOD,
					 "goods": "%s:block/shop_goods_%s" % (MOD, kind)},
		"elements": elements,
	}


def basin_model():
	"""A wall-hung basin on a slim pedestal, front to the north, its tap at the back."""
	ceramic = "#ceramic"
	return {
		"parent": "block/block",
		"textures": {"particle": "%s:block/wash_basin_side" % MOD, "ceramic": "%s:block/wash_basin_side" % MOD,
					 "top": "%s:block/wash_basin_top" % MOD, "tap": "%s:block/steel" % MOD},
		"elements": [
			box([1, 10, 5], [15, 13, 16], {
				"up": face("#top", [1, 5, 15, 16]),
				"north": face(ceramic, [1, 3, 15, 6]),
				"west": face(ceramic, [5, 3, 16, 6]),
				"east": face(ceramic, [0, 3, 11, 6]),
				"down": face(ceramic, [1, 0, 15, 11]),
			}),
			all_faces(ceramic, [5, 0, 9], [11, 10, 15], skip=("up",)),  # pedestal
			all_faces("#tap", [7, 13, 13], [9, 16, 15], skip=("down",)),  # tap pillar
			all_faces("#tap", [7, 15, 10], [9, 16, 13], skip=("up",)),  # spout
		],
	}


def fascia_model(colour):
	return {"parent": "minecraft:block/cube_column",
			"textures": {"side": "%s:block/shop_fascia_%s" % (MOD, colour), "end": "%s:block/shop_fascia_end" % MOD}}


def facing_blockstate(model):
	turns = {"north": 0, "east": 90, "south": 180, "west": 270}
	variants = {}
	for facing, y in turns.items():
		variant = {"model": model}
		if y:
			variant["y"] = y
		variants["facing=" + facing] = variant
	return {"variants": variants}


def loot(block_id):
	return {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0,
		"entries": [{"type": "minecraft:item", "name": "%s:%s" % (MOD, block_id)}],
		"conditions": [{"condition": "minecraft:survives_explosion"}]}]}


def recipe(block_id, ingredients, count):
	return {"type": "minecraft:crafting_shapeless", "category": "building",
			"ingredients": [{"item": "minecraft:" + i} for i in ingredients],
			"result": {"item": "%s:%s" % (MOD, block_id), "count": count}}


def write_json(path, value):
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "w", encoding="utf-8") as out:
		json.dump(value, out, indent=2)
		out.write("\n")


def save(image, name):
	image.save(os.path.join(ASSETS, "textures", "block", name + ".png"))


def block(block_id, model, blockstate, ingredients, count):
	"""Writes everything one block needs except its Java registration and its name."""
	write_json(os.path.join(ASSETS, "models", "block", block_id + ".json"), model)
	write_json(os.path.join(ASSETS, "models", "item", block_id + ".json"), {"parent": "%s:block/%s" % (MOD, block_id)})
	write_json(os.path.join(ASSETS, "blockstates", block_id + ".json"), blockstate)
	write_json(os.path.join(DATA, "loot_tables", "blocks", block_id + ".json"), loot(block_id))
	write_json(os.path.join(DATA, "recipes", block_id + ".json"), recipe(block_id, ingredients, count))


def main():
	save(flat((214, 212, 206), "shelf-frame", 4), "shop_shelf_frame")
	for kind, item in SHELVES.items():
		save(goods(kind), "shop_goods_" + kind)
		block_id = "shop_shelf_" + kind
		block(block_id, shelf_model(kind), facing_blockstate("%s:block/%s" % (MOD, block_id)), ["iron_ingot", item], 2)
	save(flat((58, 62, 66), "fascia-end", 3), "shop_fascia_end")
	for colour, (rgb, dye) in FASCIAS.items():
		save(fascia(rgb), "shop_fascia_" + colour)
		block_id = "shop_fascia_" + colour
		block(block_id, fascia_model(colour), {"variants": {"": {"model": "%s:block/%s" % (MOD, block_id)}}},
			  ["iron_ingot", "glass_pane", dye], 4)
	save(flat((238, 240, 240), "basin-side", 3), "wash_basin_side")
	save(basin_top(), "wash_basin_top")
	block("wash_basin", basin_model(), facing_blockstate("%s:block/wash_basin" % MOD), ["quartz", "iron_ingot"], 2)


if __name__ == "__main__":
	main()
