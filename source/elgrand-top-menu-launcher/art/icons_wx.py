# Weather icons in the plate-icon scheme (silver metal + amber accents, 48-cell, bevel, dark outline). Untinted.
import math
src = open('art/icons3d.py').read(); exec(src[:src.index('def radio')])

def cloud_shape(ox=0, oy=0, k=1.0):
    def f(d):
        e = lambda x0, y0, x1, y1: d.ellipse([c(ox + x0 * k), c(oy + y0 * k), c(ox + x1 * k), c(oy + y1 * k)], fill=255)
        e(4, 20, 20, 36); e(13, 11, 33, 31); e(26, 17, 42, 33)
        d.rounded_rectangle([c(ox + 8 * k), c(oy + 24 * k), c(ox + 40 * k), c(oy + 36 * k)], radius=c(6 * k), fill=255)
    return f

def sun_at(I, cx, cy, r, rays=True):
    if rays:
        for i in range(8):
            a = math.radians(i * 45 + 22.5); x0, y0 = cx + math.cos(a) * (r + 2.2), cy + math.sin(a) * (r + 2.2); x1, y1 = cx + math.cos(a) * (r + 6), cy + math.sin(a) * (r + 6)
            amber(I, lambda d, x0=x0, y0=y0, x1=x1, y1=y1: d.line([(c(x0), c(y0)), (c(x1), c(y1))], fill=255, width=c(2.6)), bevel=False)
    amber(I, lambda d: d.ellipse([c(cx - r), c(cy - r), c(cx + r), c(cy + r)], fill=255))

def sun():
    I = Icon(); sun_at(I, 24, 24, 11); return I
def moon():
    I = Icon()
    def f(d): d.ellipse([c(9), c(7), c(39), c(37)], fill=255)
    m = I.fill(f, AMB[0], AMB[1])
    from PIL import ImageDraw
    cut = Image.new('L', (S, S), 0); ImageDraw.Draw(cut).ellipse([c(18), c(2), c(46), c(30)], fill=255)
    a = I.im.split()[3]; I.im.putalpha(ImageChops.subtract(a, cut)); m = ImageChops.subtract(m, cut); I.shade(m, 0.8, 0.8)
    return I
def cloud():
    I = Icon(); metal(I, cloud_shape(1, 2)); return I
def partly():
    I = Icon(); sun_at(I, 17, 17, 9); metal(I, cloud_shape(5, 9, 0.9)); return I
def rain():
    I = Icon(); metal(I, cloud_shape(1, -6))
    for x, y in ((13, 34), (22, 37), (31, 34), (17, 43), (27, 43)):
        metal(I, lambda d, x=x, y=y: d.line([(c(x + 1.5), c(y - 2.5)), (c(x - 1), c(y + 2.5))], fill=255, width=c(2.4)), bevel=False)
    return I
def showers():
    I = Icon(); sun_at(I, 15, 12, 7); metal(I, cloud_shape(4, -1, 0.9))
    for x, y in ((16, 39), (25, 42), (34, 39)):
        metal(I, lambda d, x=x, y=y: d.line([(c(x + 1.5), c(y - 2.5)), (c(x - 1), c(y + 2.5))], fill=255, width=c(2.4)), bevel=False)
    return I
def fog():
    I = Icon(); metal(I, cloud_shape(1, -7))
    for y, x0, x1 in ((33, 6, 42), (39, 10, 38), (45, 6, 34)):
        metal(I, lambda d, y=y, x0=x0, x1=x1: d.rounded_rectangle([c(x0), c(y - 1.4), c(x1), c(y + 1.4)], radius=c(1.4), fill=255), bevel=False)
    return I
def snow():
    I = Icon(); metal(I, cloud_shape(1, -6))
    for x, y in ((13, 36), (24, 39), (35, 36), (18, 44), (30, 44)):
        metal(I, lambda d, x=x, y=y: d.ellipse([c(x - 2), c(y - 2), c(x + 2), c(y + 2)], fill=255), bevel=False)
    return I
def thunder():
    I = Icon(); metal(I, cloud_shape(1, -6))
    amber(I, lambda d: d.polygon([(c(26), c(26)), (c(16), c(38)), (c(23), c(38)), (c(19), c(47)), (c(32), c(33)), (c(25), c(33)), (c(29), c(26))], fill=255))
    return I
def warn():
    I = Icon(); amber(I, lambda d: d.polygon([(c(24), c(5)), (c(45), c(42)), (c(3), c(42))], fill=255))
    I.solid(lambda d: (d.rectangle([c(22), c(16), c(26), c(31)], fill=255), d.ellipse([c(21.8), c(33.5), c(26.2), c(37.9)], fill=255)), (70, 40, 6))
    return I
def trend_down():
    I = Icon()
    metal(I, lambda d: (d.line([(c(5), c(14)), (c(17), c(26)), (c(25), c(18)), (c(38), c(31))], fill=255, width=c(4.5), joint='curve'),
                        d.polygon([(c(42), c(36)), (c(42), c(22)), (c(28), c(36))], fill=255)))
    return I

def trend_up():
    I = Icon()
    metal(I, lambda d: (d.line([(c(5), c(34)), (c(17), c(22)), (c(25), c(30)), (c(38), c(17))], fill=255, width=c(4.5), joint='curve'),
                        d.polygon([(c(42), c(12)), (c(42), c(26)), (c(28), c(12))], fill=255)))
    return I
def trend_flat():
    I = Icon()
    metal(I, lambda d: (d.line([(c(4), c(24)), (c(34), c(24))], fill=255, width=c(4.5)),
                        d.polygon([(c(44), c(24)), (c(32), c(15)), (c(32), c(33))], fill=255)))
    return I

for n, f in (('sun', sun), ('moon', moon), ('cloud', cloud), ('partly', partly), ('rain', rain), ('showers', showers),
             ('fog', fog), ('snow', snow), ('thunder', thunder), ('warn', warn), ('trend', trend_down), ('trend_up', trend_up), ('trend_flat', trend_flat)):
    save('wx_' + n, f())
print('ok')
