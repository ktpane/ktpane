# 显示头像、作者入口与本机资料

2026-12-21 · [J19](01-jumble.md#J19) / [J29](01-jumble.md#J29) · [D23](04-matrix.md#D23) / [D35](04-matrix.md#D35) · [W13](06-tickets.md#W13) / [W18](06-tickets.md#W18)。只记录这一组操作。提及候选另涉及 D08、W12。

## 复验路径

1. 从「本机中继」打开第一条讨论。两个「小满」分别是 `@xiaoman` 和 `@mika`。悬停、移出，再点姓名，核对账号、简介和头像。空白安装的本机身份没有预设的远程头像，下面的测试会写入两份不同的签名资料。
2. 「工作台设置 → 外观 · 显示头像 → 隐藏」。检查作者名左边的圆形和间距都消失。刷新、重开，不能因收到新资料而恢复。正文图片的加载设置独立。
3. 隐藏时点第一个姓名，点资料大图，按 Esc 退回资料，再返回讨论。打开第二个作者，按 Esc、Enter，仍应打开第二位。同名、顺序和缓存都不能决定身份。
4. 「中继与身份 → 编辑本机资料」。填入下方地址和简介，先检查未提交时没有请求，保存后从中继读回。清空地址恢复按身份生成的头像。只在四个本机测试中继发布资料。加载图片会访问相应图片站点。
5. 切换访客，侧栏应显示选择签名身份的入口。切回原账号，恢复「显示」。访客不能编辑上一位作者的资料。

```text
https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/src/screenshots/avatars/nia.png
```

## 原版预期和可推翻条件

以 [Jumble 26.11.2，55c7d267](https://github.com/CodyTseng/jumble/tree/55c7d26753fc2b0e5940cc462358016179b557e1) 为基线。

- [外观页](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/AppearanceSettingsPage/index.tsx#L104)以两张卡选择显示或隐藏。[存储](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/local-storage.service.ts#L364)的 `profilePictureAutoLoadPolicy` 默认 `always`，旧值 `wifi-only` 迁移至 `never`。[策略提供方](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/ContentPolicyProvider.tsx#L81)独立判断正文和头像。如果隐藏后正文图消失或新作者仍占头像位置，预期即被推翻。
- [帖子](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Note/index.tsx#L65)和 [UserAvatar](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/UserAvatar/index.tsx#L35)分别决定入口和内容。加载中有骨架，无图时按公钥生成图形。可悬停设备显示资料卡。隐藏头像不代表停止[读取作者资料](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/client.service.ts#L1176)。
- [资料页大图](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Profile/AvatarWithLightbox.tsx#L30)明确忽略自动加载偏好。另查了 `Sidebar/AccountButton.tsx` 和 `PostEditor/PostAccountSelector.tsx` 当前账号分支。原版访客只能验证登录入口，未用个人账号实测这两个例外。

## 原版操作与改动前差距

macOS 27.2.1 arm64，默认缩放。隔离英文访客的 Electron 窗口多次出现旧帧和无可操作窗口，未把它计为通过。本次用安装包 `app.asar` 中原有的 `dist`，解包时按文件校验，在本机静态服务用浏览器打开原渲染页面。中文访客，1280 × 720。该对照覆盖渲染器和真实回环中继，未验证 Electron 专有行为。

通过搜索直达两条不同端口的只读中继。两组分别生成三个新公钥，各三条签名动态和三份资料。A、B 都叫「小满」，分别使用原版样图 `ren.png`、`aya.png` 与可区分的简介。A 的正文另含 `theo.png`。C 没有图片，正文提及 A、B。第二组图片地址增加 `?avatar-read=2`。协议日志显示两组均收到三条动态后继续读取三份资料。不能用这份日志统计图片 HTTP 请求。

旧 Fieldnotes 快照 `c702eb4e` 在 1024 × 820 的暗色桌面窗口中，头像由 `FeedArt.Portrait` 绘制。没有头像开关、签名资料读取和同等的姓名入口。第一个缺口在设置和资料来源。对照版 `6c965c98` 使用中文、暗色、100% 缩放、1024 × 820，作者 A、B 位于同一主题的两条回复，正文图另发一帖。采用本机已知账号映射，未复制任意公钥发现流程。

| 操作 | 原版实际观察 | Fieldnotes 实际结果与反例 |
| --- | --- | --- |
| P01 默认显示及悬停 | 两张 1254 像素源图显示为 40 × 40，C 为生成的 SVG。A 悬停出现 48 像素头像和专属简介 | 量取两个回复头像的非灰色像素。A 的悬浮卡显示正确简介，移出关闭。回复头像 36 dp，预览 48 dp。无资料的离线样例保留原有插画 |
| P02 隐藏后刷新，换一组新地址 | 姓名横坐标从 381 到 333，正文图仍为 360 × 360。重载后第二组未出现行内头像，两个提及仍可读 | 按钮宽从 105 到 61，收回 36 + 8。换资料及重载后图片请求均为 0，选中讨论不变。另发正文图收到四个确认，图可加载 |
| P03 同名作者、放大、返回 | 依次访问 A 和 B 得到不同资料。外框 96，图 88。A 可放大至 688 × 688，Esc 只关大图 | 隐藏时访问 A 只读 A，放大与退出分层。B 的简介和图单独核对，Esc 返回后 Enter 再次打开 B。未授权来源不请求且无放大入口 |
| P04 恢复显示 | 三个行内头像恢复，姓名回到 381 | 两个作者入口恢复宽度。另查 400 × 420、679 / 680、919 / 920、1024 × 820 和减少动效，断点两侧单、双栏断言通过。未对所有浮动控件做像素验收 |
| P05 编辑与换号 | 原版访客仅见登录入口，编辑未测 | 非法来源、空格地址被拦截。填写时零预取，保存后从中继读回简介和图。三份资料未增加动态或未读数。访客期间替换前一个账号的头像不请求，切回才读取 |

## 边界与回归

- **KtPane UI**　[公开 API](../ui.md) 提供 `PaneResourceAvatar` 的中心裁剪、按身份回退、加载与释放，`PaneHoverCard` 支持自定义触发器，`PaneAvatarGroup` 和 `PaneComposer` 接受头像内容。设置使用 `PaneChoiceCards`，查看原图使用 `PaneImageViewer`。来源权限仍在资源层核对。独立 [Avatars.kt](../../tests/consumer/Avatars.kt) 只依赖模板。两来源均有 ID 7，拒绝已缓存图片、破损字节、隐藏和切换来源均有单独断言，两次慢请求取消。提及隐藏时姓名左缘从 41 到 9。全选 `@林` 再键入 `@` 曾被旧实体吞掉，修复后可改选第二来源再追加第一来源。同文纯文本覆盖和部分实体替换的跨 WebView 一致性未验。
- **应用和宿主**　[偏好](../../examples/workbench/src/FeedMedia.kt)、[作者入口](../../examples/workbench/src/FeedAuthors.kt)、[资料归并](../../examples/workbench/src/FeedRelay.kt) 留在应用。[Rust](../../examples/workbench/relay/src/profiles.rs) 对本机已知签名者验证并替换 kind 0 事件，独立于动态序号。资料按时间取新，同秒取较小事件 ID。保存尝试四个本机中继，至少读回一次本次事件才报告成功。测试注入只在独立传输示例中，发布应用不暴露这个入口。
- **证据**　[浏览器用例](../../tests/workbench-avatars.mjs) 使用真实 Rust 进程和四个本机 WebSocket，只替换 Tauri IPC。以原版 PNG 字节本地回放时 P01～P05 通过。直连公开图片曾遇到 `ren.png` 在运行时 15 秒限制内未完成，不能用回放证明公网可用性。[WKWebView 用例](../../tests/fieldnotes_images_native.py) 在两次独立启动中验证新资料与重开均 0 请求、0 个资源引用，启用后一次 HTTP 200、解码 1254 × 1254、两个引用。四份落盘记录中的资料与三条原动态一致。该用例在临时宿主注入观察脚本，未给发布包添加测试接口。
- **分级**　偏好与渲染、名单点选、资料存储分别有真实子能力，按 L3 记录。独立公开 API 另测。关注仍为本地行为，未覆盖任意公网作者、公网写入、完整资料编辑、关注包或原版登录态，不整体升级 W13、W18。未在 Windows 和 Linux 复测。

先按[工作台说明](../../examples/workbench/README.md)用当前 CLI 生成 feed 工程并启动静态服务。以下变量分别指向本机预览地址、Rust 示例二进制目录、生成的工程与可写输出目录。

```sh
mkdir -p "$OUT"
node tests/workbench-live.mjs "$ORIGIN" "$EXAMPLES/live" "$OUT" --avatars
JUMBLE_AVATARS="$JUMBLE/src/screenshots/avatars" node tests/workbench-live.mjs "$ORIGIN" "$EXAMPLES/live" "$OUT" --avatars
python3 -B tests/fieldnotes_images_native.py "$PROJECT" --avatars
cargo test --manifest-path examples/workbench/relay/Cargo.toml --test profiles
```

[空白消费工程](../../tests/consumer/README.md)另测组件和编辑器，官网交互入口为 [website-avatars.mjs](../../tests/website-avatars.mjs)。

### 2026-12-21 回归

作者页返回时原有 16 dp 横移动画会把按钮左缘从 632 推到 648，留在 647 的指针无法原位再次打开。去掉返回位移后 6 项通过，A02 复验锚点 -206、偏移 34，A03 异步前插锚点 7、偏移 120，两处漂移均为 0。传输两次尝试只接受一次，五次重启和旧版草稿恢复已测。PNG 回放通过，公网直连另有 ren.png 和 aya.png 超时记录。原生隐藏与重开均无图片请求，恢复显示后一次 200 和两份引用。
