# Plate icons in the RADIO icon's scheme (chosen 26 Oct 2026): silver/grey metal lit left -> shaded right,
# yellow -> orange accents, dark details; drawn at 10x, reduced to a 48-cell grid, bevel + dark outline. Untinted.
import math
from PIL import Image, ImageDraw, ImageFilter, ImageChops
G, K = 48, 10
S = G * K
OUT = 'res/drawable-nodpi/'
c = lambda v: int(round(v * K))

def grad(box, c1, c2, horiz=False):
    x0, y0, x1, y1 = box; im = Image.new('RGBA', (S, S)); d = ImageDraw.Draw(im)
    n = max(1, (x1 - x0) if horiz else (y1 - y0))
    for i in range(int(n) + 1):
        t = i / n; col = tuple(int(c1[k] + (c2[k] - c1[k]) * t) for k in range(3)) + (255,)
        if horiz: d.line([(x0 + i, 0), (x0 + i, S)], fill=col)
        else: d.line([(0, y0 + i), (S, y0 + i)], fill=col)
    if horiz:
        d.rectangle([0, 0, x0, S], fill=c1 + (255,)); d.rectangle([x1, 0, S, S], fill=c2 + (255,))
    else:
        d.rectangle([0, 0, S, y0], fill=c1 + (255,)); d.rectangle([0, y1, S, S], fill=c2 + (255,))
    return im

class Icon:
    def __init__(self): self.im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    def fill(self, shape, c1, c2=None, horiz=False):
        """shape(draw) paints white on a mask; fill it with a gradient across its own bounds."""
        m = Image.new('L', (S, S), 0); shape(ImageDraw.Draw(m))
        bb = m.getbbox()
        if not bb: return m
        g = grad(bb, c1, c2 or c1, horiz)
        self.im.paste(g, (0, 0), m); return m
    def solid(self, shape, col): return self.fill(shape, col, col)
    def shade(self, m, dx=1.2, dy=1.2, dark=0.55, light=1.35):
        """3D bevel: light top-left edge, dark bottom-right edge inside the mask."""
        sh = ImageChops.offset(m, c(dx), c(dy)); inner_dark = ImageChops.subtract(m, sh)    # top-left rim
        sh2 = ImageChops.offset(m, -c(dx), -c(dy)); inner_light = ImageChops.subtract(m, sh2) # bottom-right rim
        px = self.im.load(); a = inner_dark.load(); b = inner_light.load()
        for y in range(S):
            for x in range(S):
                if a[x, y] > 128:
                    r, g, bl, al = px[x, y]; px[x, y] = (min(255, int(r * light + 20)), min(255, int(g * light + 20)), min(255, int(bl * light + 20)), al)
                elif b[x, y] > 128:
                    r, g, bl, al = px[x, y]; px[x, y] = (int(r * dark), int(g * dark), int(bl * dark), al)

def reduce(im):
    """48-cell reduction: alpha < 96 clear, else solid with the cell's average colour; 1-cell dark outline."""
    small = im.resize((G, G), Image.BOX); px = small.load()
    out = Image.new('RGBA', (G, G), (0, 0, 0, 0)); op = out.load()
    for y in range(G):
        for x in range(G):
            r, g, b, a = px[x, y]
            if a >= 96:
                k = 255 / a; op[x, y] = (min(255, int(r * k)) if False else r, g, b, 255)
    # BOX on RGBA averages unpremultiplied colours weighted oddly at edges; good enough at 10x.
    edge = []
    for y in range(G):
        for x in range(G):
            if op[x, y][3]: continue
            if any(0 <= x + dx < G and 0 <= y + dy < G and op[x + dx, y + dy][3] == 255 for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
                edge.append((x, y))
    for p in edge: op[p] = (14, 12, 12, 0xD8)
    return out

def save(name, ic): reduce(ic.im).save(OUT + name + '.png')

MET = ((246, 246, 250), (150, 152, 160))     # radio mast silver
MET_D = ((150, 152, 160), (70, 72, 80))      # darker metal for insets
AMB = ((255, 236, 90), (255, 150, 30))       # radio wave yellow -> orange
DARK = ((60, 60, 66), (18, 18, 22))
def metal(I, shape, horiz=True, bevel=True):
    m = I.fill(shape, MET[0], MET[1], horiz=horiz)
    if bevel: I.shade(m)
    return m
def amber(I, shape, bevel=True):
    m = I.fill(shape, AMB[0], AMB[1])
    if bevel: I.shade(m, 0.8, 0.8)
    return m

def radio():   # unchanged design (the one you like)
    I = Icon()
    def legs(d):
        d.line([(c(24), c(10)), (c(13), c(44))], fill=255, width=c(3)); d.line([(c(24), c(10)), (c(35), c(44))], fill=255, width=c(3))
        for y in (18, 26, 34, 41):
            t = (y - 10) / 34; d.line([(c(24 - 11 * t), c(y)), (c(24 + 11 * t), c(y))], fill=255, width=c(2))
        for y0, y1 in ((18, 26), (26, 34), (34, 41)):
            t0, t1 = (y0 - 10) / 34, (y1 - 10) / 34
            d.line([(c(24 - 11 * t0), c(y0)), (c(24 + 11 * t1), c(y1))], fill=255, width=c(1.4))
            d.line([(c(24 + 11 * t0), c(y0)), (c(24 - 11 * t1), c(y1))], fill=255, width=c(1.4))
        d.rectangle([c(22), c(7), c(26), c(12)], fill=255)
    I.fill(legs, MET[0], MET[1], horiz=True)
    for sx in (-1, 1):
        for k in (0, 1):
            x0 = 24 + sx * (6 + k * 5)
            I.fill(lambda d, x0=x0, sx=sx: d.line([(c(x0), c(2)), (c(x0 + sx * 2.5), c(5)), (c(x0), c(8)), (c(x0 + sx * 2.5), c(11)), (c(x0), c(14))], fill=255, width=c(2.2)), AMB[0], AMB[1])
    return I

def video():   # silver film strip, dark frame window, amber play disc
    I = Icon()
    metal(I, lambda d: d.rounded_rectangle([c(3), c(9), c(45), c(39)], radius=c(3), fill=255))
    I.fill(lambda d: d.rectangle([c(10), c(12), c(38), c(36)], fill=255), DARK[0], DARK[1])
    for y in (12, 18, 24, 30):
        for x in (5, 40): I.solid(lambda d, x=x, y=y: d.rectangle([c(x), c(y), c(x + 3), c(y + 3.5)], fill=255), (40, 40, 46))
    amber(I, lambda d: d.ellipse([c(16), c(14), c(32), c(34)], fill=255))
    I.solid(lambda d: d.polygon([(c(21.5), c(18.5)), (c(21.5), c(29.5)), (c(29), c(24))], fill=255), (70, 40, 6))
    return I

def tube():    # silver TV, dark screen, amber play button
    I = Icon()
    metal(I, lambda d: d.rounded_rectangle([c(2), c(7), c(46), c(37)], radius=c(4), fill=255))
    I.fill(lambda d: d.rounded_rectangle([c(6), c(11), c(42), c(33)], radius=c(2), fill=255), DARK[0], DARK[1])
    I.fill(lambda d: d.polygon([(c(6), c(11)), (c(26), c(11)), (c(12), c(33)), (c(6), c(33))], fill=255), (88, 88, 96), (40, 40, 46))
    amber(I, lambda d: d.rounded_rectangle([c(15), c(15), c(33), c(29)], radius=c(4.5), fill=255))
    I.solid(lambda d: d.polygon([(c(21.5), c(18)), (c(21.5), c(26)), (c(28), c(22))], fill=255), (70, 40, 6))
    metal(I, lambda d: (d.rectangle([c(21), c(37), c(27), c(41)], fill=255), d.rounded_rectangle([c(14), c(41), c(34), c(45)], radius=c(1.5), fill=255)))
    return I

def game():    # silver pad, dark d-pad, amber buttons
    I = Icon()
    def body(d):
        d.rounded_rectangle([c(5), c(15), c(43), c(32)], radius=c(8), fill=255)
        d.ellipse([c(3), c(21), c(20), c(42)], fill=255); d.ellipse([c(28), c(21), c(45), c(42)], fill=255)
    metal(I, body)
    I.fill(lambda d: (d.rectangle([c(9), c(23), c(18), c(26.5)], fill=255), d.rectangle([c(11.8), c(20), c(15.2), c(29.5)], fill=255)), DARK[0], DARK[1])
    for (x, y) in ((35, 19.5), (39, 23.5), (31, 23.5), (35, 27.5)):
        amber(I, lambda d, x=x, y=y: d.ellipse([c(x - 2.3), c(y - 2.3), c(x + 2.3), c(y + 2.3)], fill=255), bevel=False)
    I.fill(lambda d: (d.ellipse([c(17), c(30), c(22), c(35)], fill=255), d.ellipse([c(26), c(30), c(31), c(35)], fill=255)), DARK[0], DARK[1])
    return I

def livetv():  # silver TV with rabbit-ear aerial, amber "ON AIR" waves on a dark screen
    I = Icon()
    metal(I, lambda d: (d.line([(c(24), c(13)), (c(15), c(3))], fill=255, width=c(1.8)), d.line([(c(24), c(13)), (c(33), c(3))], fill=255, width=c(1.8))), bevel=False)
    amber(I, lambda d: (d.ellipse([c(13), c(1), c(17), c(5)], fill=255), d.ellipse([c(31), c(1), c(35), c(5)], fill=255)), bevel=False)
    metal(I, lambda d: d.rounded_rectangle([c(3), c(12), c(45), c(41)], radius=c(4), fill=255))
    I.fill(lambda d: d.rounded_rectangle([c(7), c(16), c(35), c(37)], radius=c(2), fill=255), DARK[0], DARK[1])
    for r in (4, 8):
        amber(I, lambda d, r=r: d.arc([c(21 - r), c(26.5 - r), c(21 + r), c(26.5 + r)], 300, 60, fill=255, width=c(1.8)), bevel=False)
        amber(I, lambda d, r=r: d.arc([c(21 - r), c(26.5 - r), c(21 + r), c(26.5 + r)], 120, 240, fill=255, width=c(1.8)), bevel=False)
    amber(I, lambda d: d.ellipse([c(19), c(24.5), c(23), c(28.5)], fill=255), bevel=False)
    for y in (19, 25, 31): I.solid(lambda d, y=y: d.ellipse([c(38), c(y), c(42), c(y + 4)], fill=255), (60, 60, 66))
    return I

def apps():    # 3 x 3 tiles: silver with the centre and corners amber
    I = Icon()
    for i in range(3):
        for j in range(3):
            x, y = 4 + i * 14, 4 + j * 14; hot = (i + j) % 2 == 0
            sh = lambda d, x=x, y=y: d.rounded_rectangle([c(x), c(y), c(x + 12), c(y + 12)], radius=c(2.5), fill=255)
            (amber if hot else metal)(I, sh)
    return I

def buttons(): # button panel, one key lit amber
    I = Icon()
    for i in range(2):
        for j in range(3):
            x, y = 3 + i * 22, 7 + j * 12
            sh = lambda d, x=x, y=y: d.rounded_rectangle([c(x), c(y), c(x + 20), c(y + 10)], radius=c(2), fill=255)
            if (i, j) == (1, 0): amber(I, sh)
            else: m = I.fill(sh, MET_D[0], MET_D[1], horiz=True); I.shade(m, 0.8, 0.8)
    return I

def power():   # silver ring button, amber power symbol
    I = Icon()
    metal(I, lambda d: d.ellipse([c(3), c(3), c(45), c(45)], fill=255))
    I.fill(lambda d: d.ellipse([c(8), c(8), c(40), c(40)], fill=255), DARK[0], DARK[1])
    amber(I, lambda d: (d.arc([c(14), c(14), c(34), c(34)], 300, 240, fill=255, width=c(3.4)), d.rounded_rectangle([c(22.3), c(11), c(25.7), c(25)], radius=c(1.6), fill=255)), bevel=False)
    return I

def hidden():  # silver eye, amber iris, dark slash
    I = Icon()
    metal(I, lambda d: d.ellipse([c(2), c(13), c(46), c(35)], fill=255))
    amber(I, lambda d: d.ellipse([c(16), c(14), c(32), c(34)], fill=255))
    I.solid(lambda d: d.ellipse([c(21), c(19), c(27), c(29)], fill=255), (20, 16, 10))
    I.solid(lambda d: d.ellipse([c(19), c(17), c(22), c(20.5)], fill=255), (255, 255, 240))
    I.fill(lambda d: d.line([(c(8), c(43)), (c(40), c(5))], fill=255, width=c(4.5)), DARK[0], DARK[1])
    return I

def display(): # silver monitor, dark screen, amber sun
    I = Icon()
    metal(I, lambda d: d.rounded_rectangle([c(2), c(6), c(46), c(36)], radius=c(3), fill=255))
    I.fill(lambda d: d.rectangle([c(6), c(10), c(42), c(32)], fill=255), DARK[0], DARK[1])
    for k in range(8):
        a = k * math.pi / 4
        amber(I, lambda d, a=a: d.line([(c(24 + 6.5 * math.cos(a)), c(21 + 6.5 * math.sin(a))), (c(24 + 9.5 * math.cos(a)), c(21 + 9.5 * math.sin(a)))], fill=255, width=c(1.8)), bevel=False)
    amber(I, lambda d: d.ellipse([c(19.5), c(16.5), c(28.5), c(25.5)], fill=255))
    metal(I, lambda d: (d.rectangle([c(21), c(36), c(27), c(40)], fill=255), d.rounded_rectangle([c(14), c(40), c(34), c(44)], radius=c(1.5), fill=255)))
    return I

def gear():    # silver gear, amber hub
    I = Icon()
    def g(d):
        for k in range(8):
            a = k * math.pi / 4; pts = []
            for da, rr in ((-0.22, 14.5), (-0.15, 21), (0.15, 21), (0.22, 14.5)):
                pts.append((c(24 + rr * math.cos(a + da)), c(24 + rr * math.sin(a + da))))
            d.polygon(pts, fill=255)
        d.ellipse([c(9), c(9), c(39), c(39)], fill=255)
    metal(I, g)
    I.fill(lambda d: d.ellipse([c(17), c(17), c(31), c(31)], fill=255), DARK[0], DARK[1])
    amber(I, lambda d: d.ellipse([c(20), c(20), c(28), c(28)], fill=255), bevel=False)
    return I

def info():    # silver van, dark windows, amber "i" (like 運行情報)
    I = Icon()
    metal(I, lambda d: d.polygon([(c(3), c(34)), (c(4), c(26)), (c(9), c(22)), (c(32), c(22)), (c(37), c(23)), (c(45), c(31)), (c(45), c(39)), (c(3), c(39))], fill=255))
    I.fill(lambda d: d.polygon([(c(10), c(24.5)), (c(23), c(24.5)), (c(23), c(30)), (c(9), c(30))], fill=255), DARK[0], DARK[1])
    I.fill(lambda d: d.polygon([(c(26), c(24.5)), (c(33), c(24.5)), (c(40), c(31)), (c(26), c(31))], fill=255), DARK[0], DARK[1])
    for x in (12, 36):
        I.solid(lambda d, x=x: d.ellipse([c(x - 4.5), c(34), c(x + 4.5), c(43)], fill=255), (20, 20, 24))
        I.fill(lambda d, x=x: d.ellipse([c(x - 2), c(36.5), c(x + 2), c(40.5)], fill=255), MET[0], MET[1])
    amber(I, lambda d: (d.ellipse([c(19.5), c(1), c(28.5), c(10)], fill=255), d.rounded_rectangle([c(20), c(11.5), c(28), c(26)], radius=c(1.5), fill=255)))
    I.solid(lambda d: (d.ellipse([c(22.3), c(3.3), c(25.7), c(6.7)], fill=255), d.rectangle([c(22.6), c(14), c(25.4), c(23.5)], fill=255)), (90, 50, 0))
    return I

for n, f in (('radio', radio), ('video', video), ('tube', tube), ('game', game), ('apps', apps),
             ('buttons', buttons), ('power', power), ('hidden', hidden), ('display', display), ('gear', gear), ('info', info)):
    save('ic3_' + n, f())
print('ok')
