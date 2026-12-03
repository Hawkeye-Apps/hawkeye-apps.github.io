# SCREENSAVER plate icon in the silver-and-amber scheme: a silver picture frame, dark screen, silver hills, amber sun.
src = open('art/icons3d.py').read(); exec(src[:src.index('def radio')])
def saver():
    I = Icon()
    metal(I, lambda d: d.rounded_rectangle([c(2), c(7), c(46), c(41)], radius=c(3), fill=255))
    I.fill(lambda d: d.rectangle([c(6), c(11), c(42), c(37)], fill=255), DARK[0], DARK[1])
    amber(I, lambda d: d.ellipse([c(29), c(14), c(37), c(22)], fill=255))
    metal(I, lambda d: d.polygon([(c(6), c(37)), (c(6), c(30)), (c(16), c(21)), (c(25), c(29)), (c(31), c(25)), (c(42), c(33)), (c(42), c(37))], fill=255), bevel=False)
    amber(I, lambda d: d.polygon([(c(13), c(15)), (c(13), c(25)), (c(21), c(20))], fill=255), bevel=False)   # play mark
    return I
save('ic3_saver', saver())
print('ok')
