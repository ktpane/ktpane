import {createRequire} from "node:module"
import assert from "node:assert/strict"
const {chromium}=createRequire(import.meta.url)("playwright")
const url=new URL(process.argv[2])
assert.match(url.origin,/^http:\/\/127\.0\.0\.1:\d+$/)
const browser=await chromium.launch()
try{
  const page=await browser.newPage({viewport:{width:370,height:560}})
  const errors=[]
  page.on("pageerror",error=>errors.push(error.message))
  await page.route("**/*",r=>new URL(r.request().url()).origin===url.origin?r.continue():r.abort())
  await page.goto(url.href)
  const tree=()=>page.locator("body").ariaSnapshot()
  const click=async (name,role="button")=>{
    const el=page.getByRole(role,{name,exact:true})
    const b=await el.boundingBox({timeout:8000})
    await page.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:65})
    await page.waitForTimeout(300)
  }
  const pause=()=>page.waitForTimeout(360)
  const enter=async()=>{await page.keyboard.press("Enter",{delay:60});await pause()}
  const fill=async (text,label="Phrase")=>{
    await click(label,"textbox")
    await page.keyboard.press("ControlOrMeta+a")
    await page.keyboard.insertText(text)
    await pause()
  }
  const disabled=()=>page.getByRole("button",{name:"Add",exact:true}).isDisabled()
  await page.getByRole("textbox",{name:"Phrase"}).waitFor({timeout:18000})
  await fill(" RAIN ")
  assert.ok(await disabled())
  await enter()
  assert.match(await tree(),/requests 0/)
  await fill("a".repeat(32))
  assert.ok(await disabled())
  await fill(" 台北，雨天 ")
  // Simulate the browser composition flag arriving one frame before CMP.
  const composition=type=>page.evaluate(type=>{
    document.body.dispatchEvent(new CompositionEvent(type,{bubbles:true,composed:true}))
    return window.ktpaneInput.composing
  },type)
  assert.equal(await composition("compositionstart"),true)
  await enter()
  assert.match(await tree(),/Saved 1 . requests 0/)
  assert.equal(await composition("compositionend"),false)
  await fill(" 台北，雨天 ")
  await enter()
  assert.match(await tree(),/Saved 1 . requests 1/)
  await click("Add","progressbar")
  await click("Reject")
  assert.equal(await disabled(),false) // retry without typing and check the exact accepted value below
  await click("Add")
  await click("Accept")
  assert.match(await tree(),/Saved 2 . requests 2/)
  await click("Phrase","textbox")
  await page.keyboard.press("Backspace")
  await pause()
  assert.match(await tree(),/Drop 台北，雨天/)
  await click("Drop 台北，雨天")
  assert.match(await tree(),/Saved 1 . requests 2/)
  await fill("Cat,Dog,cat","Batch")
  assert.match(await tree(),/Batch size 2/)
  assert.deepEqual(errors,[])
  console.log(await tree())
}finally{await browser.close()}
