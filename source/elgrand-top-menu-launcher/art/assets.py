import random, math
from PIL import Image, ImageDraw, ImageFilter
OUT='res/drawable-nodpi/'
random.seed(7)
# --- mottled background tile (tileable) ---
T=256
im=Image.new('RGB',(T,T))
px=im.load()
base=[[0]*T for _ in range(T)]
# low-freq blotches (tileable by wrapping)
blot=Image.new('L',(T,T),0); bd=ImageDraw.Draw(blot)
for _ in range(260):
    x,y=random.randrange(T),random.randrange(T); r=random.randint(2,7); v=random.randint(0,60)
    for dx in (-T,0,T):
        for dy in (-T,0,T):
            bd.ellipse([x+dx-r,y+dy-r,x+dx+r,y+dy+r],fill=v)
blot=blot.filter(ImageFilter.GaussianBlur(1.6)); bp=blot.load()
for y in range(T):
    for x in range(T):
        n=random.randint(-9,9)
        v=26+n+bp[x,y]//6
        px[x,y]=(v,v,max(0,v-2))
im.save(OUT+'bg_tile.png')

S=512  # draw size, saved 192
def save(img,name): img.resize((192,192),Image.LANCZOS).save(OUT+name)
def new(): return Image.new('RGBA',(S,S),(0,0,0,0))
ORANGE=(255,150,40,255); WHITE=(240,240,240,255); GREY=(150,150,155,255); DARK=(30,30,32,255)

# 1 radio tower (like FM 一般情報)
im=new(); d=ImageDraw.Draw(im)
top=(256,90); L=(150,470); R=(362,470)
for a,b in [(top,L),(top,R)]: d.line([a,b],fill=WHITE,width=22)
ys=[170,250,330,410]
for i,y in enumerate(ys):
    t=(y-90)/380; xl=256-106*t; xr=256+106*t
    d.line([(xl,y),(xr,y)],fill=WHITE,width=14)
    if i<len(ys)-1:
        y2=ys[i+1]; t2=(y2-90)/380
        d.line([(xl,y),(256+106*t2,y2)],fill=GREY,width=10); d.line([(xr,y),(256-106*t2,y2)],fill=GREY,width=10)
d.rectangle([226,120,286,140],fill=WHITE)
for s in (-1,1):
    for k,r in enumerate((70,120)):
        cx=256+s*(40+r*0.7); 
        pts=[(cx,60+k*10),(cx+s*24,90+k*10),(cx-s*4,110+k*10),(cx+s*22,150+k*10)]
        d.line(pts,fill=ORANGE,width=16,joint='curve')
save(im,'ic_radio.png')

# 2 video film strip
im=new(); d=ImageDraw.Draw(im)
d.rounded_rectangle([70,110,442,402],radius=28,fill=WHITE)
d.rectangle([140,110,372,402],fill=DARK)
for y in range(132,402,62):
    d.rounded_rectangle([88,y,122,y+34],radius=6,fill=DARK); d.rounded_rectangle([390,y,424,y+34],radius=6,fill=DARK)
d.polygon([(205,180),(205,332),(330,256)],fill=ORANGE)
save(im,'ic_video.png')

# 3 youtube-ish: TV with red play
im=new(); d=ImageDraw.Draw(im)
d.rounded_rectangle([56,100,456,380],radius=34,fill=(200,200,205,255))
d.rounded_rectangle([82,124,430,356],radius=20,fill=DARK)
d.ellipse([186,170,326,310],fill=ORANGE)
d.polygon([(236,200),(236,280),(298,240)],fill=WHITE)
d.rectangle([226,380,286,420],fill=GREY); d.rounded_rectangle([160,416,352,440],radius=10,fill=GREY)
save(im,'ic_tube.png')

# 4 gamepad
im=new(); d=ImageDraw.Draw(im)
body=(225,225,230,255)
d.rounded_rectangle([70,170,442,330],radius=70,fill=body)
d.ellipse([60,220,210,420],fill=body); d.ellipse([302,220,452,420],fill=body)
d.rectangle([118,240,164,260],fill=ORANGE); d.rectangle([131,227,151,273],fill=ORANGE)
d.rectangle([118,238,164,262],fill=ORANGE); d.rectangle([129,215,153,285],fill=ORANGE)
for (x,y,c) in [(360,210,ORANGE),(398,248,ORANGE),(322,248,ORANGE),(360,286,ORANGE)]:
    d.ellipse([x-17,y-17,x+17,y+17],fill=c)
d.ellipse([190,290,240,340],fill=DARK); d.ellipse([272,290,322,340],fill=DARK)
save(im,'ic_game.png')

# 5 android auto-ish: phone + car nav chevron on blue
im=new(); d=ImageDraw.Draw(im)
d.ellipse([56,56,456,456],fill=(40,32,26,255)); d.ellipse([70,70,442,442],fill=ORANGE); d.ellipse([92,92,420,420],outline=(255,214,150,255),width=8)
d.polygon([(256,130),(370,380),(256,325),(142,380)],fill=WHITE)
d.polygon([(256,130),(256,325),(142,380)],fill=(222,222,226,255))
save(im,'ic_auto.png')

# 6 apps grid
im=new(); d=ImageDraw.Draw(im)
for i in range(3):
    for j in range(3):
        x=96+i*116; y=96+j*116
        c=ORANGE if (i+j)%2==0 else WHITE
        d.rounded_rectangle([x,y,x+88,y+88],radius=18,fill=c)
save(im,'ic_apps.png')

# gear
im=new(); d=ImageDraw.Draw(im)
for k in range(8):
    a=k*math.pi/4
    pts=[]
    for da,r in [(-0.2,150),(-0.14,205),(0.14,205),(0.2,150)]:
        pts.append((256+r*math.cos(a+da),256+r*math.sin(a+da)))
    d.polygon(pts,fill=ORANGE)
d.ellipse([96,96,416,416],fill=ORANGE); d.ellipse([196,196,316,316],fill=(0,0,0,0))
save(im,'ic_gear.png')

# launcher icon: orange "N" style? use mini menu button
im=Image.new('RGBA',(S,S),(0,0,0,0)); d=ImageDraw.Draw(im)
d.rounded_rectangle([20,20,492,492],radius=90,fill=(28,28,28,255))
for k in range(5): d.line([(70,130+k*22),(442,130+k*22)],fill=(210,120,50,255),width=8)
d.rounded_rectangle([70,270,442,420],radius=30,fill=(250,165,50,255))
d.rounded_rectangle([70,270,442,330],radius=30,fill=(255,215,110,255))
d.rectangle([70,310,442,345],fill=(250,175,60,255))
im.resize((192,192),Image.LANCZOS).save(OUT+'ic_launcher.png')
print('ok')
