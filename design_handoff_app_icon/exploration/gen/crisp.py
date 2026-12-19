import math
from ft import ACC_L, ACC_D
from rebuild import tile, mix, uid, CORAL, INK, WARM, CREAM, mandala
from push import rpoly, bhu_path, grad, icon2, icon3
def frame(col, h=17, gw=11, gd=4.5, sw=5, CR=6, ro=1.1, ri=.5):
    o = bhu_path(h=h + sw/2, gw=gw + sw, gd=gd, R=CR + sw/2, rj=ro)
    i = bhu_path(h=h - sw/2, gw=gw - sw, gd=gd, R=max(CR - sw/2, .8), rj=ri)
    return f'<path d="{o} {i}" fill="{col}" fill-rule="evenodd"/>'
def tint(c, t=.74): return mix(c, "#FFFFFF", t)
def crisp(size, ground=WARM, line=INK, acc=CORAL, centre="glow", dot=None, halo=None, R=None, r=None, zoom=1.1, seal=None, sealR=28,
          gradient=False, sw=5, h=17, gw=11, gd=4.5, CR=6, ro=1.1, **tk):
    """centre: 'glow' = accent dot in a soft halo (the in-app bindu, made bold); 'solid' = accent disc with a light bindu."""
    defs = ""
    b = frame(line, h, gw, gd, sw, CR, ro)
    if centre == "glow":
        R = R or 12; r = r or 6.4
        b += f'<circle cx="36" cy="36" r="{R}" fill="{halo or tint(acc)}"/><circle cx="36" cy="36" r="{r}" fill="{dot or acc}"/>'
    else:
        R = R or 10.8; r = r or 3.7; f = acc
        if gradient: gi, g_ = grad(mix(acc, "#FFC46B", .42), acc); defs += g_; f = f"url(#{gi})"
        b += f'<circle cx="36" cy="36" r="{R}" fill="{f}"/><circle cx="36" cy="36" r="{r}" fill="{dot or ground}"/>'
    if zoom != 1: b = f'<g transform="translate(36 36) scale({zoom}) translate(-36 -36)">{b}</g>'
    if seal: b = f'<circle cx="36" cy="36" r="{sealR}" fill="{seal}"/>' + b
    return tile(size, ground, b, defs, **tk)
# the three finals, as functions of accent
def f_glow(size, a=CORAL, **k): return crisp(size, acc=a, **k)
def f_mandala(size, a=CORAL, **k): return crisp(size, acc=a, centre="solid", dot=CREAM, **k)
def f_tile(size, a=CORAL, **k): return crisp(size, ground=a, line=CREAM, acc=CREAM, centre="solid", dot=a, **k)
