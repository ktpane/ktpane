// Verify the compiled sample, including rejection and retry.
async page => {
  const {origin}=new URL(page.url())
  if(!/^http:\/\/127\.0\.0\.1:\d+$/.test(origin))throw Error("local site only")
  const tab=await page.context().newPage(),errors=[]
  tab.on("pageerror",e=>errors.push(e.message))
  await tab.route("**/*",r=>{
    const url=new URL(r.request().url())
    if(url.origin===origin || ["blob:","data:"].includes(url.protocol))return r.continue()
    errors.push(url.origin)
    return r.abort()
  })
  try {
    await tab.goto(origin+"/showcase/?component=PaneToggle&sample=2&embed=1")
    const click=async (name,role="button")=>{
      const el=tab.getByRole(role,{name,exact:true})
      const box=await el.boundingBox({timeout:16000})
      await tab.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:65})
      await tab.waitForTimeout(350)
    }
    await click("已订阅")
    await click("退回")
    await click("已订阅")
    await click("确认")
    await click("订阅")
    await click("确认")
    await tab.getByRole("button",{name:"已订阅",exact:true}).waitFor({timeout:5000})
    if(errors.length)throw Error(errors.join(","))
    return "toggle release, rollback and retry passed"
  } finally {await tab.close()}
}
