# 敏感内容的显示和发布

2026-12-22 · [J22](01-jumble.md#J22) · [D26](04-matrix.md#D26) · [W13](06-tickets.md#W13)、[W12](06-tickets.md#W12)、[W18](06-tickets.md#W18)。仅用普通花园文字、天气描述和测试图片。警告来自标签，样本没有成人内容。

## 操作

在「本机中继」用周末发布一条动态，勾选「标记为敏感内容」。正文可填写两行普通文字和公开网址。切到迟雨，打开「工作台设置 → 敏感内容」。依次选择隐藏正文、完全隐藏和直接显示，再恢复隐藏正文。分别在时间线和详情页点「临时显示此笔记」。展开一次只影响这一处，刷新后收起。将自动加载媒体改成「从不」，再试一次带图动态，展开正文后还要单独点击显示媒体。

## 原版源码和实际操作

固定 [Jumble 26.11.2 / 55c7d267](https://github.com/CodyTseng/jumble/tree/55c7d26753fc2b0e5940cc462358016179b557e1/src)。GeneralSettingsPage 第 148 行经 ContentPolicyProvider 读取 nsfwDisplayPolicy，local-storage.service.ts 第 283 行兼容旧 defaultShowNsfw，新安装默认 hide_content。[标签判定](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/event-core.ts#L47)接受任意 content-warning，或值忽略大小写等于 nsfw 的 t 标签。[NoteCard](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteCard/index.tsx#L32)先过滤整条，豁免自己。[NoteContent](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteContent/index.tsx#L65)另管正文。NsfwNote 的按钮停止点击冒泡，状态属于已挂载的笔记。PostOptions 第 72 行和 [buildNsfwTag](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/draft-event.ts#L1098)规定发帖标签。

macOS arm64，原版安装包的渲染页面，Chromium 1280 × 820、英语、100%、访客。本地回放三组已签名的事件与资料，每组有 content-warning=Spoiler 的 Garden、t=NsFw 的 Rain 和普通对照。图片和摘要由本地响应替代。Fieldnotes 使用中文 1024 × 820，四个本机 Rust WebSocket，测试身份签名，原版同文同网址，作者、图片字节和普通对照帖不同。

| 动作和反例 | 原版结果 | Fieldnotes 结果 |
| --- | --- | --- |
| S01　载入后不应提前读图 | 两条提示、普通对照可见。图片 0、摘要 0 | 改前显示两条全文且请求 1 张图。改后即使授权摘要也均为 0，可访问性树没有正文和链接 |
| S02　只展开 Garden | 一次图片、B 和 C 两个摘要，Rain 仍折叠 | 请求一致，选中详情未变。刷新后两条均收起，另开详情有独立按钮。回复引用未出现原文 |
| S03　完全隐藏后重开 | 换组后仅普通对照。请求均为 0 | 两条卡片消失，重载仍隐藏，未增加请求 |
| S04　直接显示后再恢复 | 新组显示两条全文，1 张图、3 个摘要。恢复默认后又为 0 | 插入的两条在原阅读位置上方，滚到顶部后新增 1 张图和 B、C、mixed 三个摘要。恢复后仅见提示 |
| S05　自动加载从不 | 本轮未测组合 | 展开正文仍有独立显示媒体按钮，图片、摘要均未增加 |
| S06　自己发布与切换作者 | 本人豁免和标记发帖只查源码，未使用原版账号 | 勾选后保存，刷新重开仍勾选，发布后重新读到标记。完全隐藏时本人在列表和详情保留提示，切换作者后隐藏原账号的标记帖 |
| S07　签名、重试、重启 | 未测原版宿主 | 四个本机中继独立验签。相同操作号篡改标记被拒，普通回复不继承父标签，正文仅含 NSFW 不触发。WKWebView 两次启动各读到三条标记动态，展开前 0 请求，首次点击后一次图片 HTTP 200，重启恢复 0 |

## 实现边界

- KtPane 已有 [PaneDeferredContent](../../kotlin/ktpane-ui/src/dev/ktpane/ui/MediaGallery.kt) 将隐藏内容从组合中移除。复用它与 PaneSelect、PaneSwitch。正文门控包在媒体门控外层，避免先构造播放器和链接加载器。无新增框架权限。
- [FeedMedia](../../examples/workbench/src/FeedMedia.kt) 在设备级存三档偏好，临时显示由卡片、事件和页面作用域决定。[FeedState](../../examples/workbench/src/FeedState.kt) 过滤列表、最新回复和引用；隐藏正文时链接讨论也排除相应匹配。两层隐藏是显示策略，签名事件仍留在本机。
- [FeedEditor](../../examples/workbench/src/FeedEditor.kt) 草稿 v4 保存标记，旧记录默认关闭。读取签名引用时使用中继当前记录。[Rust](../../examples/workbench/relay/src/lib.rs) 从已验签事件派生标记，将发帖选项纳入签名、幂等冲突和回读校验。测试用的另一位作者只在命令行示例中签名。
- 本轮按真实子能力 L3 记录。原版发帖、跨公网身份和原生 Electron 宿主未验。未逐项操作完整作者页和全部嵌套引用，不据此宣布屏蔽、收藏或 W13 整体完成。

## 复验

用[工作台说明](../../examples/workbench/README.md)生成并构建 feed 工程，启动静态服务，构建本机中继示例。原生测试使用临时宿主和独立资料目录，按实测坐标发送合成指针事件，展开后访问一张固定的公开 PNG。

```sh
cargo test --locked --manifest-path examples/workbench/relay/Cargo.toml --tests
node tests/workbench-live.mjs "$ORIGIN" "$EXAMPLES/live" "$OUT" --warnings
node tests/workbench-relay.mjs "$ORIGIN" "$EXAMPLES/canvas" "$OUT/draft-error.png"
python3 -B tests/fieldnotes_images_native.py "$PROJECT" --warnings
```
