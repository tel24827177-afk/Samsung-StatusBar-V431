"""Use the exact user-supplied transparent 384x384 PNG without transformation."""
from pathlib import Path
from zipfile import ZipFile
from hashlib import sha256
from io import BytesIO
from PIL import Image
import sys
archive, output = map(Path, sys.argv[1:3])
with ZipFile(archive) as z:
    original = z.read("crystal/flashlight.png")
assert sha256(original).hexdigest() == "90737d85d08a740a1b96f3be6503f3c318d067ba491483ad95dd16c98340e538"
with Image.open(BytesIO(original)) as im:
    assert im.size == (384,384) and im.mode == "RGBA"
    assert im.getbbox() == (21,21,364,364)
    assert all(im.getpixel(p)[3] == 0 for p in [(0,0),(383,0),(0,383),(383,383)])
dest=output/"drawable-nodpi"
dest.mkdir(parents=True,exist_ok=True)
(dest/"torch_launcher.png").write_bytes(original)
# Keep unused adaptive resource resolvable; manifest never references it.
(dest/"torch_normalized.png").write_bytes(original)
print("Exact user PNG verified and copied without scaling or cropping.")
