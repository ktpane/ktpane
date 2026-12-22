// Verify the compiled sample, including its transient progress state.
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
    await tab.goto(origin+"/showcase/?component=PaneIconButton&sample=2&embed=1")
    for (const name of ["收藏","取消收藏"]) {
      const button=tab.getByRole("button",{name,exact:true})
      await button.waitFor({timeout:18000})
      await tab.waitForTimeout(280)
      const b=await button.boundingBox()
      await tab.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:60})
      await tab.getByRole("progressbar",{name,exact:true}).waitFor({timeout:2000})
      await tab.getByRole("button",{name:name==="收藏"?"取消收藏":"收藏",exact:true}).waitFor({timeout:4000})
    }
    if(errors.length)throw Error(errors.join(", "))
    return {roundtrip:true,errors}
  } finally {await tab.close()}
}
