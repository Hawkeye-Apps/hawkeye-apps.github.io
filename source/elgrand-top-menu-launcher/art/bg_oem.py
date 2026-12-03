# OEM-match background tile (E51 Elgrand Apps Spec, section 8): near-black with fine grey speckle
# in short horizontal runs; 58% dark (~25), 28% mid (~39), 14% light flecks (~62); runs of 1-3 cells;
# +-5 large-scale mottle; very slight cool tint; 2-pixel cells, drawn 1:1 with no filtering. Tileable.
import math, random
from PIL import Image
random.seed(51)
T, CELL = 256, 2
N = T // CELL
grid = [[0] * N for _ in range(N)]
for y in range(N):
    x = 0
    while x < N:
        r = random.random()
        base, jit = (25, 4) if r < 0.58 else (39, 6) if r < 0.86 else (62, 12)   # spec: dark / mid / light flecks
        v = base + random.randint(-jit, jit)
        run = random.choice((1, 1, 2, 2, 3))
        for k in range(run): grid[y][(x + k) % N] = v
        x += run
def mottle(x, y):   # tileable low-frequency variation, +-5
    a = 2 * math.pi * x / T; b = 2 * math.pi * y / T
    return 5 * (0.5 * math.sin(a + 0.7) * math.cos(b) + 0.3 * math.sin(2 * a + 3 * b + 1.1) + 0.2 * math.cos(3 * a - 2 * b))
im = Image.new('RGB', (T, T)); px = im.load()
for y in range(T):
    for x in range(T):
        g = grid[y // CELL][x // CELL] + mottle(x, y)
        g = max(0, min(255, round(g)))
        px[x, y] = (g, min(255, round(g + 0.5)), min(255, g + 3))   # very slight cool tint: G +0.5, B +3
im.save('res/drawable-nodpi/bg_oem.png')
L = [sum(p) / 3 for p in im.getdata()]
print('mean grey %.1f' % (sum(L) / len(L)))
