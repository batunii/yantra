import sys; sys.path.insert(0, sys.argv[1])
from strokey import *
from ft import ACC_L
src = open(sys.argv[1] + "/paperboards.py").read()
exec(src.split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
out = sys.argv[2]
C4 = ("tl", "tr", "br", "bl")
B = dict(breaks=C4)
def v(**k): d = dict(B); d.update(k); return d
def cell(sp, name, note, base=False):
    tag = '<span style="font-size: 10.5px; font-weight: 900; letter-spacing: .08em; color: #FFFFFF; background: #B54A24; border-radius: 6px; padding: 2px 7px">BASE</span>' if base else ''
    return f'''<div style="width: 156px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 8px">{strokey(108, **sp)}{strokey(36, **sp)}</div>
<div><div style="display: flex; align-items: center; gap: 8px"><span style="font-size: 14.5px; font-weight: 800; color: #F2EEE9">{name}</span>{tag}</div><div style="font-size: 12.5px; line-height: 1.4; color: #B3ACA5; margin-top: 3px">{note}</div></div></div>'''
def row(num, title, note, cells):
    return f'''<section style="display: flex; gap: 30px; padding: 24px 0; border-top: 1px solid #4A4642">
<div style="width: 230px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #F0A07E; letter-spacing: .1em">{num}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: #F7F3EE">{title}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: #C9C2BA">{note}</p></div>
<div style="display: flex; gap: 20px">{"".join(cells)}</div></section>'''
rows = [
 row("01","Where it breaks","The line is cut along its own path, so each piece is a stroke with two round ends.", [
   cell(dict(breaks=("top",)), "One stroke", "Open gate from the last round."),
   cell(dict(breaks=("top","bottom")), "Two strokes", "Top and bottom gates open."),
   cell(B, "Four strokes", "Cut at the corners. Every gate stays whole.", True),
   cell(dict(breaks=("top","right","bottom","left")), "Four corners", "Gates open. Reads like a camera focus mark."),
   cell(dict(breaks=("tl","br")), "Two, diagonal", "Cut at two corners. Two hooks.")]),
 row("02","Gap and weight","How far apart the strokes sit, and how heavy they are.", [
   cell(v(gap=1.0), "Tight gap", "Almost a closed line."), cell(B, "Medium gap", "Clear at 36dp.", True), cell(v(gap=2.8), "Wide gap", "Four separate pieces."),
   cell(v(sw=2.2), "Lighter, 2.2", "More air."), cell(v(sw=3.0), "Heavier, 3.0", "Chunkier, like Tweek.")]),
 row("03","A coral stroke","TickTick has a second colour for its check. Here one stroke takes the dot’s colour: coral means your effort.", [
   cell(B, "All ink", "One colour plus the dot.", True),
   cell(v(coral=0), "Coral gate", "The top stroke, the way in."),
   cell(v(coral=1), "Coral side", "The right-hand stroke."),
   cell(dict(breaks=("top",), coral=("tail", .3)), "Coral tail", "One stroke that turns coral near its end, like a progress ring."),
   cell(dict(breaks=("tr",), coral=("tail", .25)), "Tail at a corner", "Break at the top-right; the last stretch is coral.")]),
 row("04","The line itself","Single line or a split line, on the four strokes.", [
   cell(B, "Single", "One bold line.", True), cell(v(double=True, sw=3.2), "Split", "Each stroke split by a hairline."),
   cell(v(ink="#4A3226"), "Umber", "Warmer ink."), cell(v(ink="#26345E"), "Navy", "Cool ink, warm dot."),
   cell(v(ground="#FFFFFF"), "On white", "Brightest tile.")]),
]
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · FLAT</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">More strokes</h1>
<p style="margin: 12px 0 28px; max-width: 880px; font-size: 18px; line-height: 1.5; color: #D6CFC7">TickTick’s icon reads as strokes because you can see where each line starts and stops: round ends, gaps, a second colour. Here the bhupura is cut into strokes along its own path. Nothing moves; the dot is the same 3.6 circle.</p>
{"".join(rows)}
</div>'''
open(f"{out}/Strokey.dc.html","w").write(doc("More strokes", main, 1400, 1210))

PICKS = [("Four strokes", "Cut at the four corners, so each gate is one stroke. All ink.", dict(breaks=C4)),
         ("Coral gate", "The same four strokes, with the top one in the dot’s colour.", dict(breaks=C4, coral=0)),
         ("Coral tail", "One stroke from the open gate, turning coral near its end.", dict(breaks=("top",), coral=("tail", .3)))]
def searched(sp):
    return f'''<div style="width: 300px; height: 300px; border-radius: 40px; background: linear-gradient(160deg, #555451, #3E3D3A); padding: 32px 0 0 34px; box-sizing: border-box">
<div style="font-size: 26px; font-weight: 800; color: #FFFFFF">Searched apps</div>
<div style="display: flex; flex-direction: column; align-items: center; gap: 10px; width: 120px; margin-top: 28px">{strokey(118, **sp)}<span style="font-size: 22px; font-weight: 800; color: #93A9F0">Yantra</span></div></div>'''
def themed(sp, dark):
    g, c = ("#2E3133", "#C4DBF2") if dark else ("#DCE6F2", "#22384F")
    return strokey(56, **{**sp, "ink": c, "bindu": c, "ground": g})
def pick(name, note, sp):
    acc = "".join(strokey(44, **{**sp, "bindu": ACC_L[k]}) for k in ACC_L)
    sizes = "".join(strokey(z, **sp) for z in (64, 48, 36, 28, 20))
    lab = lambda t: f'<div style="font-size: 11px; font-weight: 900; letter-spacing: .1em; color: #9C958E; text-transform: uppercase">{t}</div>'
    return f'''<div style="width: 440px; display: flex; flex-direction: column; gap: 16px; background: #363432; border-radius: 28px; padding: 26px; box-sizing: border-box">
<div><div style="font-size: 26px; font-weight: 900; color: #F7F3EE">{name}</div><div style="font-size: 14px; line-height: 1.45; color: #D6CFC7; margin-top: 4px; min-height: 42px">{note}</div></div>
{searched(sp)}{lab("As in your launcher search")}
<div style="display: flex; gap: 9px">{acc}</div>{lab("With each accent")}
<div style="display: flex; gap: 12px; align-items: flex-end">{sizes}</div>{lab("64 · 48 · 36 · 28 · 20 dp")}
<div style="display: flex; gap: 12px">{themed(sp, False)}{themed(sp, True)}</div>{lab("Android themed icons, light and dark")}
</div>'''
picks = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 56px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · FLAT</div>
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">More strokes: three to choose from</h1>
<p style="margin: 12px 0 30px; max-width: 900px; font-size: 17px; line-height: 1.5; color: #D6CFC7">All are plain vectors: the same path drawn as a few trimmed strokes with round ends, plus one circle. With an accent chosen, the coral stroke takes the accent too.</p>
<div style="display: flex; gap: 22px">{"".join(pick(n, t, sp) for n, t, sp in PICKS)}</div>
</div>'''
open(f"{out}/StrokeyPicks.dc.html","w").write(doc("More strokes: three to choose from", picks, 1500, 1075))

def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 76px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(strokey(58, **sp), n) for n, _, sp in PICKS]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:8] + ours + gen[8:12])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/StrokeyHomeLight.dc.html","w").write(doc("More strokes on a light home screen", home(False), 390, 844))
open(f"{out}/StrokeyHomeDark.dc.html","w").write(doc("More strokes on a dark home screen", home(True), 390, 844))
