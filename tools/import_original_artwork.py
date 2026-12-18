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
        raise FileNotFoundError("TEST149 requires tools/original-icons.zip exported by TEST148. No stale APK will be published.")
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
        # Refuse a claimed import that merely contains the unchanged old designs.
        changed=set()
        for key in keys-fixed:
            if statuses[key] not in accepted:
                continue
            differs=[]
            for style in ("glass","crystal"):
                old=(root/"crystal" if style=="crystal" else root)/(key+".png")
                with Image.open(old) as before, Image.open(BytesIO(replacements[(style,key)])) as after:
                    differs.append(before.convert("RGBA").tobytes()!=after.convert("RGBA").tobytes())
            if all(differs):
                changed.add(key)
            else:
                for style in ("glass","crystal"):
                    replacements.pop((style,key),None)
                statuses[key]="fallback_unchanged"
        required={"fubon","ctbc","linebank","linebankbiz","foodpanda","wechat","chatgpt","dmss","deco","recorder"}
        assert required <= changed, "Missing actual brand artwork for priority icons: "+", ".join(sorted(required-changed))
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
    print("Pending keys:", ", ".join(sorted(k for k in keys-fixed if statuses[k] not in accepted)))
    return f"已匯入 {captured} 款實機圖案／風格；{fallback} 款仍為備援，{len(fixed)} 款固定圖案"
