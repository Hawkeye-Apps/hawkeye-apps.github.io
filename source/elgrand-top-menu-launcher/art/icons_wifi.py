from PIL import Image, ImageDraw
S=512; OUT='res/drawable-nodpi/'
def wifi(col, dot, slash):
    im=Image.new('RGBA',(S,S),(0,0,0,0)); d=ImageDraw.Draw(im)
    cx,cy=256,400
    for r in (300,205,110):
        d.arc([cx-r,cy-r,cx+r,cy+r],start=225,end=315,fill=col,width=52)
    d.ellipse([cx-36,cy-36,cx+36,cy+36],fill=dot)
    if slash:
        d.line([(100,450),(420,70)],fill=(30,30,32,255),width=70)
        d.line([(100,450),(420,70)],fill=(170,170,175,255),width=38)
    return im.resize((192,192),Image.LANCZOS)
wifi((255,150,40,255),(240,240,240,255),False).save(OUT+'ic_wifi_on.png')
wifi((120,120,126,255),(120,120,126,255),True).save(OUT+'ic_wifi_off.png')
