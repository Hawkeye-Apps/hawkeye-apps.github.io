# E51 spec section 9: single-colour glyph icons for the hint bar (cog, Wi-Fi), early-2000s style.
# The button-plate icons are the 3D colour set in art/icons3d.py.
# Single-colour artwork (white = takes the day/night tint, black = details that stay black),
# drawn at 10x then reduced to a 38-cell grid: alpha < 96 -> clear, the rest solid,
# plus a 1-cell dark outline (#B0101010). The app enlarges them without smoothing.
import math
from PIL import Image, ImageDraw
G, K = 38, 10
S = G * K
W, B = (255, 255, 255, 255), (0, 0, 0, 255)
OUT = 'res/drawable-nodpi/'

def cells(im):
    px = im.load(); out = Image.new('RGBA', (G, G), (0, 0, 0, 0)); op = out.load()
    for cy in range(G):
        for cx in range(G):
            a = l = 0
            for y in range(cy * K, cy * K + K):
                for x in range(cx * K, cx * K + K):
                    r, g, b, al = px[x, y]; a += al; l += al * (r + g + b) / 3
            a /= K * K
            if a < 96: continue
            op[cx, cy] = W if l / (a * K * K) > 128 else B
    edge = []
    for cy in range(G):
        for cx in range(G):
            if op[cx, cy][3]: continue
            if any(0 <= cx + dx < G and 0 <= cy + dy < G and op[cx + dx, cy + dy][3] == 255
                   for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
                edge.append((cx, cy))
    for p in edge: op[p] = (16, 16, 16, 0xB0)
    return out

def make(name, draw):
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    draw(d); cells(im).save(OUT + name + '.png')

c = lambda v: int(round(v * K))   # cell units -> drawing pixels

def gear(d):
    for k in range(8):
        a = k * math.pi / 4; pts = []
        for da, rr in ((-0.22, 11), (-0.15, 16), (0.15, 16), (0.22, 11)):
            pts.append((c(19) + c(rr) * math.cos(a + da), c(19) + c(rr) * math.sin(a + da)))
        d.polygon(pts, fill=W)
    d.ellipse([c(7), c(7), c(31), c(31)], fill=W); d.ellipse([c(14), c(14), c(24), c(24)], fill=B)
make('ic_gear', gear)   # v5.6: back on the home bar (white glyph, black hub)

def wifi(slash):
    def f(d):
        for rr in (25, 17.5, 10):
            d.arc([c(19) - c(rr), c(33) - c(rr), c(19) + c(rr), c(33) + c(rr)], 222, 318, fill=W, width=c(3.6))
        d.ellipse([c(16.5), c(30), c(21.5), c(35)], fill=W)
        if slash:
            d.line([(c(6), c(35)), (c(33), c(4))], fill=B, width=c(5)); d.line([(c(6), c(35)), (c(33), c(4))], fill=W, width=c(2.5))
    return f
make('ic_wifi_on', wifi(False)); make('ic_wifi_off', wifi(True))

