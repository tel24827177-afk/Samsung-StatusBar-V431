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
