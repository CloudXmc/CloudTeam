const fs = require('fs');
const path = require('path');
const {pathToFileURL} = require('url');
const {chromium} = require('C:/Users/VOS-User/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const {root} = require('./ReadCloudTeamMenuText');
(async () => {
  const output = path.resolve(root, '../../outputs');
  const browser = await chromium.launch({executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',headless:true});
  try {
    const page = await browser.newPage({viewport:{width:1560,height:1100},deviceScaleFactor:1});
    const errors=[];
    page.on('pageerror',e=>errors.push(e.message));
    await page.goto(pathToFileURL(path.join(output,'CloudTeam-Lore-Preview-0.12.6.html')).href);
    const tabs=page.locator('.tabs button');
    if(await tabs.count()!==25) throw Error('Expected 25 menus');
    let items=0;
    for(let i=0;i<25;i++) {
      await tabs.nth(i).click();
      const count=await page.locator('#items .card').count();
      if(!count) throw Error('Empty menu '+i);
      items+=count;
    }
    if(items!==151)throw Error('Expected 151 items, got '+items);
    await tabs.filter({hasText:'我的团队'}).click();
    await page.evaluate(()=>window.scrollTo(0,0));
    const gallery=await page.locator('.gallery').boundingBox();
    await page.screenshot({path:path.join(output,'CloudTeam-Lore-Preview-0.12.6.png'),clip:{x:0,y:0,width:1560,height:Math.ceil(gallery.y+gallery.height+25)}});
    const overflow=await page.evaluate(()=>document.documentElement.scrollWidth>window.innerWidth);
    if(overflow||errors.length)throw Error(JSON.stringify({overflow,errors}));
    const result={menus:25,items,consoleErrors:errors,horizontalOverflow:overflow,note:'HTML text preview, not a game screenshot'};
    fs.writeFileSync(path.join(root,'target/lore-preview-browser-0.12.6.json'),JSON.stringify(result,null,2));
    console.log(JSON.stringify(result));
  } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
