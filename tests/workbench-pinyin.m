// Linked only into disposable macOS workbench tests. Never post system-wide events.
// The system input manager receives AppKit key events in our own key window.
#import <Cocoa/Cocoa.h>
#import <Carbon/Carbon.h>
#import <WebKit/WebKit.h>

static WKWebView *web;
static NSString *original;
static void mainSync(dispatch_block_t block) {
    dispatch_sync(dispatch_get_main_queue(), block);
}
static void waitMS(int ms) { [NSThread sleepForTimeInterval:ms * .001]; }
static void finish(int status) {
    mainSync(^{
        if (original && web.window.isKeyWindow)
            web.inputContext.selectedKeyboardInputSource = original;
        [web.window orderOut:nil];
    });
    fflush(stdout);
    exit(status);
}
static NSString *js(NSString *script) {
    __block NSString *reply = nil;
    dispatch_semaphore_t sem = dispatch_semaphore_create(0);
    mainSync(^{
        [web evaluateJavaScript:script completionHandler:^(id obj, NSError *error) {
            reply = error.localizedDescription ?: [obj description] ?: @"";
            dispatch_semaphore_signal(sem);
        }];
    });
    if (dispatch_semaphore_wait(sem, dispatch_time(DISPATCH_TIME_NOW, 4*NSEC_PER_SEC))) finish(2);
    return reply;
}
static void hit(NSString *label) {
    NSString *finder = [NSString stringWithFormat:
        @"(()=>{const all=r=>[...r.querySelectorAll('*')].flatMap(e=>e.shadowRoot?[e,...all(e.shadowRoot)]:[e]);"
        "const e=all(document).find(e=>e.getAttribute('aria-label')?.includes('%@')&&e.getBoundingClientRect().height);"
        "if(!e)return '';const b=e.getBoundingClientRect();return (b.x+b.width/2)+','+(b.y+b.height/2)})()", label];
    NSArray *xy = nil;
    for (int n=0;n<35;n++) {
        xy=[js(finder) componentsSeparatedByString:@","];
        if (xy.count==2) break;
        waitMS(100);
    }
    if (xy.count!=2) {
        NSLog(@"Missing %@. Controls %@", label, js(@"(()=>{const all=r=>[...r.querySelectorAll('*')].flatMap(e=>e.shadowRoot?[e,...all(e.shadowRoot)]:[e]);return JSON.stringify(all(document).filter(e=>e.hasAttribute('role')).map(e=>[e.role,e.ariaLabel,e.textContent.slice(0,22)]).slice(-24))})()"));
        finish(3);
    }
    for(int i=0;i<2;i++){
        NSString *s=[NSString stringWithFormat:
            @"(()=>{let e=document.querySelector('compose-component')?.firstElementChild?.shadowRoot?.querySelector('canvas');"
            "if(!e) return 'no canvas';e.focus(); const down=%d; const init={bubbles:true,cancelable:true,composed:true,"
            "view:window,clientX:%@,clientY:%@,pointerType:'mouse',isPrimary:true,pointerId:1,button:0,buttons:down,detail:1};"
            "const kind=down?'down':'up';"
            "e.dispatchEvent(new PointerEvent('pointer'+kind,init));e.dispatchEvent(new MouseEvent('mouse'+kind,init));"
            "return e.getBoundingClientRect().height})()", !i, xy[0], xy[1]];
        js(s);
        waitMS(i?500:80);
    }
}
static void key(unsigned short code, NSEventModifierFlags flags) {
    __block BOOL active;
    mainSync(^{
        active = NSApp.active && web.window.keyWindow;
        if (!active) return;
        for (int i=0;i<2;i++) {
            CGEventRef e=CGEventCreateKeyboardEvent(NULL,code,!i);
            CGEventSetFlags(e, (CGEventFlags)flags);
            NSEvent *event=[NSEvent eventWithCGEvent:e];
            [NSApp sendEvent:event];
            CFRelease(e);
        }
    });
    if (!active) { fprintf(stderr, "Lost foreground\n"); finish(4); }
}
// On this macOS version the input method presents a separate panel owned
// by the host. Inspect only this process's visible elevated windows.
static NSArray *panels(void) {
    NSArray *list = CFBridgingRelease(CGWindowListCopyWindowInfo(kCGWindowListOptionOnScreenOnly,kCGNullWindowID));
    NSMutableArray *results=[NSMutableArray array];
    for (NSDictionary *w in list) {
        if ([w[@"kCGWindowOwnerPID"] intValue]!=getpid() || [w[@"kCGWindowLayer"] intValue]<=0) continue;
        NSDictionary *b=w[@"kCGWindowBounds"];
        if ([b[@"Width"] intValue]<100 || [b[@"Height"] intValue]<16) continue;
        [results addObject:@[b[@"X"],b[@"Y"],b[@"Width"],b[@"Height"]]];
    }
    return results;
}
static NSArray *state(void) {
    NSString *s=js(@"(()=>{let a=document.activeElement;while(a.shadowRoot?.activeElement)a=a.shadowRoot.activeElement;"
                   "const b=a.getBoundingClientRect();return JSON.stringify([a.className,a.textContent,"
                   "!!window.ktpaneInput.composing,b.x,b.y,b.height,innerHeight])})()");
    return [NSJSONSerialization JSONObjectWithData:[s dataUsingEncoding:NSUTF8StringEncoding] options:0 error:nil];
}
static NSArray *expect(NSString *text, BOOL marked) {
    NSArray *a=nil;
    for (int i=0;i<40;i++) {
        waitMS(22);
        a=state();
        if ([a[0] isEqual:@"compose-backing-field"] && [a[2] boolValue]==marked &&
            [[a[1] stringByReplacingOccurrencesOfString:@" " withString:@""] isEqual:text]) return a;
    }
    NSLog(@"Expected %@ marked=%d, got %@. Events %@",text,marked,a,js(@"JSON.stringify([window.imeEvents,window.order])"));
    finish(5);
    return nil;
}
static void sample(int round, int step) {
    waitMS(115);
    NSArray *a=state(), *now=panels();
    for(int n=0;n<18 && now.count==0;n++){ waitMS(30); now=panels(); }
    if (now.count!=1 || ![a[2] boolValue]) { NSLog(@"Unexpected candidate panels %@",now); finish(6); }
    NSArray *p=now.firstObject;
    __block NSRect screen;
    __block CGFloat top;
    mainSync(^{
        screen=[web.window convertRectToScreen:[web convertRect:web.bounds toView:nil]];
        top=NSMaxY([NSScreen.screens.firstObject frame])-NSMinY(screen)-[a[6] doubleValue];
    });
    double x=NSMinX(screen)+[a[3] doubleValue], y=top+[a[4] doubleValue];
    double gap=MAX(y-[p[1] doubleValue]-[p[3] doubleValue], [p[1] doubleValue]-y-[a[5] doubleValue]);
    printf("panel %d %d caret %.2f %.2f %.2f window %.0f %.0f %.0f %.0f gap %.2f\n",
           round, step,x,y,[a[5] doubleValue],[p[0] doubleValue],[p[1] doubleValue],
           [p[2] doubleValue],[p[3] doubleValue],gap);
    fflush(stdout);
    if (gap < -2 || gap>22 || fabs(x-[p[0] doubleValue])>80) finish(7);
}
static void run(void) {
    for (int i=0;i<200 && ![js(@"!!window.ktpaneReady") isEqual:@"1"];i++) waitMS(100);
    waitMS(800);
    BOOL feed=[js(@"!!window.ktpaneFeed") isEqual:@"1"];
    mainSync(^{
        [NSApp activateIgnoringOtherApps:YES];
        [web.window makeKeyAndOrderFront:nil];
        [web.window makeFirstResponder:web];
    });
    waitMS(450);
    hit(feed?@"回复动态 -1000002":@"发消息或创建任务");
    js(@"window.imeEvents=[];window.order=[];for(const t of ['compositionstart','compositionupdate','compositionend'])"
       "document.addEventListener(t,e=>{imeEvents.push([t,e.data]);order.push(t)},true);"
       "document.addEventListener('keydown',e=>order.push(e.key),true);true");
    expect(@"",NO);
    NSString *pinyin=@"com.apple.inputmethod.SCIM.ITABC";
    mainSync(^{
        original=web.inputContext.selectedKeyboardInputSource;
        if (original && ![original isEqual:pinyin]) web.inputContext.selectedKeyboardInputSource=pinyin;
    });
    waitMS(330);
    __block NSString *source;
    mainSync(^{source=web.inputContext.selectedKeyboardInputSource;});
    if (![source isEqual:pinyin]) { NSLog(@"Enable Simplified Pinyin before testing"); finish(8); }
    printf("macOS source %s\n",source.UTF8String);
    unsigned short codes[]={kVK_ANSI_N,kVK_ANSI_I,kVK_ANSI_H,kVK_Delete,kVK_ANSI_H,kVK_ANSI_A,kVK_ANSI_O};
    NSArray *parts=@[@"n",@"ni",@"nih",@"ni",@"nih",@"niha",@"nihao"];
    int rounds=atoi(getenv("PROBE_ROUNDS"));
    int interval=atoi(getenv("PROBE_INTERVAL"));
    printf("Return to N interval %d ms\n",interval);
    for (int n=0;n<rounds;n++) @autoreleasepool {
        if (n>0) {
            key(kVK_ANSI_A,NSEventModifierFlagCommand); waitMS(85);
            key(kVK_Delete,0); expect(@"",NO);
        }
        if (n%10==0) {
            mainSync(^{
                NSRect bounds=web.window.screen.visibleFrame, rect=web.window.frame;
                double ratio=(n/10)%3 * .25 + .25;
                [web.window setFrameOrigin:NSMakePoint(NSMinX(bounds)+(bounds.size.width-rect.size.width)*ratio,
                    NSMinY(bounds)+(bounds.size.height-rect.size.height)*(1-ratio))];
            });
            waitMS(200);
        }
        js(@"order.length=imeEvents.length=0");
        if (panels().count) { NSLog(@"Unexpected floating window before input"); finish(9); }
        key(kVK_ANSI_1,0); expect(@"1",NO); waitMS(80);
        key(kVK_Return,feed?0:NSEventModifierFlagShift);
        if (interval) waitMS(interval);
        for (int j=0;j<7;j++) {
            key(codes[j],0);
            expect([@"1\n" stringByAppendingString:parts[j]], YES);
            if (j==0 || j==6) sample(n+1,j+1);
        }
        key(kVK_Space,0);
        expect(@"1\n你好",NO);
        waitMS(125);
        for(int i=0;i<12 && panels().count;i++) waitMS(30);
        NSArray *a=state();
        if (panels().count || ![a[1] isEqual:@"1\n你好"] || [a[2] boolValue] ||
            ![js(@"imeEvents.filter(([t])=>t==='compositionstart').length===1 && "
                "imeEvents.filter(([t])=>t==='compositionend').length===1 && imeEvents.at(-1)[1]==='你好'") isEqual:@"1"]) {
            NSLog(@"Commit check failed %@ %@ %@",a,panels(),js(@"JSON.stringify(imeEvents)")); finish(10);
        }
        printf("committed %d %s\n",n+1,js(@"JSON.stringify(imeEvents)").UTF8String);
        fflush(stdout);
    }
    // Use the same read-only host routes as the workbench. Confirm no
    // replies or messages were submitted while confirming the IME.
    js(feed ? @"void window.__TAURI__.core.invoke('feed_relay',{payload:JSON.stringify({action:'read'})})"
              ".then(v=>window.probeCount=JSON.parse(v).rows.length)"
            : @"void window.__TAURI__.core.invoke('studio_inbox').then(v=>window.probeCount=v.length)");
    NSString *expected=feed ? @"3" : @"0";
    for (int i=0;i<40;i++) {
        if ([js(@"String(window.probeCount)") isEqual:expected]) {
            printf("host records %s\n",expected.UTF8String);
            finish(0);
        }
        waitMS(100);
    }
    fprintf(stderr,"Missing or changed host record count\n");
    finish(11);
}
void probe(void *ptr) {
    web=(__bridge WKWebView *)ptr;
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED,0), ^{ @autoreleasepool { run(); } });
}
