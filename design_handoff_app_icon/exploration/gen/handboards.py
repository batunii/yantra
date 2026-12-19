import sys; sys.path.insert(0, sys.argv[1])
from hand import *
from ft import ACC_L
src = open(sys.argv[1] + "/paperboards.py").read()
exec(src.split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
out = sys.argv[2]
B = dict()
def v(**k): d = dict(B); d.update(k); return d
def cell(sp, name, note, base=False):
    tag = '<span style="font-size: 10.5px; font-weight: 900; letter-spacing: .08em; color: #FFFFFF; background: #B54A24; border-radius: 6px; padding: 2px 7px">BASE</span>' if base else ''
    return f'''<div style="width: 156px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 8px">{hand(108, **sp)}{hand(36, **sp)}</div>
<div><div style="display: flex; align-items: center; gap: 8px"><span style="font-size: 14.5px; font-weight: 800; color: #F2EEE9">{name}</span>{tag}</div><div style="font-size: 12.5px; line-height: 1.4; color: #B3ACA5; margin-top: 3px">{note}</div></div></div>'''
def row(num, title, note, cells):
    return f'''<section style="display: flex; gap: 30px; padding: 24px 0; border-top: 1px solid #4A4642">
<div style="width: 230px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #F0A07E; letter-spacing: .1em">{num}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: #F7F3EE">{title}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: #C9C2BA">{note}</p></div>
<div style="display: flex; gap: 20px">{"".join(cells)}</div></section>'''
rows = [
 row("01","How steady the hand","The line wanders a little off the path and comes back, as a marker would.", [
   cell(dict(wob=0, press=0, over=0, drift=0, dot="round"), "Ruled", "No hand at all. Last round’s Bold."),
   cell(v(wob=.15, press=.07), "Steady", "Just enough to feel drawn."),
   cell(B, "Relaxed", "Clearly by hand; still the same shape.", True),
   cell(v(wob=.45, press=.22, drift=.6), "Loose", "Quick and friendly, like a doodle."),
   cell(v(seed=4), "Another hand", "Same settings, drawn again.")]),
 row("02","Pressure","How much the line swells and thins as the hand presses. A marker varies a little; a nib would vary a lot.", [
   cell(v(press=0), "Even", "Same weight throughout."), cell(v(press=.08), "Light", "Barely changes."), cell(B, "Medium", "Swells along the sides.", True),
   cell(v(press=.28), "Strong", "Noticeably thicker in places."), cell(v(sw=2.2), "Lighter line", "2.2 instead of 2.6.")]),
 row("03","Closing the loop","Where the hand starts, and how it meets its own start again. No gaps: the end runs over the beginning.", [
   cell(v(over=0, drift=0), "Seamless", "Ends exactly where it began."), cell(v(over=.05, drift=.3), "Light overlap", "A small bump at the join."),
   cell(B, "Overlap", "The end lands just off the start.", True), cell(v(over=.12, drift=.8), "Runs past", "The end overshoots and sits beside the start."),
   cell(v(start_at=.5, over=.12, drift=.8), "Joined below", "Same, with the join at the bottom right.")]),
 row("04","Dot and ink","The dot can be placed by hand too; the line can be heavier or warmer.", [
   cell(v(dot="round"), "Round dot", "A perfect circle in a drawn frame."), cell(B, "Hand dot", "Faintly uneven, like the line.", True),
   cell(v(sw=3.0), "Heavier, 3.0", "Chunkier, closer to Tweek."),
   cell(v(ink="#4A3226"), "Umber", "Warmer ink."), cell(v(ink="#26345E"), "Navy", "Cool ink, warm dot.")]),
]
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · FLAT</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">Drawn by hand</h1>
<p style="margin: 12px 0 28px; max-width: 880px; font-size: 18px; line-height: 1.5; color: #D6CFC7">Bold and flat like TickTick, but drawn with a felt-tip marker: one continuous line that wanders slightly, swells a little with pressure and closes by running over its own start. No breaks, and no nib. The shape and the dot’s place stay as they are.</p>
{"".join(rows)}
</div>'''
open(f"{out}/Hand.dc.html","w").write(doc("Drawn by hand", main, 1400, 1210))

PICKS = [("Steady", "Barely by hand: you feel it more than see it. The closest to the current icon.", dict(wob=.15, press=.07, over=.05, drift=.3)),
         ("Relaxed", "Clearly drawn, still calm. The line wanders and closes over its own start.", dict()),
         ("Loose", "Quickest and friendliest, closest to Tweek’s character.", dict(wob=.45, press=.22, drift=.6))]
def searched(sp):
    return f'''<div style="width: 300px; height: 300px; border-radius: 40px; background: linear-gradient(160deg, #555451, #3E3D3A); padding: 32px 0 0 34px; box-sizing: border-box">
<div style="font-size: 26px; font-weight: 800; color: #FFFFFF">Searched apps</div>
<div style="display: flex; flex-direction: column; align-items: center; gap: 10px; width: 120px; margin-top: 28px">{hand(118, **sp)}<span style="font-size: 22px; font-weight: 800; color: #93A9F0">Yantra</span></div></div>'''
def themed(sp, dark):
    g, c = ("#2E3133", "#C4DBF2") if dark else ("#DCE6F2", "#22384F")
    return hand(56, **{**sp, "ink": c, "bindu": c, "ground": g})
def pick(name, note, sp):
    acc = "".join(hand(44, **{**sp, "bindu": ACC_L[k]}) for k in ACC_L)
    sizes = "".join(hand(z, **sp) for z in (64, 48, 36, 28, 20))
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
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">Drawn by hand: three to choose from</h1>
<p style="margin: 12px 0 30px; max-width: 900px; font-size: 17px; line-height: 1.5; color: #D6CFC7">Each is one filled shape for the line and one for the dot, so it ships as a plain vector. The wobble is drawn in, not generated on the phone, so every device shows the same hand.</p>
<div style="display: flex; gap: 22px">{"".join(pick(n, t, sp) for n, t, sp in PICKS)}</div>
</div>'''
open(f"{out}/HandPicks.dc.html","w").write(doc("Drawn by hand: three to choose from", picks, 1500, 1075))

def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 76px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(hand(58, **sp), n) for n, _, sp in PICKS]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:8] + ours + gen[8:12])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/HandHomeLight.dc.html","w").write(doc("Drawn by hand on a light home screen", home(False), 390, 844))
open(f"{out}/HandHomeDark.dc.html","w").write(doc("Drawn by hand on a dark home screen", home(True), 390, 844))
