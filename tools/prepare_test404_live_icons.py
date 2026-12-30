#!/usr/bin/env python3
"""TEST404 isolated source patch. Run AFTER the TEST391 source-generation steps.

Usage:
  python tools/prepare_test404_live_icons.py --source-root . --plates /path/to/original/blank/plates

The six original, artwork-free plates are required; never substitute generated
frames, use the old seven frames for new styles, or silently publish an incomplete APK.
This patch modifies only GlassThemeActivity.java and copies six verified-shape assets.
It does not compile, sign, or change the existing TEST403 delivery flow.
"""
import argparse
import hashlib
from pathlib import Path
from PIL import Image
import shutil

STYLES = ("neon26", "ice26", "jelly26", "pearl26", "obsidian26", "galaxy26")
PAIRS = [
  [
    "return newPackStyle(style)||(originalArtwork!=null&&originalArtwork.isChecked());",
    "return originalArtwork!=null&&originalArtwork.isChecked();",
    1
  ],
  [
    "newPackStyle(style)?\"・原圖\":original?\"・手機原圖\":\"・內建圖案\"",
    "original?\"・手機原圖\":newPackStyle(style)?\"・原圖\":\"・內建圖案\"",
    1
  ],
  [
    "originalArtwork.setVisibility(newPackStyle(selectedStyle())?android.view.View.GONE:android.view.View.VISIBLE)",
    "originalArtwork.setVisibility(android.view.View.VISIBLE)",
    1
  ],
  [
    "原有七款支援本機合成；新增六款直接讀取已安裝的原圖版獨立圖示包。",
    "十三款均可本機合成手機原圖；各款使用獨立原始外框素材。",
    1
  ],
  [
    "原有七款可選手機原圖或內建圖案；新增六款只提供原圖版，請先安裝對應 APK；",
    "十三款可選手機原圖；未勾選時使用對應的既有圖示包；",
    1
  ],
  [
    "新 APP 圖示掃描（七款本機合成）",
    "新 APP 圖示掃描（十三款本機合成）",
    1
  ],
  [
    "Arrays.copyOf(STYLES,LOCAL_STYLE_COUNT)",
    "STYLES",
    2
  ],
  [
    "Arrays.copyOf(TITLES,LOCAL_STYLE_COUNT)",
    "TITLES",
    1
  ],
  [
    "Math.min(LOCAL_STYLE_COUNT-1,Arrays.asList(STYLES).indexOf(selectedStyle()))",
    "Arrays.asList(STYLES).indexOf(selectedStyle())",
    1
  ],
  [
    "一鍵匯出原有七種本機合成風格",
    "一鍵匯出全部十三種風格",
    1
  ],
  [
    "n+\"/7\"",
    "n+\"/\"+STYLES.length",
    1
  ],
  [
    "        if(newPackStyle(style)){Bitmap b=installedPackIcon(key,style,true,size);artworkStatus.put(key,b!=null?\"installed_original_pack\":\"missing_pack\");return b;}\n",
    "",
    1
  ],
  [
    "newPackStyle(style)?\"：尚未安裝此原圖版 APK，請先安裝後重新讀取。\"",
    "newPackStyle(style)?\"：未安裝固定圖示包；已配對 APP 仍可本機合成。\"",
    1
  ],
  [
    "if(iconGrid!=null&&!gridDirty&&!lastPackStamp.equals(packStamp()))renderIcons();",
    "if(iconGrid!=null){originalComponents.clear();loadOriginalComponents();renderIcons();}",
    1
  ],
  [
    "String pkg=packName(style,original); boolean installed;",
    "String pkg=packName(style,original); if(newPackStyle(style)&&original){new AlertDialog.Builder(this).setTitle(\"套用 \"+modeTitle).setMessage(\"目前使用手機原始 APP 圖案即時合成。點選圖示匯出 PNG，或匯出整組至三星相簿，再到主題公園個別指定圖片。已安裝的固定圖示包不會被此功能改寫。\").setPositiveButton(\"開啟主題公園\",(d,w)->openPark()).setNegativeButton(\"返回\",null).show();return;} boolean installed;",
    1
  ],
  [
    "重新讀取已安裝圖示包",
    "重新讀取手機 APP 圖案與圖示包",
    1
  ]
]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source-root", type=Path, default=Path("."))
    parser.add_argument("--plates", type=Path, required=True)
    args = parser.parse_args()
    path = args.source_root / "app/src/main/java/com/samsung/colorstatusbar/preview/GlassThemeActivity.java"
    dest = args.source_root / "app/src/main/assets/icon_plates"
    sources = []
    hashes = set()
    for style in STYLES:
        src = args.plates / (style + ".png")
        if not src.is_file():
            raise SystemExit("Missing original blank frame: " + str(src))
        with Image.open(src) as im:
            im.load()
            if im.format != "PNG" or im.mode != "RGBA" or im.size != (384,384):
                raise SystemExit("Original plate must be 384x384 RGBA PNG: " + str(src))
            if any(im.getpixel(xy)[3] != 0 for xy in [(0,0),(383,0),(0,383),(383,383)]):
                raise SystemExit("Plate corners must be transparent: " + str(src))
        digest = hashlib.sha256(src.read_bytes()).hexdigest()
        if digest in hashes:
            raise SystemExit("Duplicated frame asset: " + style)
        hashes.add(digest)
        target = dest / src.name
        if target.exists() and hashlib.sha256(target.read_bytes()).hexdigest() != digest:
            raise SystemExit("Existing plate differs; refusing overwrite: " + str(target))
        sources.append((src,target,digest))
    original = path.read_text(encoding="utf-8")
    patched = original
    for old,new,count in PAIRS:
        if patched.count(old) != count:
            raise SystemExit("Source mismatch (expected %d): %s" % (count,old))
        patched = patched.replace(old,new)
    assert "if(newPackStyle(style)){Bitmap b=installedPackIcon" not in patched
    assert "exportSmart(app,STYLES,refresh)" in patched
    assert "originalArtwork.setVisibility(android.view.View.VISIBLE)" in patched
    dest.mkdir(parents=True, exist_ok=True)
    for src,target,digest in sources:
        if not target.exists():
            shutil.copyfile(src,target)
        assert hashlib.sha256(target.read_bytes()).hexdigest() == digest
        print(target.name, digest)
    path.write_text(patched,encoding="utf-8")
    print("TEST404 source transformation complete; build, original-signature verification, and device test still required.")

if __name__ == "__main__":
    main()
