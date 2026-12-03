# Navigation-style options for the ANDROID AUTO button: blue, generic nav shapes (not the Android Auto logo).
import sys
src = open('art/icons3d.py').read(); exec(src[:src.index('def radio')])
BLUE = ((120, 200, 255), (20, 100, 200))
BLUE_D = ((40, 120, 220), (10, 60, 140))
WHITE = ((255, 255, 255), (205, 215, 230))
def blue(I, shape, bevel=True): m = I.fill(shape, BLUE[0], BLUE[1]); (I.shade(m) if bevel else None); return m
def white(I, shape, bevel=True): m = I.fill(shape, WHITE[0], WHITE[1]); (I.shade(m, 0.8, 0.8) if bevel else None); return m

def nav_a():   # A: blue rounded tile, white navigation arrow (pointing up-right)
    I = Icon(); blue(I, lambda d: d.rounded_rectangle([c(3), c(3), c(45), c(45)], radius=c(10), fill=255))
    white(I, lambda d: d.polygon([(c(35), c(12)), (c(23), c(37)), (c(21), c(26)), (c(11), c(23))], fill=255))
    return I
def nav_b():   # B: blue circle, white arrowhead (pointing up) with a notch - classic "you are here" arrow
    I = Icon(); blue(I, lambda d: d.ellipse([c(3), c(3), c(45), c(45)], fill=255))
    white(I, lambda d: d.polygon([(c(24), c(9)), (c(36), c(37)), (c(24), c(30)), (c(12), c(37))], fill=255))
    return I
def nav_c():   # C: blue map pin over a silver road with a white centre line
    I = Icon()
    metal(I, lambda d: d.polygon([(c(18), c(30)), (c(30), c(30)), (c(42), c(46)), (c(6), c(46))], fill=255))
    I.solid(lambda d: (d.rectangle([c(23), c(34), c(25), c(37)], fill=255), d.rectangle([c(22.5), c(40), c(25.5), c(44)], fill=255)), (60, 60, 66))
    blue(I, lambda d: (d.ellipse([c(12), c(2), c(36), c(26)], fill=255), d.polygon([(c(14), c(19)), (c(34), c(19)), (c(24), c(34))], fill=255)))
    white(I, lambda d: d.ellipse([c(19), c(8), c(29), c(18)], fill=255), bevel=False)
    return I
def nav_d():   # D: silver compass ring (matches the other plate icons) with a blue arrow needle
    I = Icon(); metal(I, lambda d: d.ellipse([c(3), c(3), c(45), c(45)], fill=255))
    I.fill(lambda d: d.ellipse([c(8), c(8), c(40), c(40)], fill=255), DARK[0], DARK[1])
    blue(I, lambda d: d.polygon([(c(33), c(13)), (c(26), c(33)), (c(24), c(25)), (c(15), c(22))], fill=255))
    return I
save('ic3_nav', nav_b())   # v5.8: option B chosen (A, C, D kept above for reference)
print('ok')
