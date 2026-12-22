# 正文的链接预览

2026-12-22 · [J28](01-jumble.md#J28)、[J29](01-jumble.md#J29) · [D34](04-matrix.md#D34)、[D35](04-matrix.md#D35) · [W14](06-tickets.md#W14)、[W18](06-tickets.md#W18)。本轮只验证普通网址、预览偏好与打开入口。

## 怎么看

在「本机中继」发布下面的两行文字。第一行保留两条可点链接，在段落结尾只显示第二条的卡片。第二行有自己的卡片。默认只显示域名和路径。开启「工作台设置 → 允许联网获取摘要」会将预览的完整网址交给 scout.jumble.social，测试请用公开示例地址。关闭后卡片退回域名。

```text
https://example.com/a1 https://example.com/b1
Next https://example.org/c1
```

## 从设置到原版动作

固定 [Jumble 26.11.2 / 55c7d267](https://github.com/CodyTseng/jumble/tree/55c7d26753fc2b0e5940cc462358016179b557e1/src)。通用设置 GeneralSettingsPage 第 110 行，经 UserPreferencesProvider 写入 local-storage.service.ts 第 362、1270 行的 SHOW_LINK_PREVIEWS，默认开启。[策略](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/hooks/useWebPreviewPolicy.ts#L5)还检查自动加载、安全地址、不安全连接许可。主动查看讨论可跳过前两个偏好，仍需通过地址检查。[段落算法](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Content/link-previews.ts#L6)在换行、内容块和文末输出最后一个普通网址。WebPreview、useFetchWebMetadata、web.service 负责接近视口后请求、共享与回退。ExternalLink、ExternalContentPage 处理外部操作。

macOS arm64，原版安装包提取的未修改渲染页面，Chromium 1280 × 820，100%，英语访客。三组独立签名动态和资料，回放本地中继协议、图片和元数据响应，隔离公网。以同段 A、B，下一行 C，独立图片和失败网址为样本。原版结果仅适用于该渲染页面，未据此推断 Electron 宿主行为。

| 编号与反例 | 原版实测 | Fieldnotes 同路径 |
| --- | --- | --- |
| L01　同段不应查询 A | 请求 B、C 和独立失败地址。B 卡宽 606、高 128。正文 A 可点 | 原来只有三条文字链接和一张图片，设置没有开关。补齐后默认显示两张本地卡片，允许联网后仅查 B、C |
| L02　禁止加载后展开图片不应查摘要 | 预览开、自动加载 Never，换页后无请求。Show media 只读第 2 组图片 | 从不，显示一项媒体，图片新增一次，摘要请求数不变 |
| L03　关闭预览不能挡图片 | 预览关、Always，第 3 组只有图片 | 相同。刷新仍关闭，重新启用后出现 B3 |
| L04　显式访问不能误查 B | A3 菜单可打开、复制、看 Nostr 讨论。进入讨论只查 A3，有回复和反应入口 | 点击 A3 查看本机讨论只查 A3，列出本机提到此链接的已验签动态。点击 B1 卡片送出的地址为原始 B1，当前选中项未改变 |
| L05　503 不能产生空白占位 | 显示域名和短网址。恢复默认设置后重新查询 | 503 仍有可点的域名和路径。回环 IP、.local 以及先 HTTPS 后 HTTP 的段落没有新增摘要查询 |
| L06　重启和撤销 | 已验切页与设置恢复，未验原版原生进程重启 | 两次 WKWebView 启动，三条动态引用同一公开地址。授权前零请求，两次启动各一次 HTTP 200，标题为 Example Domain。第二次关闭联网后标题消失。四个本机中继的三条签名动态 ID 和内容一致 |

## 分层与复验

- [LinkPreview.kt](../../kotlin/ktpane-ui/src/dev/ktpane/ui/LinkPreview.kt) 提供按宽度布局、焦点与点击、400 dp 预取、加载取消和失败外观。[RichText.kt](../../kotlin/ktpane-ui/src/dev/ktpane/ui/RichText.kt) 重排段落中的引用偏移。[空白工程](../../tests/consumer/Links.kt) 在 5 次调宽、两个来源、一次慢请求取消、一次失败和第二段延迟出现下通过。官网「富文本」示例 3 使用本地图，实测可切换回退及点击。
- [FeedLinks.kt](../../examples/workbench/src/FeedLinks.kt) 和 [FeedMedia.kt](../../examples/workbench/src/FeedMedia.kt) 管理设备偏好、授权、链接分类、图片来源、缓存和本机讨论。只自动查询通过地址限制的 HTTPS 链接。联网摘要默认关。授权后共享在途请求，最后一个订阅离开时取消，已完成缓存上限 128 条，失败可重试。Rust [feed.rs](../../examples/workbench/feed.rs) 再校验外部打开地址。
- [浏览器用例](../../tests/workbench-links.mjs) 使用真实 Rust 本机中继，代替 Tauri 调用层，图片和摘要为本地响应。[原生用例](../../tests/fieldnotes-links-native.mjs) 在临时观察宿主中加载打包用的 Wasm 和生产 CSP，只对公开 example.org 做真实摘要查询。没有向公网发帖。发布包另经解压验签和启动，未公证。
- 预览、设置和联网读回按 L3。讨论为本机匹配，未接 NIP-22 公网回复、反应。菜单用对话框，未复刻中键与组合键。未实测系统浏览器最终落点和剪贴板读回，未验 Windows、Linux。翻译和完整外部讨论仍保留原等级。

按[工作台说明](../../examples/workbench/README.md)生成 feed 工程，启动本地服务，准备 Rust 示例和输出目录。最后一项会将公开测试地址传给外部摘要服务。

```sh
node tests/workbench-live.mjs "$ORIGIN" "$EXAMPLES/live" "$OUT" --links
cargo test --locked --manifest-path "$PROJECT/src-tauri/Cargo.toml" only_web_links_without_credentials
python3 -B tests/fieldnotes_images_native.py "$PROJECT" --links
```
