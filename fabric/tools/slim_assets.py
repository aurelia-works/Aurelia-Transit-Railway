#!/usr/bin/env python3
"""Shrink built mod resources before they are packed into the jar.

Three cuts, each rejected when it would change what the game draws or plays past a check:

- The CJK font keeps every ideograph (station names) and drops Hangul, which this jar never ships a translation for.
  Minecraft's unifont provider still draws a missing glyph.
- RGBA textures with a hard edge become 256-color PNGs when the file shrinks and the silhouette stays.
- Vorbis files louder than 112 kbps are rewritten at 96 kbps. Channel count stays as it was. Quieter files are left alone.
"""

import io
import shutil
import struct
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

# Ideographs, kana, bopomofo, punctuation, latin. No Hangul syllables.
UNICODES = (
	"U+0000-036F,U+0370-03FF,U+0400-052F,U+1E00-1EFF,U+2000-206F,U+2070-209F,"
	"U+20A0-20CF,U+2100-214F,U+2150-218F,U+2190-21FF,U+2200-22FF,U+2300-23FF,"
	"U+2460-24FF,U+25A0-25FF,U+2600-26FF,U+2700-27BF,U+2E80-2EFF,U+2F00-2FDF,"
	"U+2FF0-2FFF,U+3000-303F,U+3040-30FF,U+3100-312F,U+3130-318F,U+3190-319F,"
	"U+31C0-31EF,U+31F0-31FF,U+3200-32FF,U+3300-33FF,U+3400-4DBF,U+4E00-9FFF,"
	"U+F900-FAFF,U+FE10-FE6F,U+FF00-FFEF,U+20000-2A6DF,U+2A700-2B73F,"
	"U+2B740-2B81F,U+2B820-2CEAF,U+2F800-2FA1F"
)
FONT_NAME = "noto-serif-cjk-tc-semibold.ttf"
# Original file is 28MB. The subset is about 21MB. Skip once it is already subset.
FONT_GATE = 24_000_000
OGG_BITRATE = 112.0
WORKERS = 8


def ogg_span(data):
	"""Sample rate and the last granule, or None when the file is not a readable Vorbis stream."""
	if len(data) < 64 or not data.startswith(b"OggS"):
		return None
	i = 0
	rate = None
	last = 0
	while i + 27 <= len(data):
		if data[i:i + 4] != b"OggS":
			break
		gran = struct.unpack_from("<Q", data, i + 6)[0]
		segs = data[i + 26]
		if i + 27 + segs > len(data):
			break
		body = i + 27 + segs
		blen = sum(data[i + 27:body])
		payload = data[body:body + blen]
		if payload.startswith(b"\x01vorbis") and len(payload) >= 16:
			rate = struct.unpack_from("<I", payload, 12)[0]
		if gran != 0xFFFFFFFFFFFFFFFF:
			last = gran
		i = body + blen
	if not rate or last <= 0:
		return None
	return rate, last


def ogg_bitrate(data):
	span = ogg_span(data)
	if span is None:
		return None
	rate, last = span
	return (len(data) * 8) / (last / rate) / 1000


def font_python():
	try:
		import fontTools  # noqa: F401
		return sys.executable
	except ImportError:
		candidates = [
			Path(__file__).resolve().parent / ".venv" / "bin" / "python3",
			Path("/tmp/fonttools-venv/bin/python3"),
		]
		for venv in candidates:
			if venv.exists():
				return str(venv)
		return None


def slim_font(root):
	path = root / "assets/mtr/font" / FONT_NAME
	if not path.exists() or path.stat().st_size < FONT_GATE:
		return 0
	python = font_python()
	if python is None:
		print("fonttools missing, CJK font left as-is", file=sys.stderr)
		return 0
	tmp = path.with_suffix(".slim.ttf")
	before = path.stat().st_size
	cmd = [
		python, "-m", "fontTools.subset", str(path),
		"--unicodes=" + UNICODES,
		"--output-file=" + str(tmp),
		"--drop-tables+=DSIG",
		"--no-hinting",
		"--glyph-names",
	]
	try:
		subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
	except (OSError, subprocess.CalledProcessError):
		print("font subset failed, CJK font left as-is", file=sys.stderr)
		tmp.unlink(missing_ok=True)
		return 0
	if not tmp.exists():
		return 0
	after = tmp.stat().st_size
	if after < before:
		tmp.replace(path)
		print(f"font {before / 1e6:.1f}MB -> {after / 1e6:.1f}MB")
		return before - after
	tmp.unlink(missing_ok=True)
	return 0


def load_pillow():
	try:
		from PIL import Image
	except ImportError:
		print("Pillow missing, textures left as-is", file=sys.stderr)
		return None
	return Image


def alpha_mass(im, start, end):
	hist = im.convert("RGBA").getchannel("A").histogram()
	return sum(hist[start:end])


def slim_png(path, image):
	before = path.stat().st_size
	try:
		im = image.open(path)
		im.load()
	except Exception:
		return 0
	if im.mode != "RGBA":
		return 0
	# Quantizing often turns 255 into 254. Treat those as the same edge.
	clear = alpha_mass(im, 0, 9)
	solid = alpha_mass(im, 247, 256)
	try:
		quant = im.quantize(colors=256, method=image.Quantize.FASTOCTREE, dither=image.Dither.NONE)
	except Exception:
		return 0
	back = quant.convert("RGBA")
	if back.size != im.size:
		return 0
	clear2 = alpha_mass(back, 0, 9)
	solid2 = alpha_mass(back, 247, 256)
	pixels = im.size[0] * im.size[1]
	if abs(clear2 - clear) > pixels * 0.02 or abs(solid2 - solid) > pixels * 0.02:
		return 0
	buf = io.BytesIO()
	quant.save(buf, format="PNG", optimize=True)
	data = buf.getvalue()
	if len(data) >= before * 0.9:
		return 0
	path.write_bytes(data)
	return before - len(data)


def slim_ogg(path):
	data = path.read_bytes()
	bitrate = ogg_bitrate(data)
	if bitrate is None or bitrate <= OGG_BITRATE:
		return 0
	tmp = path.with_suffix(".slim.ogg")
	# This ffmpeg build decodes Vorbis but has no libvorbis encoder. oggenc is the encoder.
	decode = None
	try:
		decode = subprocess.Popen(
			["ffmpeg", "-v", "error", "-i", str(path), "-f", "wav", "-"],
			stdout=subprocess.PIPE,
		)
		subprocess.run(
			["oggenc", "-Q", "-b", "96", "-o", str(tmp), "-"],
			stdin=decode.stdout,
			check=True,
			stdout=subprocess.DEVNULL,
			stderr=subprocess.DEVNULL,
		)
	except Exception:
		tmp.unlink(missing_ok=True)
		return 0
	finally:
		if decode is not None and decode.stdout is not None:
			decode.stdout.close()
			decode.wait()
	if decode is None or decode.returncode != 0 or not tmp.exists():
		tmp.unlink(missing_ok=True)
		return 0
	encoded = tmp.read_bytes()
	after = len(encoded)
	old = ogg_span(data)
	new = ogg_span(encoded)
	# A short decode still parses as Vorbis. Keep the original unless the new file is nearly as long.
	if after >= len(data) * 0.9 or old is None or new is None or new[0] != old[0] or new[1] < old[1] * 0.9:
		tmp.unlink(missing_ok=True)
		return 0
	tmp.replace(path)
	return len(data) - after


def have_ogg_tools():
	if shutil.which("ffmpeg") and shutil.which("oggenc"):
		return True
	print("ffmpeg or oggenc missing, sounds left as-is", file=sys.stderr)
	return False


def main():
	root = Path(sys.argv[1]).resolve()
	if not root.is_dir():
		print("not a directory: " + str(root), file=sys.stderr)
		return 1
	saved_font = slim_font(root)
	image = load_pillow()
	pngs = [p for p in root.rglob("*.png") if p.is_file()] if image is not None else []
	oggs = [p for p in root.rglob("*.ogg") if p.is_file()] if have_ogg_tools() else []
	saved_png = 0
	saved_ogg = 0
	with ThreadPoolExecutor(WORKERS) as pool:
		png_jobs = [pool.submit(slim_png, p, image) for p in pngs]
		ogg_jobs = [pool.submit(slim_ogg, p) for p in oggs]
		for job in as_completed(png_jobs):
			saved_png += job.result()
		for job in as_completed(ogg_jobs):
			saved_ogg += job.result()
	print(f"png saved {saved_png / 1e6:.1f}MB across {len(pngs)} files")
	print(f"ogg saved {saved_ogg / 1e6:.1f}MB across {len(oggs)} files")
	print(f"total saved { (saved_font + saved_png + saved_ogg) / 1e6:.1f}MB")
	return 0


if __name__ == "__main__":
	sys.exit(main())
