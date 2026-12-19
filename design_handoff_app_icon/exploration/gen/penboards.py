import sys; sys.path.insert(0, sys.argv[1])
from pen import *
from ft import icon, TODAY, mono
exec(open(sys.argv[1] + "/paperboards.py").read().split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
out = sys.argv[2]
INK="#26221F"; MUTED="#6E665F"; SEC="#4F4842"
B = dict(angle=15, width=2.6, gap=.03, pool=True)          # the base this board builds on
def v(**k): d = dict(B); d.update(k); return d
def cell(sp, name, note, base=False):
    tag = f'<span style="font-size: 10.5px; font-weight: 900; letter-spacing: .08em; color: #FFFFFF; background: #B54A24; border-radius: 6px; padding: 2px 7px">BASE</span>' if base else ''
    return f'''<div style="width: 150px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 8px">{pen(104, **sp)}{pen(32, **sp)}</div>
<div><div style="display: flex; align-items: center; gap: 8px"><span style="font-size: 14.5px; font-weight: 800; color: {INK}">{name}</span>{tag}</div><div style="font-size: 12.5px; line-height: 1.4; color: {MUTED}; margin-top: 3px">{note}</div></div></div>'''
def row(num, title, note, cells):
    return f'''<section style="display: flex; gap: 30px; padding: 24px 0; border-top: 1px solid #D8CCBF">
<div style="width: 240px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #B54A24; letter-spacing: .1em">{num}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: {INK}">{title}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: {SEC}">{note}</p></div>
<div style="display: flex; gap: 22px">{"".join(cells)}</div></section>'''
rows = [
 row("01","The nib","Pen angle and width. A flatter angle gives more contrast: uprights swell, the horizontal lines go fine.", [
   cell(dict(angle=30, width=2.2), "30°, narrow", "Round four’s Pen. Barely varies."),
   cell(v(width=2.2), "15°, narrow", "Contrast starts to show."),
   cell(B, "15°, broad", "Clear thick and thin, still one line.", True),
   cell(v(angle=0, width=2.8), "Flat nib", "Most contrast. Top and bottom almost hairlines."),
   cell(v(angle=45, width=2.6), "45°", "The corners swell instead of the sides.")]),
 row("02","Pen lift","Where the nib lands and lifts. A tiny gap shows it was drawn in one stroke, and a dot of ink pools where it landed.", [
   cell(v(gap=0, pool=False), "Closed", "No start or end."),
   cell(B, "Top-left", "Starts and ends at the first corner.", True),
   cell(v(gap_at=.115), "Top gate", "The gap sits at the gate, like the way in."),
   cell(v(gap_at=.5), "Bottom-right", "Starts low, ends low."),
   cell(v(gap=.06), "Wider lift", "More visible; closer to an ensō.")]),
 row("03","Ink","How the ink behaves along the stroke. Fading runs from where the pen lands to where it lifts.", [
   cell(B, "Even", "Same ink all the way round.", True),
   cell(v(fade=.35, fstr=.3), "Light fade", "The last third pales a little."),
   cell(v(fade=.5), "Running dry", "The second half fades, as a dipped pen does."),
   cell(v(fade=.7, fstr=.55), "Strong fade", "Ends nearly dry. Most handmade, softest at small sizes."),
   cell(v(ink="#2B1D16"), "Darker ink", "Black-brown instead of umber.")]),
 row("04","Bindu","How the centre is made. The shape stays a 3.6 circle; only its edge and halo change.", [
   cell(B, "Round, halo", "As in round four.", True),
   cell(v(halo=0), "Round, bare", "Just the dot."),
   cell(v(bstyle="drop", halo=0), "Ink drop", "A faintly uneven edge, as if placed with the pen."),
   cell(v(bstyle="drop", halo=0, bleed=True), "Drop, bleeding", "The ink spreads a little into the paper around it."),
   cell(v(bstyle="drop", halo=.14), "Drop, halo", "The uneven dot inside the app’s halo.")]),
 row("05","Paper","The ground under the ink.", [
   cell(B, "Warm white", "#F8F2E8.", True),
   cell(v(ground="#FBF8F2"), "Ivory", "Brighter, more neutral."),
   cell(v(ground="#F3E7D5"), "Aged", "Warmer, like an old notebook."),
   cell(v(ground="#ECDDC4"), "Kraft", "Deepest tone. Least like a screen."),
   cell(v(ground="#F1EEE7"), "Rice paper", "Slightly cool and pale.")]),
]
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #E9E0D5; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON · PEN</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Pen, further</h1>
<p style="margin: 12px 0 28px; max-width: 820px; font-size: 18px; line-height: 1.5; color: {SEC}">Round four’s Pen only hinted at a pen. Here the same path is drawn as a real nib would draw it: thick and thin, a start and an end, ink that runs dry, a dot that was placed by hand. Each row changes one thing from the base.</p>
{"".join(rows)}
</div>'''
open(f"{out}/Pen.dc.html","w").write(doc("Pen, further", main, 1400, 1500))

# ---------------- finals ----------------


src = open(sys.argv[1] + "/paperboards.py").read()
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
FINALS = [
 ("fountain", "Fountain", "Base nib with a light fade and a hand-placed dot. The quietest of the three; closest to the current icon.",
   dict(angle=15, width=2.6, gap=.03, pool=True, fade=.35, fstr=.3, bstyle="drop", halo=.14)),
 ("brush", "Calligraphy", "Flat nib, so the sides are bold and the top and bottom go thin. Ink runs dry towards the end, and the dot bleeds into the paper.",
   dict(angle=0, width=2.8, gap=.04, pool=True, fade=.5, fstr=.45, bstyle="drop", halo=0, bleed=True)),
 ("notebook", "Notebook", "Even black-brown ink on aged paper, round dot with halo. Most solid at small sizes and most like a page from a notebook.",
   dict(angle=15, width=2.6, gap=.03, pool=True, ink="#2B1D16", ground="#F3E7D5", edge="#DCCBB2")),
]
def lab(t): return f'<div style="font-size: 11px; font-weight: 900; letter-spacing: .1em; color: #8A7F75; text-transform: uppercase">{t}</div>'
def dark_of(sp):
    d = {k: v for k, v in sp.items() if k not in ("ink", "ground", "edge")}
    return d
def fcard(name, note, sp):
    dsp = dark_of(sp)
    acc = "".join(pen(46, **{**sp, "bindu": ACC_L[k]}) for k in ACC_L)
    accd = "".join(pen_dark(46, **{**dsp, "bindu": ACC_D[k]}) for k in ACC_D)
    masks = pen(64, rx="50%", **sp) + pen(64, rx="30%", **sp) + pen(64, rx="16%", **sp) + pen_dark(64, rx="50%", **dsp)
    sizes = "".join(pen(z, **sp) for z in (48, 36, 28, 20)) + "".join(pen_dark(z, **dsp) for z in (36, 20))
    return f'''<div style="width: 440px; display: flex; flex-direction: column; gap: 18px; background: #F4ECE2; border-radius: 28px; padding: 26px; box-sizing: border-box">
<div><div style="font-size: 26px; font-weight: 900; color: {INK}">{name}</div><div style="font-size: 14px; line-height: 1.45; color: {SEC}; margin-top: 4px; min-height: 60px">{note}</div></div>
<div style="display: flex; gap: 16px">{pen(186, **sp)}{pen_dark(186, **dsp)}</div>
{lab("Day · Night")}
<div style="display: flex; gap: 9px">{acc}</div><div style="display: flex; gap: 9px">{accd}</div>
{lab("Accents, day and night")}
<div style="display: flex; gap: 14px; align-items: center">{masks}</div>
{lab("Launcher masks: circle, squircle, square, night circle")}
<div style="display: flex; gap: 14px; align-items: flex-end">{sizes}</div>
{lab("48 · 36 · 28 · 20 dp")}
</div>'''
picks = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 56px; background: #E9E0D5; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON · PEN</div>
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Three pens to choose from</h1>
<p style="margin: 12px 0 30px; max-width: 900px; font-size: 17px; line-height: 1.5; color: {SEC}">Each one combines choices from the study, and each has a night twin: light ink on espresso. The mark is unchanged: same path, same 3.6 dot, same place. All of it can ship as a VectorDrawable: the nib is a few offset paths, the lift is a trim, the fade is coloured segments and the drop is a path. Only grain would need a bitmap, and none of these use it.</p>
<div style="display: flex; gap: 22px">{"".join(fcard(n, t, sp) for _, n, t, sp in FINALS)}</div>
</div>'''
open(f"{out}/PenPicks.dc.html","w").write(doc("Three pens to choose from", picks, 1500, 1120))

def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 76px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    f = (lambda sp: pen_dark(58, rx="30%", **dark_of(sp))) if dark else (lambda sp: pen(58, rx="30%", **sp))
    ours = [cellf(icon(58, rx="30%", **TODAY), "Today")] + [cellf(f(sp), n) for _, n, _, sp in FINALS]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:8] + ours + gen[8:12])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/PenHomeLight.dc.html","w").write(doc("Pens on a light home screen", home(False), 390, 844))
open(f"{out}/PenHomeDark.dc.html","w").write(doc("Night pens on a dark home screen", home(True), 390, 844))
