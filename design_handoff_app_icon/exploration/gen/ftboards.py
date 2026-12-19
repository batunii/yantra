import sys; sys.path.insert(0, sys.argv[1])
from ft import *
out = sys.argv[2]
FONT='<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Nunito:wght@400;600;700;800;900&amp;display=swap">'
def doc(title, body, w, h):
    return f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>{title}</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
{FONT}
<style>
body{{margin:0}}
a{{color:#B54A24}}a:hover{{color:#8E3518}}
</style>
</helmet>
{body}
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"$preview":{{"width":{w},"height":{h}}}}}'>
class Component extends DCLogic {{
renderVals() {{ return {{}}; }}
}}
</script>
</body>
</html>
'''
INK="#26221F"; MUTED="#6E665F"; SEC="#4F4842"; CR="#F1ECE4"

# graded finishes
FIN = {
 "today": dict(name="Today", note="As shipped: graphite ground, grey frame, coral bindu.", spec=dict(TODAY)),
 "graphite": dict(name="Graphite, lit", note="Today’s ground. Brighter cream frame, a hair heavier, and the bindu’s halo from the done state.",
                  spec=dict(ground="#1B1814", frame="#EDE6DC", bindu=ACC_D["coral"], sw=1.8, halo=.2)),
 "paper": dict(name="Paper", note="Warm paper ground, graphite frame, coral bindu with its halo, and a soft lift. Light and welcoming.",
               spec=dict(ground="#F7F1E8", frame="#2E2925", bindu=ACC_L["coral"], sw=1.8, halo=.16, lift=.6, lift_col="#8A6A50", edge="#E6DACB")),
 "accent": dict(name="Accent ground", note="The accent becomes the tile, with a cream frame and bindu. Loudest; closest to TickTick in a grid.",
                spec=dict(ground=ACC_L["coral"], frame="#FFF4EA", bindu="#FFFFFF", sw=1.8, halo=.18, halo_col="#FFFFFF", lift=.6, lift_col="#5A1E0A")),
}
def spec_acc(key, acc):
    sp = dict(FIN[key]["spec"])
    if key in ("graphite", "today"): sp["bindu"] = ACC_D[acc]
    elif key == "paper": sp["bindu"] = ACC_L[acc]
    elif key == "accent": sp["ground"] = ACC_L[acc]
    return sp

def cell(spec, name, note, today=False):
    tag = f'<span style="font-size: 11px; font-weight: 900; letter-spacing: .08em; color: #FFFFFF; background: {INK}; border-radius: 6px; padding: 2px 7px">TODAY</span>' if today else ''
    return f'''<div style="width: 156px; display: flex; flex-direction: column; gap: 10px">
<div style="display: flex; align-items: flex-end; gap: 10px">{icon(112, **spec)}{icon(36, **spec)}</div>
<div><div style="display: flex; align-items: center; gap: 8px"><span style="font-size: 15px; font-weight: 800; color: {INK}">{name}</span>{tag}</div><div style="font-size: 12.5px; line-height: 1.4; color: {MUTED}; margin-top: 3px">{note}</div></div></div>'''
def row(num, title, note, cells):
    return f'''<section style="display: flex; gap: 36px; padding: 28px 0; border-top: 1px solid #E4DDD5">
<div style="width: 230px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #B54A24; letter-spacing: .1em">{num}</div><h2 style="margin: 6px 0 0; font-size: 24px; font-weight: 900; color: {INK}">{title}</h2><p style="margin: 6px 0 0; font-size: 14px; line-height: 1.45; color: {SEC}">{note}</p></div>
<div style="display: flex; gap: 22px; flex-wrap: wrap">{"".join(cells)}</div></section>'''
T = TODAY
def v(**k): d = dict(T); d.update(k); return d
rows = [
 row("01","Ground","What the mark sits on. Everything else as today.", [
   cell(T,"Graphite","The current flat ground.",True),
   cell(v(ground="#221C18"),"Warm black","A touch warmer and lifted from near-black."),
   cell(v(ground="#2C1D16"),"Ember","Graphite tinted toward the accent, so the tile glows faintly coral."),
   cell(v(ground="#3A3631", frame="#D9D3CA"),"Stone","A mid grey-brown. Stands apart on both light and dark wallpapers."),
   cell(v(ground="#F7F1E8", frame="#3A352F", bindu=ACC_L["coral"], edge="#E6DACB"),"Paper","The light theme’s ground, frame in ink."),
   cell(v(ground=ACC_L["coral"], frame="#FFF4EA", bindu="#FFFFFF"),"Accent","The accent as the tile. Frame and bindu in cream.")]),
 row("02","Frame ink","The colour of the frame. Today’s grey sits close to the ground and fades at 48px.", [
   cell(T,"Grey","#B4B2A9.",True),
   cell(v(frame="#D6D1C8"),"Light stone","Two steps lighter."),
   cell(v(frame="#EDE6DC"),"Cream","The paper colour. Clear but not stark."),
   cell(v(frame="#FFFFFF"),"White","Maximum contrast. A little cold.")]),
 row("03","Weight","Small changes only, in the mark’s own 28-unit space. The path does not move.", [
   cell(v(frame="#EDE6DC"),"1.5","Today’s stroke, here in cream."),
   cell(v(frame="#EDE6DC", sw=1.7),"1.7","Barely heavier."),
   cell(v(frame="#EDE6DC", sw=1.9),"1.9","Holds at 32px."),
   cell(v(frame="#EDE6DC", sw=2.1),"2.1","The most it can take before the gates fill in.")]),
 row("04","Light and depth","Quiet ways to make it feel like an object, using things the app already does.", [
   cell(v(frame="#EDE6DC", sw=1.8),"Flat","Cream frame at 1.8, nothing else."),
   cell(v(frame="#EDE6DC", sw=1.8, wash=.07),"Wash","A faint fill inside the frame, as the app’s priority frames have."),
   cell(v(frame="#EDE6DC", sw=1.8, halo=.2),"Halo","The soft ring the bindu lands with when a task is done."),
   cell(v(frame="#EDE6DC", sw=1.8, lift=.6),"Lift","A soft shadow under the mark."),
   cell(v(frame="#EDE6DC", sw=1.8, halo=.2, wash=.07),"Halo and wash","Both together. The warmest dark version.")]),
 row("05","Scale","How much of the tile the mark fills. Today it uses the whole 66dp safe zone.", [
   cell(v(frame="#EDE6DC", sw=1.8, s=2.1),"60dp","More air around it, like most launcher icons."),
   cell(v(frame="#EDE6DC", sw=1.8),"66dp","Today’s size."),
   cell(v(frame="#EDE6DC", sw=1.8, s=2.55),"71dp","Bigger, but the gates can touch a circle mask.")]),
]
main = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 40px; background: #F7F2EC; font-family: Nunito, system-ui, sans-serif">
<div style="display: flex; gap: 48px; align-items: flex-end; justify-content: space-between">
<div><div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON</div>
<h1 style="margin: 8px 0 0; font-size: 56px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Same mark, new finish</h1>
<p style="margin: 12px 0 0; max-width: 700px; font-size: 18px; line-height: 1.5; color: {SEC}">The bhupura path, the bindu and where they sit are exactly as in the shipped icon. Only the presentation changes: the ground, the ink, a hair of weight, light and depth, and scale.</p></div>
<div style="display: flex; gap: 20px; align-items: center; background: #FFFFFF; border-radius: 24px; padding: 18px 24px; flex: none">
{icon(96, **T)}
<div style="display: flex; flex-direction: column; gap: 6px"><span style="font-size: 12.5px; font-weight: 900; letter-spacing: .08em; color: {MUTED}">FIXED</span>
<span style="font-size: 14px; font-weight: 700; color: {INK}">The bhupura path from YantraGlyph</span>
<span style="font-size: 14px; font-weight: 700; color: {INK}">Bindu r 3.6, at the centre</span>
<span style="font-size: 14px; font-weight: 700; color: {INK}">One accent, only in the bindu</span></div></div>
</div>
<div style="height: 28px"></div>
{"".join(rows)}
</div>'''
open(f"{out}/Main.dc.html","w").write(doc("Same mark, new finish", main, 1500, 1900))

# Shortlist
def masks(sp):
    lab = lambda t: f'<span style="font-size: 11.5px; font-weight: 800; color: {MUTED}">{t}</span>'
    col = lambda inner, t: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 8px">{inner}{lab(t)}</div>'
    return "".join(col(icon(64, rx=r, **sp), n) for n, r in [("Circle","50%"),("Squircle","30%"),("Rounded","16%"),("Teardrop","50% 50% 50% 16%")])
def fincard(key):
    f = FIN[key]; sp = f["spec"]
    lab = lambda t: f'<span style="font-size: 11.5px; font-weight: 800; color: {MUTED}">{t}</span>'
    col = lambda inner, t: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 8px">{inner}{lab(t)}</div>'
    accs = "".join(col(icon(60, **spec_acc(key, a)), a.capitalize()) for a in ACC_D)
    sizes = "".join(col(icon(s, **sp), str(s)) for s in (48, 32, 24))
    return f'''<section style="background: #FFFFFF; border-radius: 28px; padding: 28px; display: flex; flex-direction: column; gap: 20px; box-shadow: 0 1px 2px rgba(60,40,20,.05), 0 8px 24px rgba(60,40,20,.06)">
<div style="display: flex; gap: 22px; align-items: center">{icon(150, **sp)}<div><h2 style="margin: 0; font-size: 26px; font-weight: 900; color: {INK}">{f["name"]}</h2><p style="margin: 6px 0 0; font-size: 14px; line-height: 1.45; color: {SEC}">{f["note"]}</p></div></div>
<div style="display: flex; flex-direction: column; gap: 10px"><h3 style="margin: 0; font-size: 12.5px; font-weight: 900; letter-spacing: .08em; color: {MUTED}">YOUR FIVE ACCENTS</h3><div style="display: flex; justify-content: space-between; padding: 14px 16px; background: #F7F2EC; border-radius: 18px">{accs}</div></div>
<div style="display: flex; flex-direction: column; gap: 10px"><h3 style="margin: 0; font-size: 12.5px; font-weight: 900; letter-spacing: .08em; color: {MUTED}">LAUNCHER MASKS</h3><div style="display: flex; justify-content: space-between; padding: 14px 16px; background: #F7F2EC; border-radius: 18px">{masks(sp)}</div></div>
<div style="display: flex; flex-direction: column; gap: 10px"><h3 style="margin: 0; font-size: 12.5px; font-weight: 900; letter-spacing: .08em; color: {MUTED}">SIZES AND THEMED</h3><div style="display: flex; gap: 14px; align-items: flex-end; padding: 14px 16px; background: #F7F2EC; border-radius: 18px">{sizes}<div style="flex: 1"></div>{col(mono(48,"#E4DCD2","#3B342E",sp["sw"]),"Themed, light")}{col(mono(48,"#3B342E","#E9E1D7",sp["sw"]),"Themed, dark")}</div></div>
</section>'''
short = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 64px; background: #F7F2EC; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; gap: 26px">
<div><div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON</div>
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Three finishes</h1>
<p style="margin: 12px 0 0; max-width: 820px; font-size: 17px; line-height: 1.5; color: {SEC}">Each built from the study’s best moves, shown in all five accents the launcher swaps between, under every mask, small, and themed. The frame is 1.8 in all three; the themed icon follows it.</p></div>
<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 24px">{fincard("graphite")}{fincard("paper")}{fincard("accent")}</div>
</div>'''
open(f"{out}/Shortlist.dc.html","w").write(doc("Three finishes", short, 1500, 1200))

# Home screens
GEN = [("#4B7BE5","circle"),("#3FA37B","wave"),("#E2B33C","sun"),("#8C6BD9","square"),("#E46A8F","heart"),("#3B9FB3","drop"),("#6F7781","gear"),("#C9773A","book"),("#5A9A4E","leaf"),("#3E4A8C","moon"),("#D4573F","play"),("#2F8F8A","chat"),("#7C8B3A","chat"),("#B5487A","play"),("#2E6FB0","book"),("#9A6A3E","circle")]
GL = {"circle":'<circle cx="50" cy="50" r="18" fill="none" stroke="#fff" stroke-width="7"/>',"wave":'<path d="M26 54c8-12 16-12 24 0s16 12 24 0" fill="none" stroke="#fff" stroke-width="7" stroke-linecap="round"/>',"sun":'<circle cx="50" cy="50" r="13" fill="#fff"/>',"square":'<rect x="32" y="32" width="36" height="36" rx="8" fill="none" stroke="#fff" stroke-width="7"/>',"heart":'<path d="M50 68 32 50a10 10 0 0 1 18-12 10 10 0 0 1 18 12z" fill="#fff"/>',"drop":'<path d="M50 28c10 14 16 22 16 30a16 16 0 0 1-32 0c0-8 6-16 16-30z" fill="#fff"/>',"gear":'<circle cx="50" cy="50" r="17" fill="none" stroke="#fff" stroke-width="8" stroke-dasharray="7 4.5"/>',"book":'<path d="M30 34h18v34H30zM52 34h18v34H52z" fill="#fff"/>',"leaf":'<path d="M30 68C30 44 46 30 70 30c0 24-14 38-40 38z" fill="#fff"/>',"moon":'<path d="M60 30a20 20 0 1 0 10 30 16 16 0 0 1-10-30z" fill="#fff"/>',"play":'<path d="M42 32l26 18-26 18z" fill="#fff"/>',"chat":'<path d="M30 34h40v26H46l-10 9v-9h-6z" fill="#fff"/>'}
def gen_icon(i, s=58):
    c, g = GEN[i]
    return f'<svg width="{s}" height="{s}" viewBox="0 0 100 100" aria-hidden="true" style="display: block"><rect width="100" height="100" rx="30" fill="{c}"/>{GL[g]}</svg>'
def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 76px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(icon(58, rx="30%", **FIN[k]["spec"]), lab) for k, lab in [("today","Today"),("graphite","Graphite"),("paper","Paper"),("accent","Accent")]]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:8] + ours + gen[8:12])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/HomeLight.dc.html","w").write(doc("Home screen, light wallpaper", home(False), 390, 844))
open(f"{out}/HomeDark.dc.html","w").write(doc("Home screen, dark wallpaper", home(True), 390, 844))
