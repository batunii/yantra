import math
from ft import ACC_L, ACC_D
from rebuild import tile, mix, uid, CORAL, INK, WARM, CREAM, BH28, seal, mandala
from push import bhu_path, grad
def tint(c, t=.6): return mix(c, "#FFFFFF", t)
def gate(col, scale=1.2, sw=3.6, soft=0, fill="none", cx=36, cy=36):
    """soft=0: last round's bhupura line (round joins). soft>0: the same gate redrawn with rounder corners and softer gates."""
    if not soft:
        return f'<path d="{BH28}" fill="{fill}" stroke="{col}" stroke-width="{sw/scale:.3f}" stroke-linejoin="round" transform="translate({cx-14*scale:.2f} {cy-14*scale:.2f}) scale({scale})"/>'
    h = 10 * scale; d = bhu_path(cx, cy, h=h, gw=(6 + soft * 1.2) * scale, gd=(2 - soft * .25) * scale, R=(4 + soft * 2.2) * scale, rj=soft * .9 * scale)
    return f'<path d="{d}" fill="{fill}" stroke="{col}" stroke-width="{sw}" stroke-linejoin="round"/>'
def soft(size, ground=WARM, disc=CORAL, R=26, line=CREAM, dot=CREAM, scale=1.2, sw=3.6, r=4.2, softness=0, fill="none", gradient=False,
         order="disc-gate", glow=None, glowR=None, **tk):
    defs = ""; df = disc
    if gradient and disc:
        gi, g_ = grad(mix(disc, "#FFC46B", .45), disc); defs += g_; df = f"url(#{gi})"
    d = f'<circle cx="36" cy="36" r="{R}" fill="{df}"/>' if disc else ""
    g = gate(line, scale, sw, softness, fill)
    b = (d + g) if order == "disc-gate" else (g + d)
    if glow: b += f'<circle cx="36" cy="36" r="{glowR or r*1.9}" fill="{glow}"/>'
    b += f'<circle cx="36" cy="36" r="{r}" fill="{dot}"/>'
    return tile(size, ground, b, defs, **tk)
