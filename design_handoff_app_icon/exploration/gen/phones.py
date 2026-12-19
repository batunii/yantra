import sys; sys.path.insert(0, sys.argv[1])
from solid import *
outdir = sys.argv[2]
FONT = '<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Nunito:wght@400;600;700;800;900&amp;display=swap">'
def doc(title, body, w=390, h=844, theme=DARK):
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
a{{color:{theme["coral"]}}}a:hover{{color:{theme["coral"]}}}
button{{font-family:inherit}}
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
def ibtn(name, label, t, size=24):
    return f'<button aria-label="{label}" style="all: unset; width: 44px; height: 44px; border-radius: 14px; display: flex; align-items: center; justify-content: center; cursor: pointer">{sicon(name,size,t["sec"])}</button>'

def task(t, g, title, meta, metacol=None, done=False, seed=1, note=None, last=False):
    bd = "" if last else f"border-bottom: 1px solid {t['line']};"
    ttl = strike(title, t["coral"], t["muted"], seed) if done else f'<span style="color: {t["text"]}">{title}</span>'
    right = f'<span style="font-size: 12.5px; font-weight: 700; color: {t["muted"]}; flex: none">{note}</span>' if note else ''
    return f'''<div style="display: flex; align-items: center; gap: 4px; padding: 3px 14px 3px 4px; {bd}">
<button aria-label="{'Undo' if done else 'Complete'}: {title}" style="all: unset; width: 44px; height: 44px; display: flex; align-items: center; justify-content: center; flex: none; cursor: pointer">{g}</button>
<div style="flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 1px; padding: 7px 0"><span style="font-size: 15.5px; font-weight: 600">{ttl}</span><span style="font-size: 12.5px; font-weight: 700; color: {metacol or t['muted']}">{meta}</span></div>{right}</div>'''

def today(t, name):
    G = lambda s, pri=None: glyph(s, 25, t["idle"], t["coral"], t["surf"], pri)
    dots = ''.join(f'<span style="width: 9px; height: 9px; border-radius: 50%; background: {t["coral"] if i<3 else "transparent"}; box-shadow: inset 0 0 0 1.6px {t["coral"] if i<3 else t["idle"]}"></span>' for i in range(7))
    tab = lambda n, l, on=False: f'<a href="#" aria-label="{l}" style="text-decoration: none; flex: 1; height: 56px; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 3px">{sicon(n,26,t["coral"] if on else t["idle"])}<span style="font-size: 11px; font-weight: 800; color: {t["coral"] if on else t["muted"]}">{l}</span></a>'
    card = f'background: {t["surf"]}; border-radius: 20px;'
    body = f'''<div style="position: relative; width: 390px; height: 844px; box-sizing: border-box; background: {t["page"]}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; overflow: hidden">
<div style="flex: 1; padding: 18px 16px 0; display: flex; flex-direction: column; gap: 14px; min-height: 0">
<header style="display: flex; align-items: center; gap: 4px">
<button aria-label="Open lists" style="all: unset; width: 44px; height: 44px; display: flex; align-items: center; justify-content: center; cursor: pointer; margin-left: -8px">{sicon("lists",22,t["sec"])}</button>
<div style="flex: 1"><h1 style="margin: 0; font-size: 26px; font-weight: 900; color: {t["text"]}; letter-spacing: -0.02em">Today</h1></div>
{ibtn("search","Search",t,22)}{ibtn("more","More",t,22)}
</header>
<div style="display: flex; align-items: center; justify-content: space-between; padding: 0 4px">
<span style="font-size: 14px; font-weight: 700; color: {t["sec"]}">Thursday 17 December</span>
<div style="display: flex; align-items: center; gap: 6px" role="img" aria-label="3 of 7 done">{dots}<span style="font-size: 13px; font-weight: 800; color: {t["coral"]}; margin-left: 4px">3/7</span></div>
</div>
<section style="{card} padding: 4px 0 2px">
<div style="display: flex; align-items: center; padding: 8px 16px 2px">
<h2 style="flex: 1; margin: 0; font-size: 15px; font-weight: 800; color: {t["text"]}">Overdue</h2>
<button style="all: unset; font-size: 14.5px; font-weight: 800; color: {t["coral"]}; padding: 10px 4px; cursor: pointer">Postpone</button>
<span style="font-size: 13px; font-weight: 700; color: {t["muted"]}; margin-left: 10px">2</span>
</div>
{task(t,G("open",t["crim"]),"Renew passport","Tue 15 Dec",t["crim"],note="Admin")}
{task(t,G("open"),"Reply to Aoife about the venue","Wed 16 Dec",t["crim"],note="Wedding",last=True)}
</section>
<section style="{card} padding: 4px 0 2px">
<div style="display: flex; align-items: center; padding: 8px 16px 2px"><h2 style="flex: 1; margin: 0; font-size: 15px; font-weight: 800; color: {t["text"]}">Today</h2><span style="font-size: 13px; font-weight: 700; color: {t["muted"]}">5</span></div>
{task(t,G("progress"),"Draft chapter three","In progress · 2 sessions",t["coral"],note="Book")}
{task(t,G("open",t["amb"]),"Book flights for March","10:00",note="Travel")}
{task(t,G("open"),"Call the plumber","16:00",note="Home")}
{task(t,G("done"),"Morning walk","Done 07:40",done=True,seed=4)}
{task(t,G("done"),"Water the plants","Done 08:05",done=True,seed=9,last=True)}
</section>
</div>
<button aria-label="Add task" style="all: unset; position: absolute; right: 18px; bottom: 150px; width: 58px; height: 58px; border-radius: 50%; background: {t["coral"]}; display: flex; align-items: center; justify-content: center; box-shadow: 0 8px 22px rgba(216,90,48,.38); cursor: pointer">{sicon("add",26,"#FFFFFF")}</button>
<div style="margin: 10px 12px 8px; {card} background: {t["high"]}; padding: 8px 8px 8px 12px; display: flex; align-items: center; gap: 12px">
{strata(40,t["idle"],t["muted"],t["coral"])}
<div style="flex: 1; min-width: 0"><div style="font-size: 14px; font-weight: 800; color: {t["text"]}">Draft chapter three</div><div style="font-size: 12.5px; font-weight: 700; color: {t["coral"]}">18:24 left · session 3</div></div>
<button aria-label="Pause session" style="all: unset; width: 44px; height: 44px; border-radius: 50%; background: {t["coral"]}; display: flex; align-items: center; justify-content: center; cursor: pointer"><svg width="20" height="20" viewBox="0 0 28 28" aria-hidden="true"><rect x="8.5" y="6.5" width="4" height="15" rx="1.6" fill="#fff"/><rect x="15.5" y="6.5" width="4" height="15" rx="1.6" fill="#fff"/></svg></button>
</div>
<nav style="display: flex; padding: 2px 8px 10px; border-top: 1px solid {t["line"]}; background: {t["page"]}">
{tab("tasks","Tasks",True)}{tab("calendar","Calendar")}{tab("focus","Focus")}{tab("stats","Stats")}{tab("settings","Settings")}
</nav>
</div>'''
    open(f"{outdir}/{name}", "w").write(doc("Today, " + ("dark" if t is DARK else "light"), body, theme=t))

def drawer(t):
    def row(icon, col, label, count=None, sel=False, chev=False):
        bg = f"background: {t['pill']};" if sel else ""
        c = f'<span style="font-size: 13.5px; font-weight: 700; color: {t["coral"] if sel else t["muted"]}">{count}</span>' if count else ''
        ch = f'<svg width="14" height="14" viewBox="0 0 28 28" aria-hidden="true"><path d="M11 6l8 8-8 8" fill="none" stroke="{t["muted"]}" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/></svg>' if chev else ''
        return f'<a href="#" style="text-decoration: none; display: flex; align-items: center; gap: 14px; height: 48px; padding: 0 14px; border-radius: 14px; {bg}">{sicon(icon,24,col)}<span style="flex: 1; font-size: 15.5px; font-weight: 800; color: {t["text"]}">{label}</span>{c}{ch}</a>'
    lab = lambda s: f'<h2 style="margin: 10px 14px 2px; font-size: 12.5px; font-weight: 800; letter-spacing: .08em; color: {t["muted"]}">{s}</h2>'
    body = f'''<div style="width: 390px; height: 844px; box-sizing: border-box; padding: 20px 12px 14px; background: {t["page"]}; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; gap: 2px; overflow: hidden">
<header style="display: flex; align-items: center; gap: 12px; padding: 0 4px 0 10px; height: 56px; margin-bottom: 8px">
{appicon("a",36)}
<span style="flex: 1; font-size: 19px; font-weight: 900; color: {t["text"]}; letter-spacing: -0.01em">Yantra</span>
{ibtn("search","Search",t,22)}{ibtn("bell","Reminders",t,22)}
</header>
{row("today",t["coral"],"Today","5",sel=True)}
{row("inbox",t["idle"],"Inbox","3")}
{row("upcoming",t["idle"],"Upcoming","12")}
{row("tag",t["idle"],"Labels",chev=True)}
<div style="height: 1px; background: {t["line"]}; margin: 8px 14px"></div>
{row("sessions",t["idle"],"Sessions","2 today")}
{lab("SMART LISTS")}
{row("smart","#D9447F","Due this week","6")}
{row("smart","#3B7CF0","Waiting on others","4")}
{lab("LISTS")}
{row("note","#13979C","Book notes","14")}
{row("lists","#8E7CE8","Wedding","9")}
{row("ink","#E0A23A","Sketchbook","6")}
{row("lists","#D9447F","Groceries","11")}
<div style="height: 1px; background: {t["line"]}; margin: 8px 14px"></div>
{row("tasks",t["idle"],"Completed")}
<div style="flex: 1"></div>
<div style="display: flex; align-items: center; justify-content: space-between; padding: 0 2px 0 14px">
<a href="#" style="text-decoration: none; display: flex; align-items: center; gap: 12px; height: 44px">{sicon("add",20,t["sec"])}<span style="font-size: 15px; font-weight: 800; color: {t["sec"]}">New list</span></a>
{ibtn("settings","Settings",t,22)}
</div>
</div>'''
    open(f"{outdir}/Drawer.dc.html", "w").write(doc("Lists drawer, dark", body, theme=t))

today(DARK, "Today.dc.html"); today(LIGHT, "TodayLight.dc.html"); drawer(DARK)
