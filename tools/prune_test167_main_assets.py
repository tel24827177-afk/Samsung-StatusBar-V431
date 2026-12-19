"""Keep offline special icons, legacy integrated pack and one copy of wallpaper assets.
All other full-style assets are supplied by the previously installed independent packs."""
from pathlib import Path
import shutil
root=Path("app/src/main/assets")
fixed={"apps","flashlight","wifi","bank"}
styles=("glass","crystal","luxe","aurora","diamond","neon","pearl")
removed=0
for group in ("glass_theme","stock_theme"):
    base=root/group
    for p in base.rglob("*.png"):
        if p.stem not in fixed:
            p.unlink()
            removed+=1
    if group=="stock_theme":
        for p in base.rglob("*"):
            if p.is_file() and p.suffix.lower() not in {".png"}:
                p.unlink()
    for style in styles:
        d=base if style=="glass" else base/style
        assert {p.stem for p in d.glob("*.png")}==fixed,(group,style)
assert removed==1722,removed
for name in ("cover.jpg","inner.jpg","cover.mp4","inner.mp4"):
    assert (root/"glass_theme"/name).is_file(),name
    assert not (root/"stock_theme"/name).exists(),name
for style in styles:
    assert (root/"icon_plates"/(style+".png")).is_file(),style
print("Removed",removed,"duplicate full-style PNG assets; retained 56 special offline icons and legacy integrated resources.")
