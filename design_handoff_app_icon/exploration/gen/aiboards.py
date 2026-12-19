import sys; sys.path.insert(0, sys.argv[1])
from icon import *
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

# ---------- Explore ----------
groups = [("weight","01","Weight","How heavy the frame is. Round two stopped at the second one."),
          ("gates","02","Gates","The gates carry the identity. Their shape decides whether it reads as a yantra, a gear or a flower."),
          ("holds","03","What it holds","What sits inside the frame: the bindu alone, or more of the yantra."),
          ("tile","04","Meeting the tile","How big the mark sits and how it touches the edge."),
          ("colour","05","Colour","The tile and ink, all within Yantra’s coral, cream and warm black."),
          ("hybrid","06","Hybrids","The strongest gates combined with the strongest treatments.")]
def cell(v):
    return f'''<div style="width: 138px; display: flex; flex-direction: column; gap: 10px">{v["fn"](120)}<div><div style="font-size: 15px; font-weight: 800; color: {INK}">{v["name"]}</div><div style="font-size: 12.5px; line-height: 1.4; color: {MUTED}; margin-top: 2px">{v["note"]}</div></div></div>'''
rows = ""
for g, num, title, note in groups:
    items = "".join(cell(v) for v in C.values() if v["group"] == g)
    rows += f'''<section style="display: flex; gap: 36px; padding: 28px 0; border-top: 1px solid #E4DDD5">
<div style="width: 230px; flex: none"><div style="font-size: 13px; font-weight: 900; color: #B54A24; letter-spacing: .1em">{num}</div><h2 style="margin: 6px 0 0; font-size: 24px; font-weight: 900; color: {INK}">{title}</h2><p style="margin: 6px 0 0; font-size: 14px; line-height: 1.45; color: {SEC}">{note}</p></div>
<div style="display: flex; gap: 18px; flex-wrap: wrap">{items}</div></section>'''
explore = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 40px; background: #F7F2EC; font-family: Nunito, system-ui, sans-serif">
<div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON</div>
<h1 style="margin: 8px 0 0; font-size: 56px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Exploring the bhupura</h1>
<p style="margin: 12px 0 28px; max-width: 760px; font-size: 18px; line-height: 1.5; color: {SEC}">Thirty-five takes on one mark, each changing one thing: weight, gates, what the frame holds, how it meets the tile, colour, and hybrids of the strongest. Every one keeps the frame and the bindu.</p>
{rows}
</div>'''
open(f"{out}/Main.dc.html","w").write(doc("App icon exploration", explore, 1500, 2000))

# ---------- Shortlist ----------
picks = [("A","Bindu, bold","t_lift","The current mark, made bold, with a flat shadow so it sits on the tile. The smallest step from today."),
         ("B","Petal","x_round_two","Round gates and a lighter coral inside. The friendliest, closest to TickTick’s warmth."),
         ("C","Temple","x_t_tri","Traditional T-gates around a trikona and bindu. The most yantra, and the most distinctive in a grid."),
         ("D","Crossed","h_done","A calligraphic ink strike crosses the frame under the bindu. Says what the app does: you cross things off.")]
def safe(svg):
    # full-bleed tile, mark shrunk into Android's adaptive-icon safe zone
    i = svg.index("/>", svg.index("<rect")) + 2
    return svg[:i].replace('rx="23"', 'rx="0"') + '<g transform="translate(9 9) scale(.82)">' + svg[i:].replace("</svg>", "</g></svg>")
def shaped(key, s, shape):
    svg = C[key]["fn"](s)
    rad = {"circle":"50%","squircle":"30%","square":"16%","tear":"50% 50% 50% 16%"}[shape]
    svg = safe(svg)
    return f'<div style="width: {s}px; height: {s}px; border-radius: {rad}; overflow: hidden; flex: none">{svg}</div>'
def mono(key, s, bg, fg):
    v = C[key]["fn"](s)
    q = chr(34)
    v = safe(v).replace(CORAL, "__BG__").replace(CREAM, "__BG__").replace("#FFFFFF", fg).replace("#F08A62", fg + q + " fill-opacity=" + q + ".22").replace(DEEP, bg).replace("__BG__", bg)
    return f'<div style="width: {s}px; height: {s}px; border-radius: 50%; overflow: hidden; flex: none">{v}</div>'
def card(letter, name, key, note):
    lab = lambda t: f'<span style="font-size: 11.5px; font-weight: 800; color: {MUTED}">{t}</span>'
    col = lambda inner, t: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 8px">{inner}{lab(t)}</div>'
    return f'''<section style="flex: 1; background: #FFFFFF; border-radius: 28px; padding: 28px; display: flex; flex-direction: column; gap: 22px; box-shadow: 0 1px 2px rgba(60,40,20,.05), 0 8px 24px rgba(60,40,20,.06)">
<div style="display: flex; gap: 22px; align-items: center">{C[key]["fn"](168)}<div><div style="font-size: 13px; font-weight: 900; color: #B54A24; letter-spacing: .1em">{letter}</div><h2 style="margin: 4px 0 0; font-size: 26px; font-weight: 900; color: {INK}">{name}</h2><p style="margin: 6px 0 0; font-size: 14px; line-height: 1.45; color: {SEC}">{note}</p></div></div>
<div style="display: flex; flex-direction: column; gap: 10px"><h3 style="margin: 0; font-size: 13px; font-weight: 900; letter-spacing: .08em; color: {MUTED}">LAUNCHER MASKS</h3>
<div style="display: flex; gap: 18px; padding: 16px; background: #F7F2EC; border-radius: 18px; justify-content: space-between">{col(shaped(key,72,"circle"),"Circle")}{col(shaped(key,72,"squircle"),"Squircle")}{col(shaped(key,72,"square"),"Rounded")}{col(shaped(key,72,"tear"),"Teardrop")}</div></div>
<div style="display: flex; flex-direction: column; gap: 10px"><h3 style="margin: 0; font-size: 13px; font-weight: 900; letter-spacing: .08em; color: {MUTED}">SIZES AND THEMED ICONS</h3>
<div style="display: flex; gap: 14px; align-items: flex-end; padding: 16px; background: #F7F2EC; border-radius: 18px">{col(C[key]["fn"](48),"48")}{col(C[key]["fn"](32),"32")}{col(C[key]["fn"](24),"24")}<div style="flex: 1"></div>{col(mono(key,52,"#E4DCD2","#3B342E"),"Themed, light")}{col(mono(key,52,"#3B342E","#E9E1D7"),"Themed, dark")}</div></div>
</section>'''
short = f'''<div style="width: 1500px; box-sizing: border-box; padding: 60px 64px 64px; background: #F7F2EC; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; gap: 26px">
<div><div style="font-size: 13px; font-weight: 900; letter-spacing: .12em; color: #B54A24">YANTRA · APP ICON</div>
<h1 style="margin: 8px 0 0; font-size: 48px; line-height: 1.05; font-weight: 900; color: {INK}; letter-spacing: -0.02em">Four to choose between</h1>
<p style="margin: 12px 0 0; max-width: 760px; font-size: 17px; line-height: 1.5; color: {SEC}">Each tested the way Android will show it: under every launcher mask, with the mark pulled into the adaptive-icon safe zone, at small sizes, and as a one-colour themed icon.</p></div>
<div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 24px">{"".join(card(*p) for p in picks)}</div>
</div>'''
open(f"{out}/Shortlist.dc.html","w").write(doc("App icon shortlist", short, 1500, 1500))

# ---------- Home screens ----------
GEN = [("#4B7BE5","circle"),("#3FA37B","wave"),("#E2B33C","sun"),("#8C6BD9","square"),("#E46A8F","heart"),("#3B9FB3","drop"),("#6F7781","gear"),("#C9773A","book"),("#5A9A4E","leaf"),("#3E4A8C","moon"),("#D4573F","play"),("#2F8F8A","chat")]
GL = {"circle":'<circle cx="50" cy="50" r="18" fill="none" stroke="#fff" stroke-width="7"/>',"wave":'<path d="M26 54c8-12 16-12 24 0s16 12 24 0" fill="none" stroke="#fff" stroke-width="7" stroke-linecap="round"/>',"sun":'<circle cx="50" cy="50" r="13" fill="#fff"/>',"square":'<rect x="32" y="32" width="36" height="36" rx="8" fill="none" stroke="#fff" stroke-width="7"/>',"heart":'<path d="M50 68 32 50a10 10 0 0 1 18-12 10 10 0 0 1 18 12z" fill="#fff"/>',"drop":'<path d="M50 28c10 14 16 22 16 30a16 16 0 0 1-32 0c0-8 6-16 16-30z" fill="#fff"/>',"gear":'<circle cx="50" cy="50" r="17" fill="none" stroke="#fff" stroke-width="8" stroke-dasharray="7 4.5"/>',"book":'<path d="M30 34h18v34H30zM52 34h18v34H52z" fill="#fff"/>',"leaf":'<path d="M30 68C30 44 46 30 70 30c0 24-14 38-40 38z" fill="#fff"/>',"moon":'<path d="M60 30a20 20 0 1 0 10 30 16 16 0 0 1-10-30z" fill="#fff"/>',"play":'<path d="M42 32l26 18-26 18z" fill="#fff"/>',"chat":'<path d="M30 34h40v26H46l-10 9v-9h-6z" fill="#fff"/>'}
def gen_icon(i, s=58):
    c, g = GEN[i % len(GEN)]
    return f'<svg width="{s}" height="{s}" viewBox="0 0 100 100" aria-hidden="true" style="display: block"><rect width="100" height="100" rx="30" fill="{c}"/>{GL[g]}</svg>'
DOCK = [("#7C8B3A","chat"),("#B5487A","play"),("#2E6FB0","book"),("#9A6A3E","circle")]
def dock_icon(i, s=58):
    c, g = DOCK[i]
    return f'<svg width="{s}" height="{s}" viewBox="0 0 100 100" aria-hidden="true" style="display: block"><rect width="100" height="100" rx="30" fill="{c}"/>{GL[g]}</svg>'
def home(dark):
    wall = "#2B2A2E" if dark else "#E9DFD3"
    band = "#38363B" if dark else "#DDD0C1"
    lc = "#F2EEE9" if dark else "#2B2724"
    cellf = lambda icon, label: f'<div style="display: flex; flex-direction: column; align-items: center; gap: 6px; width: 72px">{icon}<span style="font-size: 12px; font-weight: 700; color: {lc}; white-space: nowrap">{label}</span></div>'
    names = ["Clock","Photos","Weather","Files","Health","Water","Settings","Reader","Garden","Sleep","Video","Messages"]
    names += ["Maps","Music","Camera","Mail","Bank","Notes","Calc","Radio"]
    ours = [cellf(f'<div style="width: 58px; height: 58px; border-radius: 30%; overflow: hidden">{safe(C[k]["fn"](58))}</div>', f"Yantra {l}") for l, _, k, _ in picks]
    gen = [cellf(gen_icon(i), names[i]) for i in range(16)]
    grid = "".join(gen[:8] + ours + gen[8:12])
    dock = "".join(cellf(dock_icon(i), "") for i in range(4)).replace('<span style="font-size: 12px; font-weight: 700; color: ' + lc + '; white-space: nowrap"></span>', "")
    return f'''<div style="width: 390px; height: 844px; box-sizing: border-box; background: {wall}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; padding: 70px 20px 28px; gap: 26px">
<div style="font-size: 64px; font-weight: 300; color: {lc}; letter-spacing: -0.02em; padding-left: 8px">09:41</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 0; justify-items: center">{grid}</div>
<div style="flex: 1"></div>
<div style="background: {band}; border-radius: 30px; padding: 14px 0; display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); justify-items: center">{dock}</div>
</div>'''
open(f"{out}/HomeLight.dc.html","w").write(doc("Home screen, light wallpaper", home(False), 390, 844))
open(f"{out}/HomeDark.dc.html","w").write(doc("Home screen, dark wallpaper", home(True), 390, 844))
