import sys; sys.path.insert(0,'gen')
from solid import *
cells=[]
for th in (LIGHT,DARK):
    row=''.join(f'<div style="display:flex;flex-direction:column;align-items:center;gap:6px;width:70px"><div style="display:flex;gap:6px">{sicon(n,28,th["idle"])}{sicon(n,28,th["coral"])}</div><span style="font:11px sans-serif;color:{th["muted"]}">{n}</span></div>' for n in S)
    gl=''.join([glyph("open",40,th["idle"],th["coral"],th["surf"]),glyph("open",40,th["idle"],th["coral"],th["surf"],th["crim"]),glyph("progress",40,th["idle"],th["coral"],th["surf"]),glyph("done",40,th["idle"],th["coral"],th["surf"]),glyph("done",40,th["idle"],th["coral"],th["surf"],done_style="sealed")])
    cells.append(f'<div style="background:{th["surf"]};padding:20px;display:flex;flex-wrap:wrap;gap:14px">{row}<div style="display:flex;gap:14px;align-items:center">{gl}<span style="font:600 16px sans-serif">{strike("Water the plants",th["coral"],th["muted"],3)}</span>{strata(120,th["idle"],th["muted"],th["coral"])}</div></div>')
apps=''.join(appicon(k,96)+appicon(k,40) for k in "abc")
open('prev_icons.html','w').write(f'<html><body style="margin:0;width:1200px">{"".join(cells)}<div style="padding:20px;display:flex;gap:20px;align-items:end;background:#ddd">{apps}</div></body></html>')
