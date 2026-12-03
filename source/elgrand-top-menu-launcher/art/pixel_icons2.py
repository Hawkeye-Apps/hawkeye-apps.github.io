# 38-cell bar glyphs for v4.8: back (return arrow) and music note. White artwork takes the tint; 1-cell outline #B0101010.
from PIL import Image, ImageDraw, ImageFilter
n, k = 38, 8
def finish(g, name):
    g = g.resize((n, n), Image.LANCZOS).point(lambda a: 255 if a >= 96 else 0)
    o = g.filter(ImageFilter.MaxFilter(3)); out = Image.new('RGBA', (n, n), (0, 0, 0, 0))
    out.paste(Image.new('RGBA', (n, n), (16, 16, 16, 176)), (0, 0), o); out.paste(Image.new('RGBA', (n, n), (255, 255, 255, 255)), (0, 0), g)
    out.save('res/drawable-nodpi/' + name + '.png')
g = Image.new('L', (n * k, n * k), 0); d = ImageDraw.Draw(g)
d.arc([12 * k, 8 * k, 33 * k, 29 * k], -90, 90, fill=255, width=5 * k)
d.rectangle([12 * k, 26 * k, 23 * k, 29 * k + 2], fill=255); d.rectangle([14 * k, 8 * k, 23 * k, 11 * k + 2], fill=255)
d.polygon([(4 * k, 9.5 * k), (15 * k, 1 * k), (15 * k, 18 * k)], fill=255)
finish(g, 'ic_back')
g = Image.new('L', (n * k, n * k), 0); d = ImageDraw.Draw(g)
d.ellipse([5 * k, 25 * k, 15 * k, 33 * k], fill=255); d.ellipse([22 * k, 22 * k, 32 * k, 30 * k], fill=255)
d.rectangle([12 * k, 7 * k, 15 * k, 29 * k], fill=255); d.rectangle([29 * k, 4 * k, 32 * k, 26 * k], fill=255)
d.polygon([(12 * k, 7 * k), (32 * k, 3 * k), (32 * k, 9 * k), (12 * k, 13 * k)], fill=255)
finish(g, 'ic_note')
# v5.8: screensaver glyph - a little screen with hills and a moon
g = Image.new('L', (n * k, n * k), 0); d = ImageDraw.Draw(g)
d.rounded_rectangle([2 * k, 5 * k, 36 * k, 30 * k], radius=3 * k, outline=255, width=3 * k)
d.polygon([(6 * k, 27 * k), (14 * k, 17 * k), (20 * k, 23 * k), (25 * k, 19 * k), (33 * k, 27 * k)], fill=255)
d.ellipse([24 * k, 9 * k, 31 * k, 16 * k], fill=255); d.ellipse([22 * k, 7 * k, 28 * k, 13 * k], fill=0)
d.rectangle([16 * k, 31 * k, 22 * k, 34 * k], fill=255); d.rectangle([11 * k, 34 * k, 27 * k, 36 * k], fill=255)
finish(g, 'ic_saver')
