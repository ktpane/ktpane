# 屏蔽词与同词分组

2026-12-23 · [J22](01-jumble.md#J22) · [D26](04-matrix.md#D26) · [W13](06-tickets.md#W13)

## 自己试一次

在本机中继打开工作台设置，滚到「屏蔽词」。在私密组输入带首尾空格的 ` InK `，回车时确认创建名单。再在公开组添加 `INK`。两组各显示一个 `ink`。关掉设置，包含 Links 或 Blinking 的动态都应消失。删除私密组的词后仍应隐藏，删除公开组最后一个同词才恢复。另一个签名身份不受影响。

## 原版的代码预期

- Jumble 26.11.2 的[常规设置](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/GeneralSettingsPage/MutedWords.tsx#L32)提供两个输入框。Enter 或加号提交，组内忽略首尾空白与大小写，成功后清空，访客禁用。
- [MuteListProvider](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/MuteListProvider.tsx#L254)先读旧名单。没有旧名单会询问是否新建。[更新函数](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/mute-words.ts#L19)只改指定组的 word 标签，其他词和作者标签保留。[NoteList](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteList/index.tsx#L159)对事件原始正文小写化，做子串匹配，无本人豁免。网址也属于原始正文。

## 实际操作与反例

macOS arm64，100% 缩放。原版使用安装包渲染资源、Chromium 1280 × 820、英语、一次性本机 NIP-07 提供方和拦截的 WebSocket 回放。离线生成本人和其他作者样本，只签名四版 kind 10000，观察到 16 个回放收件。Fieldnotes 使用中文、1024 × 820、四个本机 WebSocket、两位可切换作者。正文相同，签名身份不同。浏览器内拦截图片和摘要。原版结果不代表 Electron 主进程或公网。

| 动作 | Jumble 实测 | Fieldnotes 实测 |
| --- | --- | --- |
| K01　取消与重试 | 访客两输入框禁用。首次取消无签名，直接再回车成功 | 旧版无屏蔽词入口。新版取消后名单为空，直接点加号成功。访客两项均禁用 |
| K02　大小写、子串、本人 | 空白包围的 InK 变为 ink，重复添加不可用。自己的 Blinking、他人的 Links 消失。Mention、Text 保留 | 同样保留两条对照动态，同组再回车版本不变 |
| K03　同词不同组 | 两组并存时明文一个 word，密文长 132。删私密后仅有明文，仍过滤。再删公开，恢复四条 | 分别独立回读。另一个身份看得到本人原帖，切回重新过滤 |
| K04　过滤后重开 | 回放页最终只显示对照帖，仍观察到命中帖的两次摘要和一次图片请求 | 开启联网摘要后，命中帖零请求。对照帖摘要 /mention1 仍请求一次，证明观察器有效。对照图的 URL 不在此测试的计数范围 |
| K05　拒收、重启与混合名单 | 拒收未实测 | 四个中继只读时添加失败，原词不变。恢复后不重输即可提交「台北，雨天」一个词组。Rust 单独订阅四个中继、验签解密，确认同词两组及作者标签共存 |
| K06　中文与桌面进程 | 中文组词只核读代码 | 两次独立 WKWebView 进程，使用发行 Wasm、临时数据目录。通过宿主命令增删「湖边」，从页面确认两组移除按钮、根帖隐藏与恢复。第二次启动读回相同版本。清空后四份记录一致，原三条事件未改，外部请求为零 |

## 复用与边界

- [PaneTagInput](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Editing.kt)的单项重载由调用方持有草稿与已确认列表。输入逗号、空草稿退格不会隐式改变名单。原批量模式保持可用。共用 PaneChip、输入框和图标按钮。[空白工程](../../tests/consumer/Tags.kt)与[官网示例](../../tests/website-tags.mjs)实际核对拒绝再确认。浏览器模拟组词开始早于 Compose 的窗口，不代表系统拼音真机验收。
- [应用设置](../../examples/workbench/src/FeedMutes.kt)和[订阅](../../examples/workbench/src/FeedRelay.kt)共用作者屏蔽的签名版本与写入仲裁。[匹配](../../examples/workbench/src/FeedState.kt)读取签名正文，应用替换的显示名称不参与匹配。Rust 的[名单编辑](../../examples/workbench/relay/src/mutes.rs)保留其他标签，私密组与作者共用既有 NIP-44 加密内容。
- 按 L3 记录真实本机链路。桌面进程用命令写入并回读页面，浏览器才实际键入词组。未在 Windows、Linux、生产账号、公共中继或真实系统拼音环境验收。Fieldnotes 没有 Jumble 历史的本地词库，因此未提供其旧数据迁移。摘要服务和消息通知的过滤不在此项。

按[工作台说明](../../examples/workbench/README.md)生成 feed 工程并启动静态服务，构建 Rust 示例和桌面版本后复验。

```sh
cargo test --locked --manifest-path examples/workbench/relay/Cargo.toml --test mutes
node tests/workbench-live.mjs "$ORIGIN" "$EXAMPLES/live" "$OUT" --words
python3 -B tests/fieldnotes_images_native.py "$PROJECT" --words
```
