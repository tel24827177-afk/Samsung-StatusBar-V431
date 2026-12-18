"""Package existing TEST142 crystal assets as a standalone Android icon pack."""
from pathlib import Path
from shutil import copyfile
import xml.etree.ElementTree as ET
from PIL import Image

import os
source=Path("app/src/main/assets/glass_theme/crystal")
glass=source.parent
style=os.environ.get("ICON_STYLE","crystal")
assert style in ("glass","crystal")
prefix=style+"_"
out=Path("app/build/generated/crystalIconPack")
res=out/"res"
assets=out/"assets"
for d in (res/"drawable-nodpi",res/"xml",res/"values",assets):
    d.mkdir(parents=True,exist_ok=True)
keys=["phone","camera","gallery","messages","contacts","settings","clock","calendar","folder","browser","flashlight","apps","line","chatgpt","chrome","gmail","maps","youtube","calculator","playstore","bank","translate","wifi","notes"]
import json
catalog=json.loads(Path("tools/crystal_expansion.json").read_text(encoding="utf-8"))
keys += [item["key"] for item in catalog]
assert len(keys)==127 and {p.stem for p in source.glob("*.png")}==set(keys)
from import_original_artwork import install_artwork
status=install_artwork(Path("tools/original-icons.zip"),glass,keys)
(assets/"artwork_build_status.txt").write_text(status,encoding="utf-8")
# Use the user's exact supplied 384x384 transparent crystal flashlight artwork.
from zipfile import ZipFile
from hashlib import sha256
with ZipFile("tools/original-icons.zip") as z:
    torch_png=z.read("crystal/flashlight.png")
assert sha256(torch_png).hexdigest()=="90737d85d08a740a1b96f3be6503f3c318d067ba491483ad95dd16c98340e538", "Specified torch PNG differs"
(source/"flashlight.png").write_bytes(torch_png)

for key in keys:
    src=source/(key+".png")
    with Image.open(src) as im:
        im.verify()
    with Image.open(src) as im:
        assert im.mode=="RGBA" and im.size==(384,384)
        assert im.getpixel((0,0))[3]==0
    copyfile(src,res/"drawable-nodpi"/("crystal_"+key+".png"))
    original=glass/(key+".png")
    with Image.open(original) as im:
        im.verify()
    with Image.open(original) as im:
        assert im.mode=="RGBA" and im.size==(384,384) and im.getpixel((0,0))[3]==0
    copyfile(original,res/"drawable-nodpi"/("glass_"+key+".png"))

# Exact launcher components, with known variants. Unknown activities remain unmodified.
mapping={
"phone":["com.samsung.android.dialer/com.samsung.android.dialer.DialtactsActivity","com.samsung.android.dialer/com.samsung.android.dialer.DialtactsActivityAlias","com.samsung.android.contacts/com.samsung.android.dialer.DialtactsActivity","com.google.android.dialer/com.google.android.dialer.extensions.GoogleDialtactsActivity"],
"camera":["com.sec.android.app.camera/com.sec.android.app.camera.Camera"],
"gallery":["com.sec.android.gallery3d/com.samsung.android.gallery.app.activity.GalleryActivity","com.sec.android.gallery3d/com.sec.android.gallery3d.app.Gallery"],
"messages":["com.samsung.android.messaging/com.samsung.android.messaging.ui.view.main.WithActivity","com.samsung.android.messaging/com.samsung.android.messaging.ui.view.main.MainActivity","com.google.android.apps.messaging/com.google.android.apps.messaging.ui.ConversationListActivity"],
"contacts":["com.samsung.android.contacts/com.samsung.android.contacts.ContactsActivity","com.samsung.android.app.contacts/com.samsung.android.contacts.ContactsActivity","com.google.android.contacts/com.android.contacts.activities.PeopleActivity"],
"settings":["com.android.settings/com.android.settings.Settings"],
"clock":["com.sec.android.app.clockpackage/com.sec.android.app.clockpackage.ClockPackage","com.google.android.deskclock/com.android.deskclock.DeskClock"],
"calendar":["com.samsung.android.calendar/com.samsung.android.app.calendar.activity.MainActivity","com.google.android.calendar/com.android.calendar.AllInOneActivity"],
"folder":["com.sec.android.app.myfiles/com.sec.android.app.myfiles.external.ui.MainActivity","com.sec.android.app.myfiles/com.sec.android.app.myfiles.MainActivity"],
"browser":["com.sec.android.app.sbrowser/com.sec.android.app.sbrowser.SBrowserMainActivity"],
"line":["jp.naver.line.android/jp.naver.line.android.activity.SplashActivity","jp.naver.line.android/jp.naver.line.android.activity.main.MainActivity"],
"chatgpt":["com.openai.chatgpt/com.openai.chatgpt.MainActivity"],
"chrome":["com.android.chrome/com.google.android.apps.chrome.Main"],
"gmail":["com.google.android.gm/com.google.android.gm.ConversationListActivityGmail"],
"maps":["com.google.android.apps.maps/com.google.android.maps.MapsActivity"],
"youtube":["com.google.android.youtube/com.google.android.youtube.app.honeycomb.Shell$HomeActivity"],
"calculator":["com.sec.android.app.popupcalculator/com.sec.android.app.popupcalculator.Calculator","com.google.android.calculator/com.android.calculator2.Calculator"],
"playstore":["com.android.vending/com.android.vending.AssetBrowserActivity","com.android.vending/com.google.android.finsky.activities.MainActivity"],
"translate":["com.google.android.apps.translate/com.google.android.apps.translate.TranslateActivity"],
"notes":["com.samsung.android.app.notes/com.samsung.android.app.notes.memolist.MemoListActivity","com.google.android.keep/com.google.android.keep.activities.BrowseActivity"],
"apps":["tw.rainbow.crystal.iconpack/tw.rainbow.crystal.iconpack.MainActivity"]
}
for item in catalog:
    if item["components"]:mapping[item["key"]]=item["components"]
# Keep the standalone pack's own icon mapping, if it is still installed.
mapping["iconpack"]=["tw.rainbow.crystal.iconpack/tw.rainbow.crystal.iconpack.MainActivity"]
mapping["apps"]=[]
mapping["flashlight"]=["com.samsung.colorstatusbar.v431test/com.samsung.colorstatusbar.preview.TorchShortcutActivity"]
# Preserve verified base designs while adding actual device launcher aliases.
verified_base={
    "line":"jp.naver.line.android/jp.naver.line.android.design_neon_2",
    "folder":"com.sec.android.app.myfiles/com.sec.android.app.myfiles.ui.MainActivity",
    "contacts":"com.samsung.android.app.contacts/com.samsung.android.contacts.contactslist.PeopleActivity",
}
for key,component in verified_base.items():
    mapping[key]=list(dict.fromkeys(mapping[key]+[component]))
def write(tree,path):
    ET.indent(tree,space="  ")
    ET.ElementTree(tree).write(path,encoding="utf-8",xml_declaration=True)
appfilter=ET.Element("resources")
seen=set()
for key,components in mapping.items():
    for component in components:
        assert component not in seen
        seen.add(component)
        ET.SubElement(appfilter,"item",component="ComponentInfo{"+component+"}",drawable=prefix+key)
expected_pairs={(c,prefix+row["key"]) for row in catalog for c in row["components"]}
expected_pairs.update((c,prefix+k) for k,c in verified_base.items())
actual_pairs={(item.attrib["component"][14:-1],item.attrib["drawable"]) for item in appfilter.iter("item")}
assert expected_pairs <= actual_pairs, expected_pairs-actual_pairs
assert all(row["components"] for row in catalog), "Unmapped catalog entry"
write(appfilter,res/"xml"/"appfilter.xml")
copyfile(res/"xml"/"appfilter.xml",assets/"appfilter.xml")
drawables=ET.Element("resources")
for kind,title in (("glass","Original Glass"),("crystal","Rainbow Crystal")):
    ET.SubElement(drawables,"category",title=title)
    for key in keys: ET.SubElement(drawables,"item",drawable=kind+"_"+key)
write(drawables,res/"xml"/"drawable.xml")
copyfile(res/"xml"/"drawable.xml",assets/"drawable.xml")
values=ET.Element("resources")
arr=ET.SubElement(values,"string-array",name="icon_pack")
for kind in ("glass","crystal"):
    for key in keys: ET.SubElement(arr,"item").text=kind+"_"+key
(assets/"icon_style.txt").write_text(style,encoding="utf-8")
write(values,res/"values"/"icon_pack.xml")
print(f"Packed {len(keys)} validated icons, {len(seen)} candidate launcher component mappings.")
Path("app/src/main/assets/glass_theme/expansion.json").write_text(json.dumps(catalog,ensure_ascii=False),encoding="utf-8")
