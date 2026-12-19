import re,sys
src=open(sys.argv[1]).read()
helm=re.search(r'<helmet>(.*?)</helmet>',src,re.S).group(1)
body=re.search(r'</helmet>(.*?)</x-dc>',src,re.S).group(1)
vals=dict(a.split('=',1) for a in sys.argv[3:])
body=re.sub(r'\{\{\s*(\w+)\s*\}\}',lambda m: vals.get(m.group(1),'MISSING'),body)
open(sys.argv[2],'w').write(f'<html><head>{helm}</head><body>{body}</body></html>')
