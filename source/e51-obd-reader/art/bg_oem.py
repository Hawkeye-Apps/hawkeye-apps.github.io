# OEM grain tile (E51 Elgrand Apps Spec section 8): 128-cell grain enlarged x2 without smoothing.
import random, math, sys
from PIL import Image
random.seed(51); n = 128
img = Image.new('RGB', (n, n)); px = img.load()
for y in range(n):
    x = 0
    while x < n:
        r = random.random()
        g = random.gauss(25, 4) if r < .58 else (random.gauss(39, 6) if r < .86 else random.gauss(62, 12))
        for _ in range(random.randint(1, 3)):
            if x >= n: break
            m = 5 * math.sin(2 * math.pi * x / n) * math.cos(2 * math.pi * y / n)
            v = g + m
            px[x, y] = (int(max(0, min(255, v))), int(max(0, min(255, v + .5))), int(max(0, min(255, v + 3))))
            x += 1
img.resize((256, 256), Image.NEAREST).save(sys.argv[1], optimize=True)
