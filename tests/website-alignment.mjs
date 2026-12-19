// Run from /blocks/. Inspect painted pixels, independent of the semantics bounds of each icon.
async page => {
  const {origin}=new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local site only");
  const results=[], errors=[];
  for (const dpr of [1,1.25,1.5,2]) {
    const ctx=await page.context().browser().newContext({deviceScaleFactor:dpr,viewport:{width:440,height:400}});
    try {
      const tab=await ctx.newPage();
      for(const component of ["PaneChip","PaneRadioGroup"]) {
        const radio=component==="PaneRadioGroup";
        await tab.goto(origin+"/showcase/?embed=1&theme=light&component="+component);
        await tab.waitForFunction(()=>window.ktpaneReady && window.ktpanePreviewHeight>0);
        await tab.waitForTimeout(320);
        const target=tab.getByRole(radio?"radio":"button",{name:radio?"大号":"移除文档",exact:true});
        if(radio) {
          const b=await target.boundingBox();
          await tab.mouse.click(b.x+b.width/2,b.y+b.height/2);
          await tab.mouse.move(0,0);
          await tab.waitForTimeout(350);
        }
        const box=await target.boundingBox();
        const png=await tab.screenshot({scale:"device"});
        const data=await tab.evaluate(async({src,box,dpr,radio})=>{
          const image=new Image();
          image.src="data:image/png;base64,"+src;
          await image.decode();
          const canvas=document.createElement("canvas");
          canvas.width=image.naturalWidth;
          canvas.height=image.naturalHeight;
          const g=canvas.getContext("2d",{willReadFrequently:true});
          g.drawImage(image,0,0);
          const input=g.getImageData(0,0,canvas.width,canvas.height).data;
          const cx=(box.x+(radio?16:box.width/2))*dpr,cy=(box.y+box.height/2)*dpr;
          const xx=Math.floor(cx),yy=Math.floor(cy);
          const dots=[],ring=[];
          for(let y=yy-Math.ceil(dpr*9);y<=yy+Math.ceil(dpr*9);y++)
            for(let x=xx-Math.ceil(dpr*9);x<=xx+Math.ceil(dpr*9);x++){
              const p=(y*canvas.width+x)*4;
              const weight=Math.max(0, 252-input[p]);
              if(weight<8) continue;
              const dist=Math.hypot(x+.5-cx,y+.5-cy)/dpr;
              if(radio&&dist>6&&dist<9)ring.push([x+.5,y+.5,weight]);
              else if (dist<=(radio?6:8))dots.push([x+.5,y+.5,weight]);
            }
          function mean(list,axis) {
            return list.reduce((v,t)=>v+t[axis]*t[2],0)/list.reduce((v,t)=>v+t[2],0);
          }
          const dx=mean(dots,0)-(radio?mean(ring,0):cx);
          const dy=mean(dots,1)-(radio?mean(ring,1):cy);
          return {dx:+dx.toFixed(3),dy:+dy.toFixed(3),ink:dots.length,ring:ring.length};
        },{src:png.toString("base64"),box,dpr,radio});
        const record={component,dpr,...data};
        results.push(record);
        if (!Number.isFinite(data.dx+data.dy) || data.ink<10 || (radio&&data.ring<20) ||
            Math.max(Math.abs(data.dx),Math.abs(data.dy))>.26) errors.push(record);
      }
    } finally { await ctx.close(); }
  }
  if (errors.length) throw Error(JSON.stringify({errors,results}));
  return results;
}
