import {createRequire} from "node:module"
import assert from "node:assert/strict"
const {chromium}=createRequire(import.meta.url)("playwright")
const url=new URL(process.argv[2])
assert.match(url.origin,/^http:\/\/127\.0\.0\.1:\d+$/)
const browser=await chromium.launch()
try {
 const page=await browser.newPage({viewport:{width:640,height:560}})
 const errors=[]
 page.on("pageerror",e=>errors.push(e.message))
 await page.route("**/*",r=>new URL(r.request().url()).origin===url.origin?r.continue():r.abort())
 await page.goto(url.href)
 const tree=()=>page.locator("body").ariaSnapshot()
 const expect=async re=>{
   for(let i=0;i<120;i++){if(re.test(await tree()))return;await page.waitForTimeout(100)}
   assert.match(await tree(),re)
 }
 const btn=name=>page.getByRole("button",{name,exact:typeof name==="string"}).first()
 const click=async name=>{
   const b=await btn(name).boundingBox({timeout:4500})
   await page.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:60})
 }
 await expect(/east \/ 0/)
 for (const [width,h] of [[640,128],[471,112],[264,112],[263,96],[640,128]]){
   await page.setViewportSize({width,height:560})
   await page.waitForTimeout(420)
   const b=await btn(/east \/ 0/).boundingBox({timeout:3000})
   assert.equal(b.height,h)
   assert.match(await tree(),/reads 1 stopped 0/)
 }
 await click(/east \/ 0/)
 await expect(/reads 1 stopped 0 https:\/\/b.example\/2/)
 await click("slow")
 await expect(/reads 2 stopped 0/)
 await click("west")
 await expect(/reads 3 stopped 1/)
 await expect(/west \/ 0/)
 await click("broken")
 await expect(/reads 4 stopped 1/)
 await expect(/button "b.example b.example b.example\/2"/)
 await click("east")
 await expect(/east \/ 0/)
 await page.mouse.move(222,355)
 await page.mouse.wheel(0,1500)
 await expect(/east \/ 1/)
 assert.deepEqual(errors,[])
 console.log("5 widths, 2 providers, 1 cancellation, 1 fallback and deferred second paragraph",await tree())
} finally {await browser.close()}
