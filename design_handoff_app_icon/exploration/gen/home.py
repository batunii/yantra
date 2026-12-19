import sys; sys.path.insert(0, sys.argv[1])
from icons import svg
out = sys.argv[2]
C = dict(coral="#E8603C", green="#1F9D63", blue="#3B7CF0", purple="#8257E6", amber="#D9960F", pink="#D9447F", teal="#13979C", red="#E5484D", ink="#4A433D")
def vcard(n,label,val,c):
    return f'''<a href="#" style="text-decoration: none; background: #FFFFFF; border-radius: 22px; padding: 14px 16px; display: flex; flex-direction: column; gap: 10px; box-shadow: 0 1px 2px rgba(60,40,20,.05), 0 6px 16px rgba(60,40,20,.05)">
<div style="display: flex; justify-content: space-between; align-items: center"><div style="width: 40px; height: 40px; border-radius: 13px; background: {c}1F; display: flex; align-items: center; justify-content: center">{svg(n,22,c)}</div><span style="font-size: 22px; font-weight: 900; color: #2B2724">{val}</span></div>
<span style="font-size: 15px; font-weight: 700; color: #2B2724">{label}</span></a>'''
def row(n,label,val,c):
    return f'''<a href="#" style="text-decoration: none; display: flex; align-items: center; gap: 12px; padding: 8px 4px; min-height: 44px; box-sizing: border-box">
<div style="width: 36px; height: 36px; border-radius: 12px; background: {c}1F; display: flex; align-items: center; justify-content: center">{svg(n,20,c)}</div>
<span style="flex: 1; font-size: 15.5px; font-weight: 700; color: #2B2724">{label}</span><span style="font-size: 14px; font-weight: 700; color: #6E665F">{val}</span></a>'''
def task(color,title,meta,done=False):
    if done:
        box=f'<svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="10" fill="{color}"/><path d="M7.8 12.3l2.9 2.9 5.5-5.6" fill="none" stroke="#fff" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/></svg>'
        tstyle="color: #8C847C; text-decoration: line-through"
    else:
        box=f'<svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="9.5" fill="{color}" fill-opacity="0.12" stroke="{color}" stroke-width="2"/></svg>'
        tstyle="color: #2B2724"
    return f'''<div style="display: flex; align-items: center; gap: 12px; padding: 9px 0">
<button aria-label="Complete task" style="all: unset; width: 44px; height: 44px; margin: -10px -10px -10px -10px; display: flex; align-items: center; justify-content: center; cursor: pointer">{box}</button>
<div style="flex: 1; display: flex; flex-direction: column; gap: 2px"><span style="font-size: 15px; font-weight: 600; {tstyle}">{title}</span><span style="font-size: 12.5px; font-weight: 600; color: #6E665F">{meta}</span></div></div>'''
label = 'font-size: 13px; font-weight: 800; letter-spacing: .08em; color: #6E665F; margin: 0'
html = f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Yantra Home with friendly icons</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Nunito:wght@400;600;700;800;900&amp;display=swap">
<style>
body{{margin:0}}
a{{color:#E8603C}}a:hover{{color:#B8431F}}
.ic{{fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round;flex:none}}
.ic .f{{fill:currentColor;fill-opacity:.16}}
.ic circle[r=".6"],.ic circle[r=".9"],.ic circle[r="1"],.ic circle[r="1.6"]{{fill:currentColor}}
</style>
</helmet>
<div style="position: relative; width: 390px; height: 844px; box-sizing: border-box; padding: 28px 20px 24px; background: #FBF9F6; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; gap: 18px; overflow: hidden">
<header style="display: flex; justify-content: space-between; align-items: center">
<div><div style="font-size: 14px; font-weight: 700; color: #6E665F">Thursday, 17 December</div><h1 style="margin: 2px 0 0; font-size: 30px; font-weight: 900; color: #2B2724; letter-spacing: -0.02em">Good morning</h1></div>
<button aria-label="Search" style="all: unset; width: 44px; height: 44px; border-radius: 15px; background: #FFFFFF; display: flex; align-items: center; justify-content: center; box-shadow: 0 1px 3px rgba(60,40,20,.08); cursor: pointer">{svg("search",22,C["ink"])}</button>
</header>
<div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px">
{vcard("today","Today","5",C["green"])}
{vcard("inbox","Inbox","3",C["blue"])}
{vcard("upcoming","Upcoming","12",C["purple"])}
{vcard("focus","Focus","25m",C["coral"])}
</div>
<section style="display: flex; flex-direction: column; gap: 2px">
<h2 style="{label}">LISTS</h2>
{row("lists","Groceries","8",C["amber"])}
{row("note","Book notes","14",C["teal"])}
{row("ink","Sketchbook","6",C["coral"])}
{row("smart","High priority","4",C["pink"])}
</section>
<section style="display: flex; flex-direction: column">
<h2 style="{label}; margin-bottom: 4px">TODAY</h2>
{task(C["red"],"Send the draft to Priya","10:00 · Work")}
{task(C["blue"],"Water the plants","Home")}
{task(C["coral"],"Morning walk","Done at 7:40",True)}
</section>
<button aria-label="Add task" style="all: unset; position: absolute; right: 20px; bottom: 24px; width: 60px; height: 60px; border-radius: 22px; background: #E8603C; display: flex; align-items: center; justify-content: center; box-shadow: 0 8px 20px rgba(232,96,60,.35); cursor: pointer"><svg width="28" height="28" viewBox="0 0 24 24" aria-hidden="true"><path d="M12 5v14M5 12h14" fill="none" stroke="#fff" stroke-width="2.6" stroke-linecap="round"/></svg></button>
</div>
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"$preview":{{"width":390,"height":844}}}}'>
class Component extends DCLogic {{
renderVals() {{ return {{}}; }}
}}
</script>
</body>
</html>
'''
open(out,"w").write(html)
