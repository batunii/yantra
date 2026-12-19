import math
from ft import BH, ACC_L
PAPER="#F7F1E8"
INKS = [("Graphite","#2E2925"),("Sepia","#3D2C22"),("Umber","#4E3426"),("Iron-gall","#3A2A30")]

def ink_layers(tr, ink, ground, sw=1.8, seed=3):
    """Returns (defs, layers) drawing the bhupura in a given stroke treatment, all on the same path."""
    p = lambda w, col=ink, extra="": f'<path d="{BH}" fill="none" stroke="{col}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round" {extra}/>'
    if tr == "solid":
        return "", p(sw)
    if tr == "double":   # two parallel lines, exactly offset (stroke-over-stroke)
        return "", p(3.3) + p(1.5, ground)
    if tr == "triple":   # the traditional three-line bhupura
        return "", p(4.4) + p(3.2, ground) + p(1.8) + p(0.75, ground)
    if tr == "inline":   # bold line with a fine inner companion
        return "", p(4.0) + p(2.6, ground) + p(1.3)
    if tr == "nib":      # broad nib at 30°: verticals swell, horizontals thin
        out = ""
        for i in range(9):
            t = (i / 8 - .5) * 1.25
            out += f'<g transform="translate({t*math.cos(math.radians(30)):.3f} {-t*math.sin(math.radians(30)):.3f})">{p(.85)}</g>'
        return "", out
    if tr == "hand":     # pen on paper: a slight tremor and uneven ink
        fid = f"hd{seed}"
        defs = (f'<filter id="{fid}" x="-10%" y="-10%" width="120%" height="120%">'
                f'<feTurbulence type="fractalNoise" baseFrequency="0.32" numOctaves="2" seed="{seed}" result="n"/>'
                f'<feDisplacementMap in="SourceGraphic" in2="n" scale="0.38" xChannelSelector="R" yChannelSelector="G"/></filter>')
        return defs, f'<g filter="url(#{fid})">{p(sw)}<g opacity=".55" transform="translate(.18 -.12)">{p(sw*.75)}</g></g>'
    if tr == "sketch":   # two misregistered passes, like a quick drawn mark
        return "", (f'<g opacity=".9">{p(1.3)}</g>'
                    f'<g opacity=".7" transform="translate(.35 .25) rotate(-.9 14 14)">{p(1.0)}</g>')
    raise ValueError(tr)

def grain_defs(fid, ink, rgb=(0.42, 0.30, 0.18), a=0.42):
    return (f'<filter id="{fid}" x="0" y="0" width="100%" height="100%">'
            f'<feTurbulence type="fractalNoise" baseFrequency="1.6" numOctaves="3" seed="7" result="n"/>'
            f'<feColorMatrix in="n" type="matrix" values="0 0 0 0 {rgb[0]}  0 0 0 0 {rgb[1]}  0 0 0 0 {rgb[2]}  0 0 0 -0.9 {a}" result="g"/>'
            f'<feComposite in="g" in2="SourceGraphic" operator="in"/></filter>')

def picon(size=120, tr="solid", ink="#2E2925", ground=PAPER, bindu=ACC_L["coral"], halo=.16, grain=False, lift=True,
          s=2.2, rx="23%", label="Yantra app icon", seed=3, sw=1.8, edge="#E6DACB", lift_col="#8A6A50", lift_op=.4, grain_rgb=(0.42, 0.30, 0.18), grain_a=0.42):
    t = 54 - 14 * s
    d, layers = ink_layers(tr, ink, ground, sw, seed)
    gid = f"gr{abs(hash((ink, ground, grain_rgb))) % 9999}"
    lid = f"lf{abs(hash((ink, lift_col))) % 9999}"
    defs = d + (grain_defs(gid, ink, grain_rgb, grain_a) if grain else "") + (f'<filter id="{lid}" x="-30%" y="-30%" width="160%" height="160%"><feDropShadow dx="0" dy=".6" stdDeviation=".55" flood-color="{lift_col}" flood-opacity="{lift_op}"/></filter>' if lift else "")
    gr = f'<rect width="108" height="108" fill="{ground}" filter="url(#{gid})"/>' if grain else ""
    lf = f'filter="url(#{lid})"' if lift else ""
    return (f'<div style="width: {size}px; height: {size}px; border-radius: {rx}; overflow: hidden; flex: none; box-shadow: inset 0 0 0 1px {edge}">'
            f'<svg width="{size}" height="{size}" viewBox="18 18 72 72" role="img" aria-label="{label}" style="display: block"><defs>{defs}</defs>'
            f'<rect width="108" height="108" fill="{ground}"/>{gr}'
            f'<g transform="translate({t:.3f} {t:.3f}) scale({s})"><g {lf}>{layers}'
            f'<circle cx="14" cy="14" r="7.2" fill="{bindu}" fill-opacity="{halo}"/><circle cx="14" cy="14" r="3.6" fill="{bindu}"/></g></g></svg></div>')
