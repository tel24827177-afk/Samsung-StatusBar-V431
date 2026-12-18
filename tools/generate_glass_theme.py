"""Original pastel fireworks wallpaper and transparent glass icon assets."""
from PIL import Image, ImageDraw, ImageFilter
import math, random, pathlib, subprocess, tempfile
OUT=pathlib.Path("app/src/main/assets/glass_theme")
OUT.mkdir(parents=True,exist_ok=True)
COL=[(255,186,223),(158,202,255),(199,165,255),(255,221,160),(135,241,238)]
def backdrop(w,h):
    im=Image.new("RGB",(w,h))
    d=ImageDraw.Draw(im)
    for y in range(h):
        t=y/h
        a=(15,16,51); b=(82,57,119); c=(32,38,87)
        u=min(1,t*1.45) if t<.69 else (t-.69)/.31
        lo,hi=(a,b) if t<.69 else (b,c)
        d.line((0,y,w,y),fill=tuple(int(x+(z-x)*u) for x,z in zip(lo,hi)))
    rng=random.Random(9)
    for _ in range(220):
        x=rng.randrange(w);y=rng.randrange(int(h*.8));v=rng.randrange(75,210)
        d.ellipse((x,y,x+1,y+1),fill=(v,v,min(255,v+28)))
    return im
def fireworks(w,h,t,base,still=False):
    im=base.copy()
    light=Image.new("RGB",(w,h)); d=ImageDraw.Draw(light)
    rng=random.Random(72)
    scale=min(w,h)
    centers=[(.24,.21,.28),(.77,.32,.31),(.43,.47,.25),(.87,.13,.15),(.14,.61,.17),(.65,.67,.22)]
    for j,(cx,cy,rr) in enumerate(centers):
        phase=(t+j*.173)%1
        if still:phase=.48+(j%3)*.05
        r=rr*scale*(.25+phase*.91)
        fade=min(1,phase*5,(1-phase)*3.8)
        for k in range(75):
            angle=k*2*math.pi/75+rng.uniform(-.035,.035)
            length=r*rng.uniform(.52,1)
            co=COL[(j+k//19)%len(COL)]
            pts=[]
            for f in (.22,.43,.66,.83,1):
                pts.append((w*cx+math.cos(angle)*length*f,h*cy+math.sin(angle)*length*f+scale*.045*phase*f*f))
            for q in range(4):
                strength=fade*(.15+q*.21)
                d.line([pts[q],pts[q+1]],fill=tuple(int(v*strength) for v in co),width=max(1,int(scale/400)))
            x,y=pts[-1]; rad=max(1,int(scale/420))
            d.ellipse((x-rad,y-rad,x+rad,y+rad),fill=tuple(int(v*fade) for v in co))
    from PIL import ImageChops
    im=ImageChops.add(im,light.filter(ImageFilter.GaussianBlur(max(2,scale/160))),scale=1)
    return ImageChops.add(im,light,scale=1)
for name,w,h in [("cover",720,1600),("inner",1008,1120)]:
    b=backdrop(w,h)
    fireworks(w,h,.5,b,True).save(OUT/(name+".jpg"),quality=94)
    # Silent H.264 loop, 6 seconds at 15 fps, exact repeating phase.
    with tempfile.TemporaryDirectory() as tmp:
        for f in range(90):
            fireworks(w,h,f/90,b).save(pathlib.Path(tmp)/f"{f:03}.jpg",quality=88)
        subprocess.run(["ffmpeg","-y","-loglevel","error","-framerate","15","-i",tmp+"/%03d.jpg","-c:v","libx264","-preset","fast","-crf","23","-pix_fmt","yuv420p","-movflags","+faststart",str(OUT/(name+".mp4"))],check=True)
# Original icon glyphs, not Samsung or third-party trademarks.
from PIL import ImageChops
icons=["phone","camera","gallery","messages","contacts","settings","clock","calendar","folder","browser","flashlight","apps"]
for name in icons:
    n=384; im=Image.new("RGBA",(n,n)); d=ImageDraw.Draw(im)
    import colorsys
    # translucent rainbow glass disk, with dark central body and iridescent rim
    for y in range(n):
        for x in range(n):
            dx=(x-192)/172;dy=(y-192)/172;r=math.hypot(dx,dy)
            if r>1:continue
            hue=(math.atan2(dy,dx)/(2*math.pi)+.62)%1
            edge=math.exp(-((r-.92)/.055)**2)
            gloss=max(0,1-math.hypot(dx+.4,dy+.62)*1.2)
            a=int(min(255,205+50*edge))
            rgb=colorsys.hsv_to_rgb(hue,.52-.25*gloss,.25+.57*edge+.26*gloss)
            im.putpixel((x,y),tuple(int(255*v) for v in rgb)+(a,))
    d=ImageDraw.Draw(im)
    d.arc((28,28,356,356),205,315,fill=(255,255,255,220),width=7)
    d.arc((36,36,348,348),25,125,fill=(148,235,255,190),width=4)
    fg=(245,244,255,255); hi=(177,222,255,255); width=14
    def line(p):d.line(p,fill=fg,width=width,joint="curve")
    def box(b,r=15):d.rounded_rectangle(b,radius=r,outline=fg,width=width)
    if name=="phone":
        d.arc((116,91,267,273),55,185,fill=fg,width=23)
        d.rounded_rectangle((105,105,153,167),radius=16,fill=fg);d.rounded_rectangle((212,236,273,278),radius=16,fill=fg)
    elif name=="camera":
        box((100,133,284,263));d.rounded_rectangle((143,109,218,143),radius=7,fill=fg);d.ellipse((152,151,232,231),outline=hi,width=13)
    elif name=="gallery":
        for k in range(8):
            a=k*math.pi/4;x=192+47*math.cos(a);y=192+47*math.sin(a)
            d.ellipse((x-28,y-28,x+28,y+28),fill=COL[k%5]+(245,))
        d.ellipse((174,174,210,210),fill=fg)
    elif name=="messages":
        box((101,115,283,249),30);line([(132,246),(130,278),(176,248)])
        for x in (148,192,236):d.ellipse((x-8,175,x+8,191),fill=hi)
    elif name=="contacts":
        d.ellipse((156,100,228,172),outline=fg,width=14);d.arc((111,174,273,302),180,360,fill=fg,width=15)
    elif name=="settings":
        for k in range(8):
            a=k*math.pi/4;line([(192+64*math.cos(a),192+64*math.sin(a)),(192+91*math.cos(a),192+91*math.sin(a))])
        d.ellipse((123,123,261,261),outline=fg,width=17);d.ellipse((169,169,215,215),outline=hi,width=11)
    elif name=="clock":
        d.ellipse((105,105,279,279),outline=fg,width=14);line([(192,135),(192,193),(238,216)])
    elif name=="calendar":
        box((110,125,274,275));line([(110,169),(274,169)]);line([(150,104),(150,142)]);line([(234,104),(234,142)])
        for x in (150,192,234):
            for y in (202,238):d.ellipse((x-6,y-6,x+6,y+6),fill=hi)
    elif name=="folder":
        line([(102,252),(102,132),(164,132),(181,155),(280,155),(280,252),(102,252)])
    elif name=="browser":
        d.ellipse((116,116,268,268),outline=fg,width=13);d.ellipse((159,116,225,268),outline=hi,width=9);line([(120,192),(264,192)])
    elif name=="flashlight":
        d.polygon([(131,112),(253,112),(253,151),(217,193),(217,278),(167,278),(167,193),(131,151)],fill=hi);d.line((131,145,253,145),fill=fg,width=12)
    elif name=="apps":
        for x in (143,192,241):
            for y in (143,192,241):d.ellipse((x-13,y-13,x+13,y+13),fill=fg)
    im.save(OUT/(name+".png"))

# TEST142: separate crystal collection; existing 12 PNGs and all wallpapers unchanged.
CRYSTAL=OUT/"crystal"
CRYSTAL.mkdir(exist_ok=True)
extras=["line","chatgpt","chrome","gmail","maps","youtube","calculator","playstore","bank","translate","wifi","notes"]
def glyph_mask(name):
    mask=Image.new("L",(384,384)); d=ImageDraw.Draw(mask)
    def ln(points,w=15): d.line(points,fill=255,width=w,joint="curve")
    def box(b,r=16,w=13): d.rounded_rectangle(b,r,outline=255,width=w)
    if name in icons:
        # Reuse the original vector shapes, not their dark glass backgrounds.
        src=Image.open(OUT/(name+".png")).convert("RGBA")
        for y in range(90,304):
            for x in range(90,294):
                R,G,B,A=src.getpixel((x,y))
                if math.hypot(x-192,y-192)<130 and max(R,G,B)>145:
                    mask.putpixel((x,y),A)
    elif name=="line":
        box((92,116,292,250),44); ln([(125,245),(121,275),(171,248)])
        for x in (140,192,244): d.ellipse((x-9,174,x+9,192),fill=255)
    elif name=="chatgpt":
        for k in range(6):
            a=k*math.pi/3;x=192+48*math.cos(a);y=192+48*math.sin(a)
            d.ellipse((x-40,y-40,x+40,y+40),outline=255,width=12)
    elif name=="chrome":
        d.ellipse((105,105,279,279),outline=255,width=14);d.ellipse((157,157,227,227),outline=255,width=14)
        for a in (0,2*math.pi/3,4*math.pi/3):
            ln([(192+35*math.cos(a),192+35*math.sin(a)),(192+82*math.cos(a+.65),192+82*math.sin(a+.65))],14)
    elif name=="gmail":
        box((99,131,285,253),13);ln([(104,138),(192,204),(280,138)],15)
    elif name=="maps":
        d.ellipse((139,98,245,204),fill=255);d.polygon([(145,176),(239,176),(192,285)],fill=255);d.ellipse((172,130,212,170),fill=0)
    elif name=="youtube":
        box((94,132,290,252),35);d.polygon([(172,154),(172,230),(239,192)],fill=255)
    elif name=="calculator":
        box((125,93,259,291),20);d.rounded_rectangle((146,113,238,157),8,fill=255)
        for x in (157,192,227):
            for y in (184,218,252): d.ellipse((x-9,y-9,x+9,y+9),fill=255)
    elif name=="playstore":
        ln([(134,105),(269,192),(134,279),(134,105)],17)
        ln([(134,105),(220,222)],12);ln([(134,279),(220,162)],12)
    elif name=="bank":
        d.polygon([(100,160),(192,105),(284,160)],fill=255);ln([(104,173),(280,173)],13)
        for x in (130,192,254): ln([(x,184),(x,252)],19)
        ln([(103,264),(281,264)],18)
    elif name=="translate":
        box((100,102,219,226));box((167,157,284,282))
        ln([(122,138),(192,138)],10);ln([(158,120),(158,135)],10);ln([(134,148),(180,192)],11);ln([(180,148),(132,193)],11)
        ln([(195,258),(225,185),(257,258)],12);ln([(208,230),(244,230)],11)
    elif name=="wifi":
        for r in (90,60,30):d.arc((192-r,218-r,192+r,218+r),220,320,fill=255,width=16)
        d.ellipse((182,239,202,259),fill=255)
    elif name=="notes":
        box((125,99,259,285),17)
        for y in (149,185,221):ln([(147,y),(237,y)],11)
    return mask
def crystal(name):
    n=384
    im=Image.new("RGBA",(n,n))
    import colorsys
    for y in range(n):
        for x in range(n):
            dx=(x-192)/172;dy=(y-192)/172;r=math.hypot(dx,dy)
            if r>1:continue
            angle=math.atan2(dy,dx)
            hue=(angle/(2*math.pi)+.66+.12*(1-r))%1
            rim=math.exp(-((r-.935)/.035)**2)
            bevel=math.exp(-((r-.82)/.095)**2)
            gloss=math.exp(-(((dx+.36)/.64)**2+((dy+.66)/.27)**2))
            caustic=math.exp(-(((dx-.25)/.67)**2+((dy-.70)/.19)**2))
            val=min(1,.30+.55*rim+.26*bevel+.55*gloss+.35*caustic)
            rgb=colorsys.hsv_to_rgb(hue,.72*(1-.74*gloss),val)
            alpha=min(255,int((195+58*rim+40*gloss)*min(1,(1-r)*85)))
            im.putpixel((x,y),tuple(int(255*v) for v in rgb)+(alpha,))
    shine=Image.new("RGBA",(n,n));d=ImageDraw.Draw(shine)
    d.arc((32,32,352,352),205,302,fill=(255,255,255,215),width=5)
    d.arc((43,43,341,341),25,110,fill=(180,239,255,180),width=4)
    d.ellipse((68,55,100,67),fill=(255,255,255,190))
    im=Image.alpha_composite(im,shine.filter(ImageFilter.GaussianBlur(.7)))
    mask=glyph_mask(name)
    shadow=Image.new("RGBA",(n,n),(18,10,50,0));shadow.putalpha(mask.filter(ImageFilter.GaussianBlur(5)))
    im=Image.alpha_composite(im,shadow)
    glyph=Image.new("RGBA",(n,n))
    for y in range(90,304):
        for x in range(90,294):
            a=mask.getpixel((x,y))
            if not a:continue
            hue=(.54+(x-90)/204*.56+(y-90)/214*.22)%1
            rgb=colorsys.hsv_to_rgb(hue,.38,.99)
            glyph.putpixel((x,y),tuple(int(v*255) for v in rgb)+(a,))
    im=Image.alpha_composite(im,glyph)
    im.save(CRYSTAL/(name+".png"))
for name in icons+extras: crystal(name)

# TEST143: preserve the existing 24 designs, add individually identified app glyphs.
import json
from PIL import ImageFont
catalog=json.loads(pathlib.Path("tools/crystal_expansion.json").read_text(encoding="utf-8"))
assert len(catalog)==102 and len({x["key"] for x in catalog})==102
assert not ({x["key"] for x in catalog}&set(icons+extras))
expansion={x["key"]:x["glyph"] for x in catalog}
base_glyph_mask=glyph_mask
def glyph_mask(name):
    if name not in expansion:return base_glyph_mask(name)
    mask=Image.new("L",(384,384))
    d=ImageDraw.Draw(mask)
    label=expansion[name]
    for size in range(112,29,-2):
        font=ImageFont.truetype("DejaVuSans-Bold.ttf",size)
        l,t,r,b=d.textbbox((0,0),label,font=font)
        if r-l<=180 and b-t<=154:break
    d.text((192-(r+l)/2,192-(b+t)/2),label,font=font,fill=255)
    assert mask.getbbox(),name
    return mask
for name in expansion:crystal(name)
print("Expanded crystal collection: 126 icons")

# TEST144: differentiate LINE (filled speech bubble with wordmark) and SMS (envelope).
previous_glyph_mask=glyph_mask
def glyph_mask(name):
    if name not in ("line","messages"):return previous_glyph_mask(name)
    mask=Image.new("L",(384,384));d=ImageDraw.Draw(mask)
    if name=="line":
        d.rounded_rectangle((94,121,290,251),radius=44,fill=255)
        d.polygon([(142,238),(133,278),(183,246)],fill=255)
        font=ImageFont.truetype("DejaVuSans-Bold.ttf",53)
        l,t,r,b=d.textbbox((0,0),"LINE",font=font)
        d.text((192-(l+r)/2,184-(t+b)/2),"LINE",font=font,fill=0)
    else:
        d.rounded_rectangle((103,128,281,256),radius=17,outline=255,width=15)
        d.line([(110,138),(192,202),(274,138)],fill=255,width=15,joint="curve")
        d.line([(111,246),(165,190)],fill=255,width=11)
        d.line([(273,246),(219,190)],fill=255,width=11)
    return mask
for name in ("line","messages"):crystal(name)
assert (CRYSTAL/"line.png").read_bytes()!=(CRYSTAL/"messages.png").read_bytes()

# TEST146: original glass finish for every mapped app, preserving the original 12 PNGs.
def original_background():
    im=Image.new("RGBA",(384,384))
    for y in range(384):
        for x in range(384):
            dx=(x-192)/172;dy=(y-192)/172;r=math.hypot(dx,dy)
            if r>1:continue
            hue=(math.atan2(dy,dx)/(2*math.pi)+.62)%1
            edge=math.exp(-((r-.92)/.055)**2)
            gloss=max(0,1-math.hypot(dx+.4,dy+.62)*1.2)
            a=int(min(255,205+50*edge))
            rgb=colorsys.hsv_to_rgb(hue,.52-.25*gloss,.25+.57*edge+.26*gloss)
            im.putpixel((x,y),tuple(int(255*v) for v in rgb)+(a,))
    d=ImageDraw.Draw(im)
    d.arc((28,28,356,356),205,315,fill=(255,255,255,220),width=7)
    d.arc((36,36,348,348),25,125,fill=(148,235,255,190),width=4)
    return im
glass_base=original_background()
for name in extras+list(expansion):
    mask=glyph_mask(name)
    assert mask.getbbox(),name
    glyph=Image.new("RGBA",(384,384),(245,244,255,0))
    glyph.putalpha(mask)
    Image.alpha_composite(glass_base,glyph).save(OUT/(name+".png"))
assert {p.stem for p in OUT.glob("*.png")}=={p.stem for p in CRYSTAL.glob("*.png")}
assert (OUT/"line.png").read_bytes()!=(OUT/"messages.png").read_bytes()
print("Both original glass and crystal collections: 126 icons each")

# TEST147: empty plates for local rendering from installed app artwork.
plates=OUT.parent/"icon_plates"
plates.mkdir(exist_ok=True)
glass_base.save(plates/"glass.png")
saved_mask=glyph_mask
try:
    glyph_mask=lambda name:Image.new("L",(384,384))
    crystal("plate")
    (CRYSTAL/"plate.png").replace(plates/"crystal.png")
finally:
    glyph_mask=saved_mask
for f in plates.glob("*.png"):
    with Image.open(f) as im:
        assert im.mode=="RGBA" and im.size==(384,384) and im.getpixel((0,0))[3]==0
