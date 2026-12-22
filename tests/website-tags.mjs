// Verify the compiled sample, including draft retention.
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
    await tab.goto(origin+"/showcase/?component=PaneTagInput&sample=2&embed=1")
    const click=async (name,role="button")=>{
      const el=tab.getByRole(role,{name,exact:true})
      const box=await el.boundingBox({timeout:16000})
      await tab.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:65})
      await tab.waitForTimeout(350)
    }
    await click("输入标签","textbox")
    await tab.keyboard.insertText("南京，雨天")
    await tab.waitForTimeout(420)
    await tab.keyboard.press("Enter",{delay:65})
    await click("退回")
    await click("添加")
    await click("确认")
    await click("移除 南京，雨天")
    if(await tab.getByRole("button",{name:"移除 南京，雨天"}).count()||errors.length)throw Error("remove failed "+errors)
    return {roundtrip:true,errors}
  } finally {await tab.close()}
}
