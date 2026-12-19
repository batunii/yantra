const {chromium}=require('playwright');
(async()=>{const b=await chromium.launch();const [,, w,h, ...fs]=process.argv;
for(const f of fs){const p=await b.newPage({viewport:{width:+w,height:+h}});await p.goto('file://'+process.cwd()+'/prev_'+f+'.html');await p.waitForTimeout(800);await p.screenshot({path:'shot_'+f+'.png',fullPage:true});await p.close()}
await b.close()})()
