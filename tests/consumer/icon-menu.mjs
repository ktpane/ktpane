import {createRequire} from "node:module"
import assert from "node:assert/strict"
const {chromium}=createRequire(import.meta.url)("playwright")
const url=new URL(process.argv[2])
assert.match(url.origin,/^http:\/\/127\.0\.0\.1:\d+$/)
const browser=await chromium.launch()
try{
  const page=await browser.newPage({viewport:{width:360,height:380}})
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
  const press=async key=>{
    await page.keyboard.press(key,{delay:50})
    await page.waitForTimeout(320)
  }
  await page.getByRole("button",{name:"Actions"}).waitFor({timeout:15000})
  await click("Focus")
  await press("ArrowDown")
  assert.match(await tree(),/Skip.*disabled/)
  await press("ArrowDown")
  await press("Enter")
  assert.match(await tree(),/History 2/)
  await press("ArrowUp")
  await press("Escape")
  assert.doesNotMatch(await tree(),/Skip/)
  await press("Enter")
  await press("Enter")
  assert.match(await tree(),/History 2 0/)
  await click("Actions")
  await click("Skip")
  assert.match(await tree(),/Save/)
  await click("Read")
  await click("Lock","switch")
  await click("Actions")
  assert.doesNotMatch(await tree(),/Skip/)
  await click("Other")
  await click("Stop")
  assert.match(await tree(),/History 2 0 0 text1/)
  assert.deepEqual(errors,[])
  console.log(await tree())
}finally{await browser.close()}
