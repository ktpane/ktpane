# 关注作者、取消关注和阅读回复

2026-12-23 · [J19](01-jumble.md#J19) · [J27](01-jumble.md#J27) · [D23](04-matrix.md#D23) · [W13](06-tickets.md#W13)

## 入口

从暮光「本机中继」点作者头像，在资料页关注。首次需要确认创建公开名单。左栏「关注」显示原帖和人数，点「关注列表」可看作者、返回以及取消关注。没有本机签名身份时隐藏写入口。「发现」仍是离线工作台，离线关注独立。

## 原版预期

- [FollowButton](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/FollowButton/index.tsx#L27) 隐藏访客与本人按钮。移入已关注按钮后展示取消动作，点击需二次确认。
- [FollowListProvider](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/FollowListProvider.tsx#L37) 取最新 kind 3。未读到名单先询问。按公钥增加或移除 p 标签，保留其他标签和原始内容。没有额外的关注开关。
- [FollowingFeed](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/FollowingFeed/index.tsx#L33) 载入本人和所关注作者，零关注时显示探索入口。[默认标签](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/constants.ts#L240)只在 Notes 排除回复。[NormalFeed](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NormalFeed/index.tsx#L44)由可见标签决定初始页。当前选择保存在页面状态，定制的标签配置才由 [local-storage](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/local-storage.service.ts#L753) 存储。
- [ProfileFeed](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Profile/ProfileFeed.tsx#L93) 在其他作者页另有 You。两个查询分别匹配我发给对方、对方发给我，依据都是作者公钥及 p 标签。

## 操作与实测

macOS arm64，默认缩放。Jumble 26.11.2 安装包的原版渲染资源，Chromium 英文 1280 × 820。隔离的扩展身份，限本机签名。原版网络全部拦截，四个地址的回复为模拟。暮光中文 Chromium 1024 × 820、380 × 630 和标签核对 1024 × 1120，浏览器替换 Tauri 传输，Rust 连四个真实回环 WebSocket。另以独立资料目录启动两次 macOS WKWebView。

| 编号与动作 | 原版观察 | 暮光实测与反例 |
| --- | --- | --- |
| F01　首次关注 | 访客资料页无按钮。首次取消没有签名。确认后出现 Following，悬停显示 Unfollow | 旧版点关注后没有名单，左栏打开 500 条离线样本。新版取消没有产生名单，确认后仅出现 @mika 的原帖 |
| F02　同名作者 | 两位 Sora 分别标有 hill 和 lake。取消撤销后名单未变，关注第二人后本人页列出两人。取消 hill 后首页只有 lake。三次签名，共 12 条模拟成功回执 | 两位小满对应 @mika 和 @xiaoman，独立读回 p 标签顺序。打开名单、进入资料再返回。切换身份为空，切回及刷新保留相同事件 ID |
| F03　拒收和重试 | 第二组身份的四次写入均被拒绝，看到 Failed to follow，未写入名单。重试后成功，移除最后一人后重开是 Welcome to Jumble | 窄窗撤销时四个中继均只读，名单 ID 未变。恢复、刷新、确认后只剩 @xiaoman。删除最后一人后即使有本人动态也显示探索入口 |
| F04　实时与重开 | 首页重载后按新名单读取。未测原版长连接推送 | 新增本人和两位同名作者的动态，只出现本人和仍关注的一位。桌面端点「查看发起人」关注 @yu，退出再开，读回同一 ID，名单内取消后四份日志都有相同的新空名单，三条原始事件不变 |
| F05　动态与回复 | 关注一位 Sora，Notes 只有 Hill original。Replies 同时显示这条原帖、Hill response 和父帖提示。切回及刷新后只留原帖 | 旧版两处均无标签。新版点击回复显示对应原帖与回复，排除另一位小满的回复。点回复进入原讨论，重新加载回到动态 |
| F06　与你 | 快速点 You 一次仍看到普通动态。等资料加载后再点，观察到两个方向的作者及 p 过滤。连续两帧均只出现 Hill response 和 Terra to Hill，另有父帖提示 | 作者页按动态、与你、回复、动态切换，实际事件序号依次是 4、7 ／ 6、7 ／ 2、4、7 ／ 4、7。本人给另一位小满的第 5 条从未混入。界面直接使用已验签的参与者集合 |

## 责任和复验

- KtPane [PaneToggle](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt) 保留旧重载。新重载由外部控制选中态、等待和撤销文案。独立 [Toggle.kt](../../tests/consumer/Toggle.kt) 用置顶验证悬停、键盘、宽度、拒绝和防重。官网第三个示例用订阅复验。标签切换复用 PaneTabs。
- 暮光 [FollowButton 和名单](../../examples/workbench/src/FeedFollows.kt)、[列表投影](../../examples/workbench/src/FeedRelay.kt) 与 [签名名单](../../examples/workbench/relay/src/follows.rs) 负责具体策略。仅可操作本机已知作者。外部公钥和附带提示原样保留，未映射的联系人不计入可操作人数。收藏与关注共用版本检查、重试和有序更新。独立读者用作者及 kind 限定订阅，检查签名、同名、越权、陈旧更改、重复标签和四路投递。
- 按 L3 记录本机真实子能力。原版未测 Electron 外壳，暮光未接公网身份和中继。没有复刻完整关注包、24 小时聚合、长文或自定义标签。双向标签和只读重试用浏览器验证，桌面复验聚焦关注、重启与撤销。未测 Windows、Linux。

```sh
cargo test --locked --manifest-path examples/workbench/relay/Cargo.toml --test follows
node tests/workbench-live.mjs "$ORIGIN" "$EXAMPLES/live" "$OUT" --follow
node tests/workbench-live.mjs "$ORIGIN" "$EXAMPLES/live" "$OUT" --threads
python3 -B tests/fieldnotes_images_native.py "$PROJECT" --follow
```
