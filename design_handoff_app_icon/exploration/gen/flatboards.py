import sys; sys.path.insert(0, sys.argv[1])
from flat import *
src = open(sys.argv[1] + "/paperboards.py").read()
exec(src.split("INK=\"#26221F\"")[0].split("out = sys.argv[2]")[1])
exec("\n".join(l for l in src.split("\n") if l.startswith(("GEN =","GL ="))))
exec("def gen_icon" + src.split("def gen_icon")[1].split("def home")[0])
out = sys.argv[2]
INK="#26221F"; MUTED="#6E665F"; SEC="#4F4842"
B = dict(sw=2.6)
def v(**k): d = dict(B); d.update(k); return d
def cell(sp, name, note, base=False):
    tag = '<span style="font-size: 10.5px; font-weight: 900; letter-spacing: .08em; color: #FFFFFF; background: #B54A24; border-radius: 6px; padding: 2px 7px">BASE</span>' if base else ''
    return f'''<div style="width: 156px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 8px">{flat(108, **sp)}{flat(36, **sp)}</div>
<div><div style="display: flex; align-items: center; gap: 8px"><span style="font-size: 14.5px; font-weight: 800; color: #F2EEE9">{name}</span>{tag}</div><div style="font-size: 12.5px; line-height: 1.4; color: #B3ACA5; margin-top: 3px">{note}</div></div></div>'''
def row(num, title, note, cells):
    return f'''<section style="display: flex; gap: 30px; padding: 24px 0; border-top: 1px solid #4A4642">
<div style="width: 230px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #F0A07E; letter-spacing: .1em">{num}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: #F7F3EE">{title}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: #C9C2BA">{note}</p></div>
<div style="display: flex; gap: 20px">{"".join(cells)}</div></section>'''
rows = [
 row("01","Weight","Same path, drawn heavier. TickTick’s ring is about this heavy. Past 3.0 the gates fill in and turn into bumps.", [
   cell(v(sw=1.5), "1.5", "Today’s line."), cell(v(sw=2.2), "2.2", "Bolder, still fine."), cell(B, "2.6", "Gates still read.", True),
   cell(v(sw=3.0), "3.0", "Chunky, like Tweek."), cell(v(sw=3.4), "3.4", "Gates become bumps.")]),
 row("02","Frame colour","The dot stays coral (or your accent). The frame is the second colour.", [
   cell(B, "Ink", "Warm near-black.", True), cell(v(ink="#3B3631"), "Graphite", "Softer."), cell(v(ink="#4A3226"), "Umber", "Warmest; ties to Paper."),
   cell(v(ink="#26345E"), "Navy", "Cool against the coral."), cell(v(ink="#D85A30", bindu="#1E1A17"), "Inverted", "Coral frame, ink dot. Breaks the colour law.")]),
 row("03","Tile","The ground. TickTick and Tweek both sit on a plain light tile.", [
   cell(v(ground="#FFFFFF"), "White", "Brightest."), cell(v(ground="#ECECEC"), "Light grey", "As in your screenshots."), cell(B, "Warm white", "#F3F1EE.", True),
   cell(v(ground="#F6EEE2"), "Cream", "Ties to Paper."), cell(v(ground="#D85A30", ink="#FFF8F2", bindu="#FFF8F2"), "Coral tile", "All white on coral. Loudest on a home screen.")]),
 row("04","One gesture","TickTick’s check breaks out of its ring. This is the bhupura’s equivalent, using its own pieces.", [
   cell(B, "Closed", "Exactly today’s mark.", True), cell(v(gesture="gate"), "Open gate", "The top gate is left open: the way in."),
   cell(v(gesture="cross"), "Crossed", "Strike through the side gates. Reads as a minus sign."),
   cell(v(gesture="leave"), "Leaving", "Strike from the dot out of the right gate. Reads like a key."),
   cell(v(gesture="gate", sw=3.0), "Open gate, 3.0", "Heavier, so the opening shows at small sizes.")]),
]
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · FLAT</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">Bold and flat, like TickTick</h1>
<p style="margin: 12px 0 28px; max-width: 880px; font-size: 18px; line-height: 1.5; color: #D6CFC7">What the two references share: a plain light tile, one glyph about two-thirds of the tile, a thick even stroke with round ends, two flat colours and one small gesture. Here the bhupura gets the same treatment. Same path, same 3.6 dot, shown on a dark launcher the way your screenshots are.</p>
{"".join(rows)}
</div>'''
open(f"{out}/Flat.dc.html","w").write(doc("Bold and flat, like TickTick", main, 1400, 1210))

PICKS = [("Bold", "Exactly today’s mark at 2.6, ink on warm white. The safest step.", dict(sw=2.6)),
         ("Open gate", "The same, with the top gate left open, like TickTick’s gap. The one small change.", dict(sw=2.6, gesture="gate")),
         ("Chunky", "Heavier at 3.0 in umber. Closest to Tweek’s weight; the gates turn into soft bumps.", dict(sw=3.0, ink="#4A3226"))]
GEN_FOR = ["circle", "wave", "sun", "square"]
def searched(sp, name):
    return f'''<div style="width: 300px; height: 300px; border-radius: 40px; background: linear-gradient(160deg, #555451, #3E3D3A); padding: 32px 0 0 34px; box-sizing: border-box; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 26px; font-weight: 800; color: #FFFFFF">Searched apps</div>
<div style="display: flex; flex-direction: column; align-items: center; gap: 10px; width: 120px; margin-top: 28px">{flat(118, **sp)}<span style="font-size: 22px; font-weight: 800; color: #93A9F0">Yantra</span></div></div>'''
def themed(sp, dark):
    g, c = ("#2E3133", "#C4DBF2") if dark else ("#DCE6F2", "#22384F")
    return flat(56, **{**sp, "ink": c, "bindu": c, "ground": g})
def pick(name, note, sp):
    acc = "".join(flat(44, **{**sp, "bindu": ACC_L[k]}) for k in ACC_L)
    sizes = "".join(flat(z, **sp) for z in (64, 48, 36, 28, 20))
    th = themed(sp, False) + themed(sp, True)
    lab = lambda t: f'<div style="font-size: 11px; font-weight: 900; letter-spacing: .1em; color: #9C958E; text-transform: uppercase">{t}</div>'
    return f'''<div style="width: 440px; display: flex; flex-direction: column; gap: 16px; background: #363432; border-radius: 28px; padding: 26px; box-sizing: border-box">
<div><div style="font-size: 26px; font-weight: 900; color: #F7F3EE">{name}</div><div style="font-size: 14px; line-height: 1.45; color: #D6CFC7; margin-top: 4px; min-height: 42px">{note}</div></div>
{searched(sp, name)}
{lab("As in your launcher search")}
<div style="display: flex; gap: 9px">{acc}</div>{lab("With each accent")}
<div style="display: flex; gap: 12px; align-items: flex-end">{sizes}</div>{lab("64 · 48 · 36 · 28 · 20 dp")}
<div style="display: flex; gap: 12px">{th}</div>{lab("Android themed icons, light and dark")}
</div>'''
picks = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 56px; background: #2C2A28; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #F0A07E">YANTRA · APP ICON · FLAT</div>
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: #F7F3EE; letter-spacing: -0.02em">Three to choose from</h1>
<p style="margin: 12px 0 30px; max-width: 900px; font-size: 17px; line-height: 1.5; color: #D6CFC7">Each is two flat colours on a light tile, so it stays light in dark mode, as TickTick and Tweek do. All three are plain vectors: one path, one circle, and for the open gate a trim on the path.</p>
<div style="display: flex; gap: 22px">{"".join(pick(n, t, sp) for n, t, sp in PICKS)}</div>
</div>'''
open(f"{out}/FlatPicks.dc.html","w").write(doc("Flat: three to choose from", picks, 1500, 1075))

def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 76px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(flat(58, rx="34%", **sp), n) for n, _, sp in PICKS]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:8] + ours + gen[8:9] + gen[9:12])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/FlatHomeLight.dc.html","w").write(doc("Flat picks on a light home screen", home(False), 390, 844))
open(f"{out}/FlatHomeDark.dc.html","w").write(doc("Flat picks on a dark home screen", home(True), 390, 844))
