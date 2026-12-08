const fs=require('fs'),path=require('path');
const root=path.resolve(__dirname,'../CloudTeam');
function unquote(s){s=s.trim();return s.startsWith("'")?s.slice(1,-1).replaceAll("''","'"):s;}
function read(file){
 const raw=fs.readFileSync(file,'utf8');
 const start=raw.indexOf('\nitems:');
 const section=raw.slice(start+7)+'\n  __end:\n';
 const items={};
 for(const m of section.matchAll(/^  ([\w-]+):\r?\n([\s\S]*?)(?=^  [\w-]+:\r?$)/gm)){
  const block=m[2];
  items[m[1]]={
   name:unquote(block.match(/^    name: (.*)/m)?.[1]||''),
   material:block.match(/^    material: (.*)/m)?.[1]?.trim(),
   action:block.match(/^    action: (.*)/m)?.[1]?.trim()||'NONE',
   slots:JSON.parse(block.match(/^    slots: (.*)/m)?.[1]||'['+(block.match(/^    slot: (\d+)/m)?.[1]||'0')+']'),
   lore:block.match(/^    lore: \[(.*)\]/m)
    ? [...block.match(/^    lore: \[(.*)\]/m)[1].matchAll(/'((?:[^']|'')*)'/g)].map(l=>l[1].replaceAll("''","'"))
    : [...block.matchAll(/^      - (.*)/gm)].map(l=>unquote(l[1]))
  };
 }
 return {title:unquote(raw.match(/^title: (.*)/m)?.[1]||''),size:Number(raw.match(/^size: (\d+)/m)?.[1]),items,raw};
}
module.exports={read,root};
if(require.main===module){
 const directory=path.join(root,'src/main/resources/menus');
 for(const name of fs.readdirSync(directory)){
  const menu=read(path.join(directory,name));
  console.log('\n'+name);
  for(const [key,item]of Object.entries(menu.items))console.log(key+' ['+item.action+'] '+item.lore.join(' | '));
 }
}
