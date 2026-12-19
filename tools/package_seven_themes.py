"""Build seven independent, permission-free icon packs from the verified existing assets."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter
import numpy as np
import xml.etree.ElementTree as ET
from shutil import copyfile
from hashlib import sha256

import os
STOCK=os.environ.get("ICON_ARTWORK_MODE")=="stock"
ROOT=Path("app/src/main/assets/stock_theme" if STOCK else "app/src/main/assets/glass_theme")
PLATES=ROOT.parent/"icon_plates"
GENERATED=Path("app/build/generated/crystalIconPack/assets")
STYLES=("glass","crystal","luxe","aurora","diamond","neon","pearl")
TITLES=("原版玻璃","立體水晶","七彩水晶玻璃","七彩極光漸層","七彩鑽石琉璃","七彩霓虹能量","七彩珍珠幻彩")
KEYS=sorted(p.stem for p in (ROOT/"crystal").glob("*.png"))
assert len(KEYS)==127
N=384
y,x=np.mgrid[0:N,0:N].astype(np.float32)
dx=(x-191.5)/172; dy=(y-191.5)/172
r=np.hypot(dx,dy); angle=np.arctan2(dy,dx)
alpha=np.clip((1-r)*172,0,1)
def gauss(v,s):return np.exp(-(v/s)**2)
def hsv(h,s,v):
    h=np.mod(h,1)*6
    k=np.stack([(h+0)%6,(h+4)%6,(h+2)%6],axis=-1)
    return v[...,None]*(1-s[...,None]*np.maximum(0,np.minimum(np.minimum(k,4-k),1)))
def image(arr):
    return Image.fromarray(np.uint8(np.rint(np.clip(arr,0,1)*255)),"RGBA")
def plate(style):
    hue=angle/(2*np.pi)+.66
    gloss=gauss(dx+.34,.62)*gauss(dy+.64,.26)
    caustic=gauss(dx-.18,.66)*gauss(dy-.70,.20)
    rim=gauss(r-.946,.027); bevel=gauss(r-.84,.08)
    if style=="luxe":
        h=hue+.08*(1-r);s=.67-.44*gloss;v=.40+.48*rim+.22*bevel+.54*gloss+.24*caustic
    elif style=="aurora":
        h=.54+.23*dx+.20*np.sin(4*dy+2*dx)+.12*dy
        s=.68-.28*gloss;v=.38+.40*rim+.18*bevel+.26*(.5+.5*np.sin(7*dy+3*dx))+.38*gloss
    elif style=="diamond":
        facets=np.cos(8*angle+3*r); h=hue+.13*facets+.08*r
        s=.47-.24*gloss;v=.43+.24*facets*gauss(r-.66,.5)+.40*rim+.24*bevel+.39*gloss
    elif style=="neon":
        h=hue+.05*np.sin(angle*3);s=.90-.20*gloss;v=.16+.79*rim+.36*bevel+.27*gloss+.17*caustic
    elif style=="pearl":
        h=hue+.20; s=.29-.15*gloss;v=.65+.21*rim+.10*bevel+.23*gloss+.16*caustic
    else:raise ValueError(style)
    rgb=hsv(h,np.clip(s,0,1),np.clip(v,0,1))
    a=alpha*np.clip((.82 if style=="pearl" else .80)+.19*rim+.15*gloss,0,1)
    im=image(np.dstack((rgb,a)))
    shine=Image.new("RGBA",(N,N));d=ImageDraw.Draw(shine)
    d.arc((32,32,352,352),205,306,fill=(255,255,255,215),width=5)
    d.arc((43,43,341,341),25,112,fill=(195,239,255,150),width=4)
    d.ellipse((68,55,100,67),fill=(255,255,255,175))
    if style=="diamond":
        # Faceted reflections around the rim; keep the brand artwork area uncluttered.
        for i in range(8):
            a0=i*np.pi/4; a1=a0+np.pi/4
            p=lambda rad,t:(192+rad*np.cos(t),192+rad*np.sin(t))
            d.polygon([p(163,a0),p(163,a1),p(130,(a0+a1)/2)],fill=(230,248,255,40 if i%2 else 78))
    return Image.alpha_composite(im,shine.filter(ImageFilter.GaussianBlur(.65)))
def arr(p):return np.asarray(p.convert("RGBA"),dtype=np.float32)/255
base=arr(Image.open(PLATES/"crystal.png"))
def foreground(source):
    """Approximate foreground from the composited original artwork using its alpha channel.
    Never substitute a new text abbreviation for a captured logo."""
    c=arr(source); ba=base[:,:,3]; ca=c[:,:,3]
    a=np.clip((ca-ba)/np.maximum(1-ba,1e-4),0,1)
    # Suppress the outer crystal rim; central artwork is at most 214 px wide.
    a*=((np.abs(dx)<.74)&(np.abs(dy)<.74))
    rgb=(c[:,:,:3]*ca[...,None]-base[:,:,:3]*ba[...,None]*(1-a[...,None]))/np.maximum(a[...,None],1e-4)
    return image(np.dstack((np.clip(rgb,0,1),a)))
art={key:foreground(Image.open(ROOT/"crystal"/(key+".png"))) for key in KEYS}
for style in STYLES[2:]:
    bg=plate(style);bg.save(PLATES/(style+".png"))
    dest=ROOT/style;dest.mkdir(parents=True,exist_ok=True)
    for key in KEYS:
        out=Image.alpha_composite(bg,art[key]);out.save(dest/(key+".png"))
        assert out.getpixel((0,0))[3]==0
        assert out.tobytes()!=bg.tobytes(),(style,key,"missing artwork")
def xml(root,path):
    ET.indent(root,space="  ")
    ET.ElementTree(root).write(path,encoding="utf-8",xml_declaration=True)
mapping=ET.parse(GENERATED/"appfilter.xml").getroot()
assert all(i.attrib["drawable"].startswith("crystal_") for i in mapping.iter("item"))
for style,title in zip(STYLES,TITLES):
    dest=Path("iconpacks/build/generated/packs")/(style+"stock" if STOCK else style)
    title=title+("・內建圖案" if STOCK else "・手機原圖")
    res=dest/"res"; assets=dest/"assets"
    for p in (res/"drawable-nodpi",res/"xml",res/"values",assets):p.mkdir(parents=True,exist_ok=True)
    src=ROOT if style=="glass" else ROOT/style
    assert {p.stem for p in src.glob("*.png")}==set(KEYS),style
    for key in KEYS:
        f=src/(key+".png")
        with Image.open(f) as im:
            assert im.mode=="RGBA" and im.size==(384,384) and im.getpixel((0,0))[3]==0,(style,key)
            im.load()
        copyfile(f,res/"drawable-nodpi"/("pack_"+key+".png"))
    appfilter=ET.Element("resources")
    for item in mapping.iter("item"):
        key=item.attrib["drawable"][8:]
        assert key in KEYS,key
        ET.SubElement(appfilter,"item",component=item.attrib["component"],drawable="pack_"+key)
    xml(appfilter,res/"xml"/"appfilter.xml");copyfile(res/"xml"/"appfilter.xml",assets/"appfilter.xml")
    drawables=ET.Element("resources");ET.SubElement(drawables,"category",title=title)
    values=ET.Element("resources");string_array=ET.SubElement(values,"string-array",name="icon_pack")
    for key in KEYS:
        ET.SubElement(drawables,"item",drawable="pack_"+key)
        ET.SubElement(string_array,"item").text="pack_"+key
    xml(drawables,res/"xml"/"drawable.xml");copyfile(res/"xml"/"drawable.xml",assets/"drawable.xml")
    xml(values,res/"values"/"icon_pack.xml")
    assert len(list(appfilter.iter("item")))==len(list(mapping.iter("item")))
    print(style, len(KEYS), "icons",len(list(appfilter.iter("item"))),"component mappings")
for key in KEYS:
    hashes={sha256((ROOT/("crystal" if s=="crystal" else s)/(key+".png") if s!="glass" else ROOT/(key+".png")).read_bytes()).hexdigest() for s in STYLES}
    assert len(hashes)==7,key
print("Validated 889 distinct themed assets across seven packs.")
