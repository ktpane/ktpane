# 屏蔽作者与隐藏提及

2026-12-22 · [J22](01-jumble.md#J22) · [D26](04-matrix.md#D26) · [W13](06-tickets.md#W13)　仅覆盖签名的本机中继。发现页的离线数据单独处理。

## 从入口复验

1. 用周末进入本机中继。点迟雨动态右上角的「…」，选私密屏蔽。第一次找不到旧列表时先取消，再选择并确认公开屏蔽。迟雨的根帖和已打开的详情消失。小满提及迟雨的动态仍可见。
2. 在工作台设置打开「隐藏提及已屏蔽用户的内容」。小满带有迟雨公钥标签的动态消失，无关动态仍在。刷新或重开后检查图片与摘要请求。
3. 在「中继与身份 → 屏蔽列表」转为私密。点击迟雨，临时显示一条笔记，另一条仍隐藏。返回列表再进入，刚才的笔记也须隐藏。切换到迟雨，列表应独立。访客无编辑入口。
4. 将四个本机中继设为拒绝写入，尝试解除。应保留原名单并提示未确认。恢复正常后解除，回到信息流。公开后转私密不能撤销其他读者已经获得的旧记录。

## 来源与条件

原版 Jumble 26.11.2 的安装包渲染资源，提交 [55c7d267](https://github.com/CodyTseng/jumble/tree/55c7d26753fc2b0e5940cc462358016179b557e1/src)。macOS arm64，Chromium、英语、1280 × 820、100%。外部请求全部拦截，使用临时 NIP-07 提供方、真实签名和受控 WebSocket 回放。仅允许 kind 10000 签名，私密标签用本机 nostr 库处理。Fieldnotes 用中文、1024 × 820 和 384 × 640、100%、四个真实的本机 NIP-01 WebSocket。测试帖使用同类内容与标签，身份不同。图片与摘要回放按请求计数，未请求外部服务。

- [动态菜单](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteOptions/useMenuActions.tsx#L287)与[屏蔽列表](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/MuteListPage/index.tsx#L83)提供私密、公开、转换和解除。[提供方](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/MuteListProvider.tsx#L299)在首次创建时确认，按账号合并明文与加密标签。
- [常规设置](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/GeneralSettingsPage/index.tsx#L137)通过 ContentPolicyProvider 持久化 hideContentMentioningMutedUsers，默认关闭。[NoteCard](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteCard/index.tsx#L32)豁免自己，其他动态按作者与 [p 标签](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/event-core.ts#L81)过滤。作者页 ProfileFeed 关闭列表级屏蔽，[NoteContent](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteContent/index.tsx#L61)单卡控制临时显示。

| 动作与反例 | 原版操作结果 | Fieldnotes 操作结果 |
| --- | --- | --- |
| M01　创建时取消不应产生事件 | 取消零次签名。确认公开后有一个 p 标签，作者帖消失，提及帖和对照帖还在 | 旧版动态、作者页均无入口。新版取消后读回空值。确认后详情关闭，筛选结果一致 |
| M02　提及开关不依赖可见文字 | 初始关闭，打开后仅余对照帖。重开常规页仍打开，最后恢复原设置 | 相同。另测同名不同公钥，只有 p 标签会命中，只有 @小满 文本不会命中 |
| M03　隐藏时检查资源 | 重开回放页后，最终只显示对照帖，仍观察到两次图片和三次摘要请求。没有证明请求与列表初始化的先后关系 | 有意收紧。启用摘要后先读到两图、三摘要。打开过滤重开，正文图片和摘要均为零。切回屏蔽账号也无新增请求 |
| M04　转换与清空不可泄漏私密标签 | 从自己的资料页点 Muted，转私密后公开标签清空，加密正文长 220 字符。解除后两者都空。直接重载 /mutes 曾只显示标题，未认定列表一定为空 | 从中继与身份或本人资料页进入。四个中继分别订阅与验签，解密检查私密标签，公开和私密可以并存。私密转公开已测 Rust，未测原版反向按钮 |
| M05　临时查看不解除 | 列表进入作者页，先看到已屏蔽提示，再点临时显示读到正文，返回仍显示解除按钮 | 两条仅展开第二条，图片一次、摘要两次，另一条无正文。退回列表再进两条都收起。作者菜单可再次屏蔽和解除 |
| M06　失败、乱序、跨进程 | 原版只走成功与取消 | 四处拒收后界面保留名单，恢复再试成功。过期版本、非活跃身份、损坏密文覆盖均被拒。两次 WKWebView 进程读取同一私密版本，解除后四份日志同一新版本，三条原帖未改，外部请求为零 |

## 复用与边界

- [PaneIconMenu](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Actions.kt)与原文字菜单共用弹层、键盘、禁用、焦点返回和索引，保留原 API。单独验证[空白工程](../../tests/consumer/IconMenu.kt)及[官网示例](../../tests/website-icon-menu.mjs)。折叠正文沿用 PaneDeferredContent。无新增宿主权限。
- [界面](../../examples/workbench/src/FeedMutes.kt)、[筛选](../../examples/workbench/src/FeedState.kt)与[订阅](../../examples/workbench/src/FeedRelay.kt)由应用持有。工作台的提及开关为本机偏好，名单按签名身份区分。[Rust 端](../../examples/workbench/relay/src/mutes.rs)用已有 nostr 依赖的 NIP-44 功能，保留其他标签。临时签名材料仍在工作台本地目录，不能用作真实账号密钥保管方案。
- 按 L3 记录真实本机收发。独立 WKWebView 观察宿主使用发行 Wasm、临时资料目录和合成指针事件。未测外部中继、原版 Electron 主进程、NIP-04 旧密文迁移、Windows 或 Linux。图片请求结论仅限测试正文，不覆盖用户主动打开的资料头像。旧列表无法解密时拒绝覆盖，尚无修复向导。

按[工作台说明](../../examples/workbench/README.md)生成 feed 工程并启动静态服务，构建 Rust 示例，指定输出目录后运行以下命令。

```sh
cargo test --locked --manifest-path examples/workbench/relay/Cargo.toml --test mutes
node tests/workbench-live.mjs "$ORIGIN" "$EXAMPLES/live" "$OUT" --mute
python3 -B tests/fieldnotes_images_native.py "$PROJECT" --mute
```
