# 空白工程复用检查

在仓库根目录用当前源码构建的 CLI 生成最小工程，仅替换模板的 `App.kt`。用未占用的本机端口启动静态预览。下例假定 `target/a2/consumer` 尚不存在。

```sh
cargo build
target/debug/ktpane new target/a2/consumer
cp tests/consumer/App.kt target/a2/consumer/webApp/src/App.kt
target/debug/ktpane --project target/a2/consumer web
python3 -m http.server 57864 --bind 127.0.0.1 --directory target/a2/consumer/build/ktpane/web
```

另开终端以能加载 `playwright` 与 Chromium 的环境运行 `node tests/consumer/check.mjs http://127.0.0.1:57864`。它读取真实的 Compose 无障碍树及控件尺寸，交替收起与打开右栏，按下方向键后立即确认同名的第二条库位，继续选择另一来源的同 ID 样品。在含组合表情的文档中反向选择两个字，保存，再替换正文并清空同名附件。恢复时逐项核对选区方向、引用来源、偏移以及附件顺序和失败状态。

本例只使用模板依赖与公开 API。库位与检验清单由两个本地提供方返回，附件只有元数据。检查不涉及宿主权限、真实文件或重启持久化。

## 阅读锚点

另用一个空工程单独将 [Reading.kt](Reading.kt) 放到 `webApp/src/App.kt`，两个样例各有 `App()` 入口。构建并在至少 921 dp 宽的窗口打开页面后，观察顶部的 `PASS` 或 `FAIL`。此样例独立检查前插、增高、12 次重排、原锚点删除后的回退和空列表。上面的 `check.mjs` 只测试编辑器样例。
