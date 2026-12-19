import math, random
CORAL="#D85A30"; CORAL_D="#E8865F"; DEEP="#A8401E"; CREAM="#FBF3EA"; NIGHT="#1F1C19"; PAPER="#FFFFFF"; INKC="#26221F"

def _rot(x, y, k, c=50):
    for _ in range(k):
        x, y = c + (c - y) * -1 + 0, y  # placeholder (replaced below)
    return x, y
def rot(x, y, k, c=50):
    # rotate 90deg clockwise k times about (c,c)
    for _ in range(k):
        dx, dy = x - c, y - c
        x, y = c - dy, c + dx
    return x, y

def bh(half=30, r=12, gw=20, gd=7, gate="plain", c=50, tstep=(4, 30)):
    L, R, T = c - half, c + half, c - half
    g = gw / 2
    side = [("L", L + r, T)]
    if gate == "plain":
        side += [("L", c - g, T), ("L", c - g, T - gd), ("L", c + g, T - gd), ("L", c + g, T)]
    elif gate == "t":
        d1, w2 = tstep; g2 = w2 / 2
        side += [("L", c - g, T), ("L", c - g, T - d1), ("L", c - g2, T - d1), ("L", c - g2, T - gd), ("L", c + g2, T - gd), ("L", c + g2, T - d1), ("L", c + g, T - d1), ("L", c + g, T)]
    elif gate == "round":
        side += [("L", c - g, T), ("A", g, c + g, T)]
    elif gate == "none":
        pass
    side += [("L", R - r, T), ("Q", R, T, R, T + r)]
    d = []
    for k in range(4):
        for seg in side:
            if seg[0] == "L":
                x, y = rot(seg[1], seg[2], k, c); d.append(f"L{x:.2f} {y:.2f}")
            elif seg[0] == "Q":
                cx, cy = rot(seg[1], seg[2], k, c); x, y = rot(seg[3], seg[4], k, c); d.append(f"Q{cx:.2f} {cy:.2f} {x:.2f} {y:.2f}")
            elif seg[0] == "A":
                x, y = rot(seg[2], seg[3], k, c); d.append(f"A{seg[1]} {seg[1]} 0 0 1 {x:.2f} {y:.2f}")
    d[0] = "M" + d[0][1:]
    return " ".join(d) + "Z"

def brush(x0, x1, y, amp=2.2, wmax=3.4, seed=3, tilt=-3):
    rnd = random.Random(seed); n = 30; top = []; bot = []; ph = rnd.uniform(0, 6)
    for i in range(n + 1):
        t = i / n; x = x0 + (x1 - x0) * t
        yy = y + amp * math.sin(ph + t * 6.5) + tilt * t + rnd.uniform(-.25, .25)
        w = 0.5 + wmax * (math.sin(math.pi * min(1, t * 1.08)) ** 0.5) if t < .93 else 0.5 + wmax * .6 * (1 - (t - .93) / .07)
        top.append((x, yy - w)); bot.append((x, yy + w * .85))
    pts = top + bot[::-1]
    return "M" + " L".join(f"{a:.1f} {b:.1f}" for a, b in pts) + "Z"

def tile(inner, bg=CORAL, rx=23, size=120, label="Yantra app icon", extra_style=""):
    return (f'<svg width="{size}" height="{size}" viewBox="0 0 100 100" role="img" aria-label="{label}" style="display: block; flex: none; {extra_style}">'
            f'<rect width="100" height="100" rx="{rx}" fill="{bg}"' + (' stroke="#E2D6C8" stroke-width="1.5"' if bg in (CREAM, PAPER) else '') + f'/>{inner}</svg>')

def frame(d, col, sw, fill="none", fo=1):
    return f'<path d="{d}" fill="{fill}" fill-opacity="{fo}" stroke="{col}" stroke-width="{sw}" stroke-linejoin="round"/>'
def dot(r, col, cx=50, cy=50): return f'<circle cx="{cx}" cy="{cy}" r="{r}" fill="{col}"/>'

BASE = bh()
W = "#FFFFFF"
def tri(down=True, s=13, c=50, col=W, sw=4.5):
    h = s * math.sqrt(3) / 2
    pts = [(c - s, c - h * .62), (c + s, c - h * .62), (c, c + h * 1.15)] if down else [(c - s, c + h * .62), (c + s, c + h * .62), (c, c - h * 1.15)]
    return f'<path d="M{pts[0][0]:.1f} {pts[0][1]:.1f}L{pts[1][0]:.1f} {pts[1][1]:.1f}L{pts[2][0]:.1f} {pts[2][1]:.1f}Z" fill="none" stroke="{col}" stroke-width="{sw}" stroke-linejoin="round"/>'

C = {}
def cand(key, group, name, note):
    def deco(fn): C[key] = dict(group=group, name=name, note=note, fn=fn); return fn
    return deco

# 1 weight
for i, sw in enumerate([4, 7, 10, 13]):
    def mk(sw=sw):
        return lambda s=120, bg=CORAL: tile(frame(BASE, W, sw) + dot(6 + sw * .45, W), bg, size=s)
    C[f"w{i}"] = dict(group="weight", name=f"Stroke {sw}", note=["Today’s hairline, scaled up.", "Round two’s weight.", "Bold. Holds at 48px.", "Heavy. The gates start to close."][i], fn=mk())

# 2 gates
@cand("g_orig", "gates", "Square gates", "Your current proportions, gate 20, depth 7.")
def _(s=120, bg=CORAL): return tile(frame(bh(), W, 9) + dot(10, W), bg, size=s)
@cand("g_deep", "gates", "Deep gates", "Gates twice as deep, so they read as doors, not teeth.")
def _(s=120, bg=CORAL): return tile(frame(bh(half=27, gd=13, gw=18, r=11), W, 9) + dot(10, W), bg, size=s)
@cand("g_t", "gates", "T-gates", "The traditional stepped gate of a temple bhupura.")
def _(s=120, bg=CORAL): return tile(frame(bh(half=27, gd=13, gw=12, r=10, gate="t", tstep=(6, 28)), W, 7.5) + dot(9, W), bg, size=s)
@cand("g_round", "gates", "Round gates", "Each gate a half-circle. Friendlier, closer to a flower.")
def _(s=120, bg=CORAL): return tile(frame(bh(half=28, gw=22, r=12, gate="round"), W, 9) + dot(10, W), bg, size=s)
@cand("g_wide", "gates", "Wide, shallow", "Gates take half of each side, so the corners become the shape.")
def _(s=120, bg=CORAL): return tile(frame(bh(half=30, gw=32, gd=6, r=9), W, 9) + dot(10, W), bg, size=s)
@cand("g_none", "gates", "No gates", "The control: just a rounded square. Loses the yantra.")
def _(s=120, bg=CORAL): return tile(frame(bh(gate="none", r=14), W, 9) + dot(10, W), bg, size=s)

# 3 what it holds
DG = bh(half=28, gd=9, gw=18, r=11)
@cand("h_bindu", "holds", "Bindu", "The mark as it is: frame and centre.")
def _(s=120, bg=CORAL): return tile(frame(DG, W, 8.5) + dot(11, W), bg, size=s)
@cand("h_tri", "holds", "Trikona", "A downward triangle around the bindu, as the focus glyph opens each day.")
def _(s=120, bg=CORAL): return tile(frame(DG, W, 8) + tri(True, 14, sw=5) + dot(5.5, W, cy=50), bg, size=s)
@cand("h_star", "holds", "Shatkona", "Both triangles interlocked, the strata’s two days.")
def _(s=120, bg=CORAL): return tile(frame(DG, W, 7.5) + tri(True, 17, sw=4.2) + tri(False, 17, sw=4.2) + dot(4.5, W), bg, size=s)
@cand("h_nested", "holds", "Nested", "A second frame inside, rotated 45°, like the lotus ring.")
def _(s=120, bg=CORAL): return tile(frame(DG, W, 8) + f'<rect x="38" y="38" width="24" height="24" rx="6" transform="rotate(45 50 50)" fill="none" stroke="{W}" stroke-width="5.5"/>' + dot(5.5, W), bg, size=s)
@cand("h_prog", "holds", "In progress", "The task you are on: frame with a full disc.")
def _(s=120, bg=CORAL): return tile(frame(DG, W, 8.5) + dot(17, W), bg, size=s)
@cand("h_done", "holds", "Crossed", "The ink strike runs under the bindu, across the frame. Done, as a picture.")
def _(s=120, bg=CORAL): return tile(frame(DG, W, 8.5) + dot(9.5, W, 50, 47) + f'<path d="{brush(8, 92, 63, amp=2.4, wmax=8.2, seed=11, tilt=-6)}" fill="{CORAL}"/>' + f'<path d="{brush(12, 88, 63, amp=2.4, wmax=5.6, seed=11, tilt=-6)}" fill="{W}"/>', bg, size=s)

# 4 how it meets the tile
@cand("t_centre", "tile", "Centred", "Frame at 54% of the tile, plenty of air.")
def _(s=120, bg=CORAL): return tile(frame(DG, W, 8.5) + dot(11, W), bg, size=s)
@cand("t_big", "tile", "Filling", "Frame at 76%, gates nearly touching the edge. Loud in a dock.")
def _(s=120, bg=CORAL): return tile(frame(bh(half=34, gd=12, gw=20, r=13), W, 10) + dot(13, W), bg, size=s)
@cand("t_bleed", "tile", "Bleed", "The gates run off the tile, so the tile edge becomes part of the frame.")
def _(s=120, bg=CORAL): return tile(frame(bh(half=38, gd=16, gw=22, r=14), W, 11) + dot(14, W), bg, size=s)
@cand("t_crop", "tile", "Corner crop", "Zoomed into one corner and gate, with the bindu half in view.")
def _(s=120, bg=CORAL): return tile(f'<g transform="translate(-36 -36) scale(2.2)"><path d="{DG}" fill="none" stroke="{W}" stroke-width="5" stroke-linejoin="round"/><circle cx="50" cy="50" r="6" fill="{W}"/></g>', bg, size=s)
@cand("t_cut", "tile", "Cut-out", "White tile, coral wash inside the frame, frame as negative space.")
def _(s=120, bg=PAPER): return tile(frame(DG, CORAL, 8.5, CORAL, .14) + dot(11, CORAL), bg, size=s, extra_style="box-shadow: inset 0 0 0 1px #E6DFD7; border-radius: 27%")
@cand("t_lift", "tile", "Lifted", "A deeper coral frame casts a flat shadow, so the mark sits on the tile.")
def _(s=120, bg=CORAL): return tile(f'<g transform="translate(2.5 4)">{frame(DG, DEEP, 8.5)}{dot(11, DEEP)}</g>' + frame(DG, W, 8.5) + dot(11, W), bg, size=s)

# 5 colour
@cand("c_coral", "colour", "Coral", "White on Yantra coral.")
def _(s=120, bg=CORAL): return tile(frame(DG, W, 8.5) + dot(11, W), CORAL, size=s)
@cand("c_two", "colour", "Two-tone", "A lighter coral fills the enclosure, so the frame holds a space.")
def _(s=120, bg=CORAL): return tile(frame(DG, W, 8.5, "#F08A62", 1) + dot(11, W), CORAL, size=s)
@cand("c_paper", "colour", "Paper", "Coral on warm cream. The light theme’s ground.")
def _(s=120, bg=CORAL): return tile(frame(DG, CORAL, 8.5) + dot(11, CORAL), CREAM, size=s)
@cand("c_ink", "colour", "Ink and bindu", "A dark ink frame on cream with a coral bindu, like pen on paper.")
def _(s=120, bg=CORAL): return tile(frame(DG, INKC, 8.5) + dot(11, CORAL), CREAM, size=s)
@cand("c_night", "colour", "Night", "Cream frame and coral bindu on warm black. The OLED theme.")
def _(s=120, bg=CORAL): return tile(frame(DG, "#F2EDE6", 8.5) + dot(11, CORAL_D), NIGHT, size=s)
@cand("c_deep", "colour", "Terracotta", "A darker, earthier coral with a cream frame. Calmer on a busy screen.")
def _(s=120, bg=CORAL): return tile(frame(DG, "#FBE9DC", 8.5) + dot(11, "#FBE9DC"), "#B4472A", size=s)

def inked(d, col, sw):
    return (f'<path d="{d}" fill="none" stroke="{col}" stroke-width="{sw}" stroke-linejoin="round"/>'
            f'<path d="{d}" transform="translate(1.9 -1.4) rotate(-2 50 50)" fill="none" stroke="{col}" stroke-width="{sw*.7}" stroke-linejoin="round"/>'
            f'<path d="{d}" transform="translate(-1.2 1.6) rotate(1.4 50 50)" fill="none" stroke="{col}" stroke-width="{sw*.55}" stroke-linejoin="round" opacity=".9"/>')
@cand("c_inked", "colour", "Inked", "The frame drawn as if by pen: slightly uneven, like the ink strike.")
def _(s=120, bg=CORAL): return tile(inked(DG, W, 7) + dot(11, W), CORAL, size=s)

RG = bh(half=28, gw=22, r=12, gate="round")
TG = bh(half=27, gd=13, gw=12, r=10, gate="t", tstep=(6, 28))
@cand("x_round_two", "hybrid", "Petal, two-tone", "Round gates with a lighter coral inside. The warmest so far.")
def _(s=120, bg=CORAL): return tile(frame(RG, W, 9, "#F08A62", 1) + dot(11, W), CORAL, size=s)
@cand("x_round_lift", "hybrid", "Petal, lifted", "Round gates with the flat shadow. Reads as an object.")
def _(s=120, bg=CORAL): return tile(f'<g transform="translate(2.5 4)">{frame(RG, DEEP, 9)}{dot(11, DEEP)}</g>' + frame(RG, W, 9) + dot(11, W), CORAL, size=s)
@cand("x_round_night", "hybrid", "Petal, night", "Round gates in cream on warm black, coral bindu.")
def _(s=120, bg=CORAL): return tile(frame(RG, "#F2EDE6", 9) + dot(11, CORAL_D), NIGHT, size=s)
@cand("x_t_paper", "hybrid", "Temple, paper", "T-gates in coral on cream. The most traditional.")
def _(s=120, bg=CORAL): return tile(frame(TG, CORAL, 7.5) + dot(9.5, CORAL), CREAM, size=s)
@cand("x_t_tri", "hybrid", "Temple, trikona", "T-gates holding a trikona and bindu. A whole yantra.")
def _(s=120, bg=CORAL): return tile(frame(TG, W, 7) + tri(True, 12.5, sw=4.6) + dot(4.8, W), CORAL, size=s)
@cand("x_t_bleed", "hybrid", "Temple, bleed", "T-gates so large they run off the tile.")
def _(s=120, bg=CORAL): return tile(frame(bh(half=34, gd=17, gw=14, r=12, gate="t", tstep=(7, 34)), W, 9) + dot(12, W), CORAL, size=s)

def cal(p0, p1, p2, p3, wmax=6, w0=1.2, w1=0.6, n=48):
    """Smooth calligraphic stroke along a cubic: thin entry, full belly, quick flick out."""
    def B(t):
        a=(1-t)**3; b=3*(1-t)**2*t; c=3*(1-t)*t*t; d=t**3
        return (a*p0[0]+b*p1[0]+c*p2[0]+d*p3[0], a*p0[1]+b*p1[1]+c*p2[1]+d*p3[1])
    top=[]; bot=[]
    for i in range(n+1):
        t=i/n; x,y=B(t); x2,y2=B(min(1,t+1e-3)); x1,y1=B(max(0,t-1e-3))
        dx,dy=x2-x1,y2-y1; L=math.hypot(dx,dy) or 1; nx,ny=-dy/L,dx/L
        prof = math.sin(math.pi*min(1,(t/0.35)))**0.6 if t<0.35 else (1 - ((t-0.35)/0.65)**2.2)
        w = (w0 if t<0.35 else w1) + (wmax-(w0 if t<0.35 else w1))*max(0,prof)
        top.append((x+nx*w/2,y+ny*w/2)); bot.append((x-nx*w/2,y-ny*w/2))
    pts=top+bot[::-1]
    return "M"+" L".join(f"{a:.2f} {b:.2f}" for a,b in pts)+"Z"
STRIKE = cal((10,64),(34,56),(62,66),(91,52), wmax=7.5)
STRIKE_GAP = cal((8,64.5),(34,56.5),(62,66.5),(93,51.5), wmax=14, w0=5, w1=4)
def _crossed(s=120, bg=CORAL):
    return tile(frame(DG, W, 8.5) + dot(10, W, 50, 44) + f'<path d="{STRIKE_GAP}" fill="{bg}"/>' + f'<path d="{STRIKE}" fill="{W}"/>', bg, size=s)
C["h_done"]["fn"] = _crossed
C["h_done"]["note"] = "A calligraphic ink strike crosses the frame under the bindu. Done, as a picture."
