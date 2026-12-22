# 收藏签名动态和回复

2026-12-22 · [J22](01-jumble.md#J22) · [D26](04-matrix.md#D26) · [W13](06-tickets.md#W13)。针对中继里的普通动态和回复，离线发现页仍有独立的样例收藏。

## 亲手验证

1. 从「本机中继」点一条动态和一条回复下面的书签。标记变成橙色实心，点击不会跳转。打开侧栏「收藏」，应先看到最后收藏的回复。点击右侧箭头，应回到原讨论。
2. 点左下角「切换身份」。迟雨和周末各有独立收藏。切回第一位，重启应用，再进「收藏」。取消一条后，另一条须保留。取消最后一条显示「暂无收藏」。
3. 回到「本机中继 → 中继与身份」，把四个中继改成只读再试一次。提示未确认，原状态保留。恢复在线后重试。访客看不到签名收藏入口。

## 从原版源码到实测

Jumble 26.11.2，[55c7d267](https://github.com/CodyTseng/jumble/tree/55c7d26753fc2b0e5940cc462358016179b557e1/src)。[图标按钮](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/BookmarkButton/index.tsx)随账号和当前列表决定状态，阻止点击冒泡，更新中禁用。[更新逻辑](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/BookmarksProvider.tsx#L28)先获取当前列表，普通动态按事件 ID 的 e 标签去重，可替换事件使用 a 地址，保留已有内容。draft-event.ts 第 573 行构造 kind 10003。NostrProvider 第 263、388、1016 行处理本地恢复和版本替换。[列表](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/BookmarkList/index.tsx#L10)逆序显示，每次增加 10 项。

原版用安装包渲染页面，macOS arm64、Chromium 1280 × 820、100%、英语、全拦截的 WebSocket 回放。一次性 NIP-07 测试提供方只签空正文的 kind 10003。切换到第二个本机样本公钥只读取空列表。未向外部中继发事件。Fieldnotes 用中文和不同的本机签名样本，Chromium 1024 × 820 与 380 × 630，另用 Tauri WKWebView。

| 动作与可推翻条件 | Jumble 原版实测 | Fieldnotes 实测 |
| --- | --- | --- |
| B01　访客不应串用收藏 | 侧栏和卡片没有收藏操作，登录后可用 | 旧版只有离线收藏页，中继样本在其中找不到。新版签名身份可以保存，切到访客后入口和操作消失 |
| B02　收藏两条，不能只改变按钮颜色 | 签出含 1、2 个 e 标签的两版列表，后一条在前 | 根帖、回复分别读回 ID。书签不改变当前讨论，点击被收藏回复能打开原根帖。旧样例数 54 曾错误显示在回复卡片，改为按直接父事件统计 |
| B03　换号、刷新后回原入口 | 刷新落到首页，再进收藏仍有两条。第二个公钥无收藏，切回恢复 | 周末两条，迟雨初始为空，迟雨另存一条。切回、重开检查周末原两条。独立 WKWebView 进程重启读回相同版本 |
| B04　逐条取消，不能删掉别人保存的条目 | e 标签数 2 → 1 → 0，最后显示空状态。共 4 个不同签名版本，16 次本机回放收件 | 四份日志分别检查替换前后版本，空列表有新的事件 ID，原始帖子不变。迟雨自己的收藏仍在 |
| B05　重复、乱序、拒收 | 原版只查源码 | 同一请求重试复用 ID。过期版本改写失败，旧事件无法覆盖最新列表。四个只读中继拒绝后保留原状态，恢复写入后重试通过。已有地址标签和不透明正文均保留 |

## 实现与边界

- [PaneIconToggle](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Desktop.kt) 和 PaneIconButton 共用焦点、提示、按压与进度反馈。[空白工程](../../tests/consumer/IconToggle.kt) 通过显式请求焦点后按 Enter，验证等待中重复点击、拒绝、确认、禁用和反向切换。首次单按 Tab 的定位未验证。官网图标按钮示例 3 实测「收藏 → 等待 → 取消收藏 → 等待 → 收藏」。
- [FeedRelay](../../examples/workbench/src/FeedRelay.kt) 按身份接收版本。确认前不乐观覆盖，直播更新与命令收件按时间、同秒较小 ID 去重。[Feed](../../examples/workbench/src/Feed.kt) 复用时间线卡片、正文可见性和讨论定位。[Rust 列表](../../examples/workbench/relay/src/bookmarks.rs) 保留原有标签和正文，使用 [可替换事件存储](../../examples/workbench/relay/src/replaceable.rs) 与作者资料共用时间比较、落盘和重放。读取者使用独立 WebSocket，列表不占用动态序号。
- 真实本机中继操作按 L3 记录。原版只在隔离渲染页面测，未验原生 Electron 或公网。Fieldnotes 只为已载入的 kind 1 提供入口，不展示可替换文章，不读写加密私有收藏。列表使用 Compose 惰性渲染，没有模拟原版每次远程取十项。离线收藏与签名收藏仍分开。未测 Windows 和 Linux。

## 复验入口

按[工作台说明](../../examples/workbench/README.md)生成 feed 工程，构建并启动静态服务，准备 Rust 示例和可写输出目录。原生用例用隔离的观察宿主，不联网。

```sh
cargo test --locked --manifest-path examples/workbench/relay/Cargo.toml --test bookmarks
node tests/workbench-live.mjs "$ORIGIN" "$EXAMPLES/live" "$OUT" --bookmarks
python3 -B tests/fieldnotes_images_native.py "$PROJECT" --bookmarks
```
