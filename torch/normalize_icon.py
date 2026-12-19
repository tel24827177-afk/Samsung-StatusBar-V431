"""Normalize only the standalone flashlight artwork; retain the exact source."""
from pathlib import Path
from zipfile import ZipFile
from hashlib import sha256
from io import BytesIO
from PIL import Image, ImageDraw, ImageChops
import sys

archive, output = map(Path, sys.argv[1:3])
with ZipFile(archive) as z:
    original = z.read("crystal/flashlight.png")
assert sha256(original).hexdigest() == "90737d85d08a740a1b96f3be6503f3c318d067ba491483ad95dd16c98340e538"
with Image.open(BytesIO(original)) as im:
    assert im.size == (384,384) and im.mode == "RGBA"
    source = im.copy()
# Centered 342px circle with supersampled antialiased alpha; preserve the artwork inside.
scale=4
mask=Image.new("L",(384*scale,384*scale))
ImageDraw.Draw(mask).ellipse((21*scale,21*scale,363*scale-1,363*scale-1),fill=255)
mask=mask.resize((384,384),Image.Resampling.LANCZOS)
alpha=ImageChops.multiply(source.getchannel("A"),mask)
source.putalpha(alpha)
clean=Image.new("RGBA",source.size)
clean.paste(source)
# Clear RGB in fully transparent pixels, avoiding dark fringe from stray pixels.
clean=Image.composite(clean,Image.new("RGBA",source.size),alpha.point(lambda x:255 if x else 0))
assert all(clean.getpixel(p)==(0,0,0,0) for p in [(0,0),(383,0),(0,383),(383,383)])
assert clean.getbbox() is not None
assert clean.getpixel((192,192))[3]>0
dest=output/"drawable-nodpi"
dest.mkdir(parents=True,exist_ok=True)
(dest/"torch_launcher.png").write_bytes(original)
clean.save(dest/"torch_normalized.png")
print("Original artwork verified; centered antialiased round icon generated.")
