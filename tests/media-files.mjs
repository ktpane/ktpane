// Exercise the Wasm callback from a real file input as well as data-transfer events.
// Files are generated from supplied app assets, never from the user's pasteboard.
import {createRequire} from 'node:module';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
const {chromium}=createRequire(import.meta.url)('playwright');
const base=new URL(process.argv[2]);
assert.equal(base.hostname,'127.0.0.1');
base.search="?page=media";
const browser=await chromium.launch({channel:'chrome'});
try {
  const page=await browser.newPage({viewport:{width:960,height:720}});
  page.setDefaultTimeout(15000);
  const errors=[];
  page.on("pageerror", e=>errors.push(e.message));
  const button=name=>page.getByRole("button",{name,exact:true}).first();
  const tap=async name=>{
    const box=await button(name).boundingBox();
    await page.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:55});
    await page.waitForTimeout(350);
  };
  const get=name=>readFile(new URL('../templates/showcase/web-static/media/'+name,import.meta.url));
  await page.goto(base.href);
  await page.waitForFunction(()=>window.ktpaneReady);
  await button("选择文件").waitFor();
  const choosing=page.waitForEvent('filechooser');
  await tap("选择文件");
  const chooser=await choosing;
  const pair=await Promise.all([0,1].map(async n=>({name:"同名.jpg", mimeType:"image/jpeg",buffer:await get(n+".jpg")})));
  await chooser.setFiles([...pair,{name:"拒收.pdf",mimeType:"application/pdf",buffer:Buffer.from("%PDF")}]);
  await page.getByText("不支持此文件类型").first().waitFor();
  for(const {buffer} of pair) await page.getByText(buffer.length+" B").first().waitFor();
  assert.equal(await page.getByRole('button',{name:"同名.jpg",exact:true}).count(),2);
  await tap("移除 同名.jpg");
  assert.equal(await page.getByRole('button',{name:"同名.jpg",exact:true}).count(),1);
  await page.getByText(pair[1].buffer.length+" B").first().waitFor();
  const transfer=(kind,x,y)=>page.evaluate(async ({kind,x,y})=>{
    const data=new DataTransfer();
    data.items.add(new File([await (await fetch("media/2.jpg")).blob()],kind+".jpg",{type:"image/jpeg"}));
    const event=kind==="drop"?new DragEvent(kind,{clientX:x,clientY:y,dataTransfer:data,cancelable:true,bubbles:true}):
      new ClipboardEvent(kind,{clipboardData:data,cancelable:true,bubbles:true});
    return !document.body.dispatchEvent(event);
  },{kind,x,y});
  assert.equal(await transfer("drop",926,650),false);
  assert.equal(await transfer("drop",120,100),true);
  await button("drop.jpg").waitFor();
  await tap("同名.jpg");
  await page.getByRole('dialog').first().waitFor();
  await page.keyboard.press('Escape');
  await page.waitForTimeout(600);
  assert.equal(await transfer("paste",0,0),true);
  await button("paste.jpg").waitFor();
  await tap("移除 drop.jpg");
  await tap("移除 paste.jpg");
  await tap("移除 同名.jpg");
  assert.equal(await page.getByRole('button',{name:/^移除 /}).count(),0);
  assert.deepEqual(errors,[]);
  console.log({sameName:pair.map(f=>f.buffer.length),refused:1,drag:1,paste:1,removed:4,errors});
} finally {await browser.close()}
