import sys; sys.path.insert(0, sys.argv[1])
from paper import *
from ft import icon, ACC_D, ACC_L, TODAY, mono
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
INK="#26221F"; MUTED="#6E665F"; SEC="#4F4842"
TRS = [("solid","Solid","One even line, as in round three."),
       ("double","Double line","Two parallel lines on the same path, the way a bhupura is drawn by hand."),
       ("inline","Bold and fine","A bold outer line with a fine companion inside."),
       ("triple","Three lines","The traditional three-line wall. Rich large, busy below 40px."),
       ("nib","Broad nib","As if drawn with a pen held at 30°: uprights swell, the horizontal lines thin out."),
       ("hand","Hand-drawn","A slight tremor in the line, like ink on real paper."),
       ("sketch","Two passes","Drawn twice, a hair apart, like a quick confident sketch.")]
head = "".join(f'<div style="width: 150px; text-align: left"><div style="display: flex; align-items: center; gap: 8px"><span style="width: 14px; height: 14px; border-radius: 50%; background: {c}"></span><span style="font-size: 14px; font-weight: 800; color: {INK}">{n}</span></div><div style="font-size: 12px; color: {MUTED}; margin-top: 2px">{c}</div></div>' for n, c in INKS)
head += f'<div style="width: 150px"><div style="font-size: 14px; font-weight: 800; color: {INK}">Umber, on grain</div><div style="font-size: 12px; color: {MUTED}; margin-top: 2px">A faint paper tooth</div></div>'
rows = ""
for i, (tr, name, note) in enumerate(TRS):
    cells = "".join(f'<div style="width: 150px; display: flex; align-items: flex-end; gap: 8px">{picon(104, tr, c, seed=i+2)}{picon(32, tr, c, seed=i+2)}</div>' for _, c in INKS)
    cells += f'<div style="width: 150px; display: flex; align-items: flex-end; gap: 8px">{picon(104, tr, "#4E3426", grain=True, seed=i+2)}{picon(32, tr, "#4E3426", grain=True, seed=i+2)}</div>'
    rows += f'''<section style="display: flex; gap: 30px; padding: 22px 0; border-top: 1px solid #D8CCBF; align-items: center">
<div style="width: 240px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #B54A24; letter-spacing: .1em">{i+1:02d}</div><h2 style="margin: 4px 0 0; font-size: 22px; font-weight: 900; color: {INK}">{name}</h2><p style="margin: 4px 0 0; font-size: 13.5px; line-height: 1.45; color: {SEC}">{note}</p></div>
<div style="display: flex; gap: 22px">{cells}</div></section>'''
main = f'''<div style="width: 1400px; box-sizing: border-box; padding: 60px 64px 40px; background: #E9E0D5; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON · PAPER</div>
<h1 style="margin: 8px 0 0; font-size: 54px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Paper, inked</h1>
<p style="margin: 12px 0 0; max-width: 780px; font-size: 18px; line-height: 1.5; color: {SEC}">The same path, bindu and halo on the paper ground. Down the side: how the line is drawn. Across: four warm blacks, then umber on a faint paper grain. The mark sits at 62dp, so the paper has room around it.</p>
<div style="display: flex; gap: 30px; padding: 30px 0 14px"><div style="width: 240px; flex: none"></div><div style="display: flex; gap: 22px">{head}</div></div>
{rows}
</div>'''
open(f"{out}/Paper.dc.html","w").write(doc("Paper, inked", main, 1400, 1500))

PICKS = [("pen","Pen","Umber ink, broad nib. Looks drawn with a fountain pen, and stays a single line.", dict(tr="nib", ink="#4E3426")),
         ("wall","Wall","Sepia, double line. The bhupura’s wall as a yantra is drawn, still clear at 32px.", dict(tr="double", ink="#3D2C22")),
         ("tooth","Tooth","Umber, bold and fine, on a faint paper grain. The most crafted, the most like an object.", dict(tr="inline", ink="#4E3426", grain=True))]
def col(inner, t):
    return f'<div style="display: flex; flex-direction: column; align-items: center; gap: 8px">{inner}<span style="font-size: 11.5px; font-weight: 800; color: {MUTED}">{t}</span></div>'
def pcard(key, name, note, sp):
    accs = "".join(col(picon(60, bindu=ACC_L[a], **sp), a.capitalize()) for a in ACC_L)
    masks = "".join(col(picon(64, rx=r, **sp), n) for n, r in [("Circle","50%"),("Squircle","30%"),("Rounded","16%"),("Teardrop","50% 50% 50% 16%")])
    sizes = "".join(col(picon(z, **sp), str(z)) for z in (48, 32, 24))
    them = col(mono(48, "#E4DCD2", "#3B342E", 1.8), "Themed, light") + col(mono(48, "#3B342E", "#E9E1D7", 1.8), "Themed, dark")
    box = 'display: flex; padding: 14px 16px; background: #E9E0D5; border-radius: 18px'
    h3 = f'margin: 0; font-size: 12.5px; font-weight: 900; letter-spacing: .08em; color: {MUTED}'
    return f'''<section style="background: #FFFFFF; border-radius: 28px; padding: 28px; display: flex; flex-direction: column; gap: 20px; box-shadow: 0 1px 2px rgba(60,40,20,.05), 0 8px 24px rgba(60,40,20,.06)">
<div style="display: flex; gap: 22px; align-items: center">{picon(160, **sp)}<div><h2 style="margin: 0; font-size: 28px; font-weight: 900; color: {INK}">{name}</h2><p style="margin: 6px 0 0; font-size: 14px; line-height: 1.45; color: {SEC}">{note}</p></div></div>
<div style="display: flex; flex-direction: column; gap: 10px"><h3 style="{h3}">YOUR FIVE ACCENTS</h3><div style="{box}; justify-content: space-between">{accs}</div></div>
<div style="display: flex; flex-direction: column; gap: 10px"><h3 style="{h3}">LAUNCHER MASKS</h3><div style="{box}; justify-content: space-between">{masks}</div></div>
<div style="display: flex; flex-direction: column; gap: 10px"><h3 style="{h3}">SIZES AND THEMED</h3><div style="{box}; gap: 14px; align-items: flex-end">{sizes}<div style="flex: 1"></div>{them}</div></div>
</section>'''
short = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 64px; background: #F7F2EC; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; gap: 26px">
<div><div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON · PAPER</div>
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Three inked papers</h1>
<p style="margin: 12px 0 0; max-width: 860px; font-size: 17px; line-height: 1.5; color: {SEC}">The strongest combinations, in all five accents, under every mask, small, and themed. A themed icon is one flat colour by Android’s rule, so it stays a clean single line in all three.</p></div>
<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 24px">{"".join(pcard(*p) for p in PICKS)}</div>
</div>'''
open(f"{out}/PaperPicks.dc.html","w").write(doc("Three inked papers", short, 1500, 1000))

# home screens with picks
sys.argv = [sys.argv[0]]
import importlib.util
GEN = [("#4B7BE5","circle"),("#3FA37B","wave"),("#E2B33C","sun"),("#8C6BD9","square"),("#E46A8F","heart"),("#3B9FB3","drop"),("#6F7781","gear"),("#C9773A","book"),("#5A9A4E","leaf"),("#3E4A8C","moon"),("#D4573F","play"),("#2F8F8A","chat"),("#7C8B3A","chat"),("#B5487A","play"),("#2E6FB0","book"),("#9A6A3E","circle")]
GL = {"circle":'<circle cx="50" cy="50" r="18" fill="none" stroke="#fff" stroke-width="7"/>',"wave":'<path d="M26 54c8-12 16-12 24 0s16 12 24 0" fill="none" stroke="#fff" stroke-width="7" stroke-linecap="round"/>',"sun":'<circle cx="50" cy="50" r="13" fill="#fff"/>',"square":'<rect x="32" y="32" width="36" height="36" rx="8" fill="none" stroke="#fff" stroke-width="7"/>',"heart":'<path d="M50 68 32 50a10 10 0 0 1 18-12 10 10 0 0 1 18 12z" fill="#fff"/>',"drop":'<path d="M50 28c10 14 16 22 16 30a16 16 0 0 1-32 0c0-8 6-16 16-30z" fill="#fff"/>',"gear":'<circle cx="50" cy="50" r="17" fill="none" stroke="#fff" stroke-width="8" stroke-dasharray="7 4.5"/>',"book":'<path d="M30 34h18v34H30zM52 34h18v34H52z" fill="#fff"/>',"leaf":'<path d="M30 68C30 44 46 30 70 30c0 24-14 38-40 38z" fill="#fff"/>',"moon":'<path d="M60 30a20 20 0 1 0 10 30 16 16 0 0 1-10-30z" fill="#fff"/>',"play":'<path d="M42 32l26 18-26 18z" fill="#fff"/>',"chat":'<path d="M30 34h40v26H46l-10 9v-9h-6z" fill="#fff"/>'}
def gen_icon(i, s=58):
    c, g = GEN[i]
    return f'<svg width="{s}" height="{s}" viewBox="0 0 100 100" aria-hidden="true" style="display: block"><rect width="100" height="100" rx="30" fill="{c}"/>{GL[g]}</svg>'
def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"; band = "#38363B" if dark else "#DDD0C1"; lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda ic, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 76px">{ic}' + (f'<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span>' if label else '') + '</div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    ours = [cellf(icon(58, rx="30%", **TODAY), "Today")] + [cellf(picon(58, rx="30%", **sp), n) for _, n, _, sp in PICKS]
    gen = [cellf(gen_icon(i), names[i]) for i in range(12)]
    grid = "".join(gen[:8] + ours + gen[8:12])
    dock = "".join(cellf(gen_icon(12 + i), "") for i in range(4))
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 18px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 10px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/PaperHomeLight.dc.html","w").write(doc("Paper picks on a light home screen", home(False), 390, 844))
open(f"{out}/PaperHomeDark.dc.html","w").write(doc("Paper picks on a dark home screen", home(True), 390, 844))
