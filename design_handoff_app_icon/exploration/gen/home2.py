import sys; sys.path.insert(0, sys.argv[1])
from bh import *
out = sys.argv[2]
def vcard(n,label,val,c):
    return f'''<a href="#" style="text-decoration: none; background: #FFFFFF; border-radius: 22px; padding: 14px 16px; display: flex; flex-direction: column; gap: 10px; box-shadow: 0 1px 2px rgba(60,40,20,.05), 0 6px 16px rgba(60,40,20,.05)">
<div style="display: flex; justify-content: space-between; align-items: center"><div style="width: 42px; height: 42px; border-radius: 14px; background: {c}1F; display: flex; align-items: center; justify-content: center">{ic(n,26,c)}</div><span style="font-size: 22px; font-weight: 900; color: #2B2724">{val}</span></div>
<span style="font-size: 15px; font-weight: 700; color: #2B2724">{label}</span></a>'''
def task(g, title, meta, metacol="#6E665F", last=False):
    bd = "" if last else "border-bottom: 1px solid #F1ECE6;"
    return f'''<div style="display: flex; align-items: center; gap: 4px; padding: 4px 0; {bd}">
<button aria-label="Complete task" style="all: unset; width: 44px; height: 44px; display: flex; align-items: center; justify-content: center; flex: none; cursor: pointer">{g}</button>
<div style="flex: 1; display: flex; flex-direction: column; gap: 1px; padding: 6px 0"><span style="font-size: 15px; font-weight: 600; color: #2B2724">{title}</span><span style="font-size: 12.5px; font-weight: 600; color: {metacol}">{meta}</span></div></div>'''
def row(n,label,val,c):
    return f'''<a href="#" style="text-decoration: none; display: flex; align-items: center; gap: 12px; padding: 8px 4px">
<div style="width: 36px; height: 36px; border-radius: 12px; background: {c}1F; display: flex; align-items: center; justify-content: center">{ic(n,22,c)}</div>
<span style="flex: 1; font-size: 15.5px; font-weight: 700; color: #2B2724">{label}</span><span style="font-size: 14px; font-weight: 700; color: #6E665F">{val}</span></a>'''
label = 'font-size: 13px; font-weight: 800; letter-spacing: .08em; color: #6E665F; margin: 0'
done = f'<span style="font-size: 15px; font-weight: 600">{strike("Water the plants")}</span>'
html = f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Yantra Home, bhupura softened</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Nunito:wght@400;600;700;800;900&amp;display=swap">
<style>
body{{margin:0}}
a{{color:#D85A30}}a:hover{{color:#A8401E}}
{STYLE}
</style>
</helmet>
<div style="position: relative; width: 390px; height: 844px; box-sizing: border-box; padding: 28px 20px 24px; background: #FBF9F6; font-family: Nunito, system-ui, sans-serif; display: flex; flex-direction: column; gap: 18px; overflow: hidden">
<header style="display: flex; justify-content: space-between; align-items: center">
<div><div style="font-size: 14px; font-weight: 700; color: #6E665F">Thursday, 17 December</div><h1 style="margin: 2px 0 0; font-size: 30px; font-weight: 900; color: #2B2724; letter-spacing: -0.02em">Good morning</h1></div>
<button aria-label="Search" style="all: unset; width: 44px; height: 44px; border-radius: 15px; background: #FFFFFF; display: flex; align-items: center; justify-content: center; box-shadow: 0 1px 3px rgba(60,40,20,.08); cursor: pointer">{ic("search",22,INK)}</button>
</header>
<div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px">
{vcard("today","Today","5","#3B7CF0")}
{vcard("inbox","Inbox","3","#6A5AE0")}
{vcard("upcoming","Upcoming","12","#13979C")}
{vcard("focus","Focus","2",CORAL)}
</div>
<section style="display: flex; flex-direction: column; gap: 6px">
<h2 style="{label}">TODAY</h2>
<div style="background: #FFFFFF; border-radius: 22px; padding: 4px 14px 4px 6px; box-shadow: 0 1px 2px rgba(60,40,20,.05), 0 6px 16px rgba(60,40,20,.05)">
{task(glyph("open",26,CRIMSON),"Renew passport","High · due Friday",CRIMSON)}
{task(glyph("progress",26),"Draft chapter three","In progress · 2 sessions",CORAL)}
{task(glyph("open",26),"Call the plumber","4:00 pm")}
<div style="display: flex; align-items: center; gap: 4px; padding: 4px 0">
<button aria-label="Undo completion" style="all: unset; width: 44px; height: 44px; display: flex; align-items: center; justify-content: center; flex: none; cursor: pointer">{glyph("done",26)}</button>
<div style="flex: 1; display: flex; flex-direction: column; gap: 1px; padding: 6px 0">{done}<span style="font-size: 12.5px; font-weight: 600; color: #6E665F">Done · 7:40</span></div></div>
</div>
</section>
<section style="display: flex; flex-direction: column; gap: 2px">
<h2 style="{label}">LISTS</h2>
{row("lists","Book notes","14","#5E6E82")}
{row("smart","Due this week","6","#D9447F")}
</section>
<button aria-label="Add task" style="all: unset; position: absolute; right: 20px; bottom: 24px; width: 60px; height: 60px; border-radius: 22px; background: {CORAL}; display: flex; align-items: center; justify-content: center; box-shadow: 0 8px 20px rgba(216,90,48,.35); cursor: pointer"><svg width="28" height="28" viewBox="0 0 28 28" aria-hidden="true"><path d="M14 6v16M6 14h16" fill="none" stroke="#fff" stroke-width="2.8" stroke-linecap="round"/></svg></button>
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
