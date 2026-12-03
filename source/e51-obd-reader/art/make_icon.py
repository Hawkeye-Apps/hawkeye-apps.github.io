# Launcher icon: black tile, tan edge, gold OBD-II connector (family of BT Music / Elgrand Music / CD Player icons).
import sys
from PIL import Image, ImageDraw
def icon(size):
    S = 512; im = Image.new('RGBA', (S, S), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    d.rounded_rectangle((16, 16, S - 16, S - 16), 96, fill=(10, 10, 10, 255), outline=(0xD2, 0x9C, 0x52, 255), width=14)
    # connector body (trapezoid) in gold gradient
    top, bot = 150, 360
    body = Image.new('RGBA', (S, S), (0, 0, 0, 0)); bd = ImageDraw.Draw(body)
    bd.polygon([(96, top), (416, top), (380, bot), (132, bot)], fill=(255, 255, 255, 255))
    grad = Image.new('RGBA', (S, S))
    for y in range(S):
        t = min(1, max(0, (y - top) / (bot - top)))
        c = (int(0xFF + (0xF4 - 0xFF) * t), int(0xD6 + (0x9A - 0xD6) * t), int(0x82 + (0x22 - 0x82) * t), 255)
        ImageDraw.Draw(grad).line((0, y, S, y), fill=c)
    im.paste(grad, (0, 0), body)
    # 16 pins in two rows
    for row, y in enumerate((205, 285)):
        for i in range(8):
            x = 152 + i * 30 + (row * 6)
            d.rounded_rectangle((x - 9, y - 22, x + 9, y + 22), 6, fill=(0x2A, 0x1A, 0x0C, 255))
    return im.resize((size, size), Image.LANCZOS)
for size, path in zip((48, 72, 96), sys.argv[1:]):
    icon(size).save(path, optimize=True)
icon(512).save(sys.argv[-1].replace('.png', '') + '_512_preview.png') if False else None
