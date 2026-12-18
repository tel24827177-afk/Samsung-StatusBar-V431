"""Import an explicitly supplied, device-exported artwork archive before packaging.
Never extract paths or execute archive content. Keep fallback assets separately identified.
"""
from pathlib import Path
from io import BytesIO
import json
from zipfile import ZipFile
from PIL import Image

def install_artwork(archive, root, keys):
    archive=Path(archive)
    if not archive.is_file():
        print("TEST148: no device artwork archive; desktop uses existing designs.")
        return "尚未匯入手機原圖案 ZIP，桌面仍使用舊版圖示"
    keys=set(keys)
    expected={f"{style}/{key}.png" for style in ("glass","crystal") for key in keys}
    accepted={"foreground","full_icon"}
    fixed={"apps","flashlight","wifi","bank"}
    with ZipFile(archive) as z:
        entries=z.infolist()
        names={i.filename for i in entries}
        assert len(entries)==len(names), "duplicate ZIP paths"
        assert names==expected|{"artwork_report.json"}, (expected-names,names-expected-{"artwork_report.json"})
        assert sum(i.file_size for i in entries)<=128*1024*1024, "archive too large"
        assert all(i.file_size<=2*1024*1024 for i in entries), "oversize entry"
        report=json.loads(z.read("artwork_report.json"))
        assert report["schema"]==1 and report["count"]==len(keys)
        statuses=report["artwork"]
        assert set(statuses)==keys
        assert all(s in accepted|{"system_design","fallback_no_component","fallback_read_error","missing"} for s in statuses.values())
        for key in fixed:
            assert statuses[key]=="system_design",key
        replacements={}
        for name in sorted(expected):
            style,key=name.split("/")
            key=key[:-4]
            data=z.read(name)
            with Image.open(BytesIO(data)) as im:
                assert im.format=="PNG" and im.mode=="RGBA" and im.size==(384,384),name
                im.verify()
            with Image.open(BytesIO(data)) as im:
                im.load()
                assert im.getpixel((0,0))[3]==0 and im.getbbox(),name
            if statuses[key] in accepted:
                replacements[(style,key)]=data
        # Require the two communication apps to remain distinguishable.
        for style in ("glass","crystal"):
            def contents(key):
                return replacements.get((style,key), ((root/"crystal" if style=="crystal" else root)/(key+".png")).read_bytes())
            assert contents("line")!=contents("messages")
        for (style,key),data in replacements.items():
            target=(root/"crystal" if style=="crystal" else root)/(key+".png")
            target.write_bytes(data)
    captured=sum(s in accepted for s in statuses.values())
    fallback=len(keys)-len(fixed)-captured
    print(f"Device artwork imported: {captured} keys, {fallback} fallback, {len(fixed)} fixed system designs.")
    print("Full-icon results retain original backgrounds; not all artwork is isolated.")
    return f"已匯入 {captured} 款實機圖案／風格；{fallback} 款仍為備援，{len(fixed)} 款固定圖案"
