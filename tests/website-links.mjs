// Run from the local website using Playwright. No external requests allowed.
async page => {
  const {origin}=new URL(page.url())
  if(!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin))throw Error("Local site required")
  const tab=await page.context().newPage(),errors=[],images=[]
  try {
    tab.on("pageerror",e=>errors.push(e.message))
    await tab.route("**/*",r=>{
      const url=new URL(r.request().url())
      if(url.origin===origin || ["blob:","data:"].includes(url.protocol))return r.continue()
      errors.push(url.origin)
      return r.abort()
    })
    tab.on("response",r=>{if(r.url()===origin+"/showcase/media/0.jpg" && r.ok())images.push(r.url())})
    await tab.setViewportSize({width:600,height:440})
    await tab.goto(origin+"/showcase/?component=PaneRichText&sample=2&embed=1")
    const card=tab.getByRole("button",{name:/山谷的清晨/})
    const click=async item=>{
      const b=await item.boundingBox({timeout:12000})
      await tab.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:60})
    }
    await card.waitFor({timeout:25000})
    await tab.waitForTimeout(700)
    await click(card)
    const expect=async re=>{
      for(let i=0;i<60;i++){
        if(re.test(await tab.locator("body").ariaSnapshot()))return
        await tab.waitForTimeout(110)
      }
      throw Error(await tab.locator("body").ariaSnapshot())
    }
    await expect(/text: "?https:\/\/example.org\/b/)
    await click(tab.getByRole("switch",{name:"无摘要"}))
    await expect(/button .*example.org example.org example.org\/b/)
    if(!images.length || errors.length)throw Error(JSON.stringify({images,errors}))
    return {images,errors}
  }finally{await tab.close()}
}
