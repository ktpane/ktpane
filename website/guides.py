"""Static guides for the CLI, starter projects and desktop SDK."""

from html import escape
import json
from pathlib import Path
import re
from textwrap import dedent

from wasm.catalog import VERSION

ROOT = Path(__file__).resolve().parent.parent


def read(name):
    return (ROOT / name).read_text(encoding="utf-8")


def markup(text):
    """Backticks for inline code in guide prose. The surrounding links are authored HTML."""
    return re.sub(r"`([^`]+)`", lambda m: f"<code>{escape(m[1])}</code>", text)


def p(text):
    return f'<p class="kg-text">{markup(text)}</p>'


def note(title, text):
    return f'<aside class="kg-note"><strong>{title}</strong>{p(text)}</aside>'


def sec(anchor, title, *parts):
    return f'<section id="{anchor}" class="kg-section"><h2>{title}</h2>{"".join(parts)}</section>'


def code(source, label="终端"):
    source = dedent(source).strip()
    return f'''<div class="kg-code codebox"><div><span>{escape(label)}</span>
<button type="button" data-copy="{escape(source)}"><svg aria-hidden="true" class="ico"><use href="#i-copy"/></svg>复制</button></div>
<pre tabindex="0"><code>{escape(source, quote=False)}</code></pre></div>'''


def disclosure(label, body):
    return f'<details class="kg-detail"><summary>{markup(label)}</summary>{body}</details>'


def options(label, *items):
    buttons, panels = [], []
    for i, (title, body) in enumerate(items):
        buttons.append(
            f'<button type="button" aria-pressed="{str(not i).lower()}">{escape(title)}</button>'
        )
        panels.append(f'<div class="kg-panel"{" hidden" if i else ""}>{body}</div>')
    return f'<div class="kg-switch"><div class="kg-options" role="group" aria-label="{label}">{"".join(buttons)}</div>{"".join(panels)}</div>'


def select(key, label, items):
    opts = "".join(f'<option value="{escape(v)}">{escape(title)}</option>' for v, title in items)
    return f'<label>{label}<select data-kg="{key}">{opts}</select></label>'


def checks(*items):
    return (
        '<div class="kg-checks">'
        + "".join(f'<label><input type="checkbox"><span>{markup(x)}</span></label>' for x in items)
        + "</div>"
    )


def links(*items):
    return (
        '<div class="kg-links">'
        + "".join(
            f'<a href="{href}">{text} <span aria-hidden="true">→</span></a>' for href, text in items
        )
        + "</div>"
    )


def table(headings, *rows):
    head = "".join(f'<th scope="col">{h}</th>' for h in headings)
    body = "".join("<tr>" + "".join(f"<td>{markup(x)}</td>" for x in row) + "</tr>" for row in rows)
    return f'<div class="kg-table" tabindex="0"><table><thead><tr>{head}</tr></thead><tbody>{body}</tbody></table></div>'


def cards(items):
    return (
        '<div class="kg-cards">'
        + "".join(
            f'<a class="kg-card" href="{href}"><strong>{title} <span aria-hidden="true">↗</span></strong>{p(text)}</a>'
            for href, title, text in items
        )
        + "</div>"
    )


def search(label):
    return f"""<label class="kg-search">查找{label}<input type="search" placeholder="输入{label}或关键词" data-kg="filter"></label>
<p class="kg-empty" hidden role="status">没有匹配项，请更换关键词或清空输入。</p>"""


def source_block(path, language, marker):
    blocks = re.findall(rf"```{language}\n(.*?)\n```", read(path), re.S)
    return next(block for block in blocks if marker in block)


def app_source(template, name):
    return read(f"templates/{template}/webApp/src/App.kt").replace("__KTPANE_TITLE__", name)


def add(pages, path, title, desc, *body):
    pages[path] = (title, desc, "".join(body))


SYSTEMS = [("mac", "macOS · Apple 芯片"), ("linux", "Linux · Debian ARM64"), ("win", "Windows · 实验性")]
ENV = ("/docs/environment/", "开发环境与诊断")
MATRIX = ("/docs/platforms/", "平台验证矩阵")
RESULTS = ("/sdk/results/", "处理返回值")
ACCESS = ("/sdk/permissions/", "权限与预检")
EXISTING = ("/docs/existing-project/", "接入现有工程")
TEMPLATES = {
    "minimal": ("hello", "空白应用", "从输入框和按钮开始，用 Kotlin 修改系统窗口标题。"),
    "desktop": ("studio", "Studio 工作区", "在可拖动的三栏布局中编辑文本、改变字号和切换主题。"),
    "editor": ("notes", "Notes 文本编辑器", "用系统选择器读写文本，保留未保存的草稿和选区。"),
    "showcase": ("gallery", "Showcase 离线示例", "在桌面 WebView 中离线试用组件，复测输入、布局和交互。"),
}


def template_command(key):
    name = TEMPLATES[key][0]
    return "ktpane new " + name + ("" if key == "minimal" else " --template " + key)


WORKBENCHES = {"feed": "fieldnotes", "chat": "studio"}


def workbench_args(page, cli="target/debug/ktpane"):
    dest = f"target/{WORKBENCHES[page]}"
    create = ["examples/workbench/create.py", dest, "--page", page, "--cli", cli]
    return create, [cli, "--project", dest, "dev"]


def workbench_commands(page):
    create, dev = workbench_args(page)
    return f"python3 {' '.join(create)}\n{' '.join(dev)}"


def env_choice():
    return select("system", "目标平台", SYSTEMS)


def docs(pages):
    add(
        pages,
        "/docs/",
        "文档概览",
        "用 Compose Multiplatform 写 Kotlin 界面，交给 Tauri 2 在系统 WebView 里运行。选好项目起点，就可以复制第一组命令。",
        sec(
            "start",
            "启动项目",
            '<div class="kg-controls">'
            + env_choice()
            + select("origin", "项目来源", [("new", "新建项目"), ("old", "已有工程")])
            + select("run", "运行方式", [("dev", "桌面窗口"), ("preview", "浏览器预览")])
            + "</div>",
            '<p data-kg="system-note" class="kg-text">macOS ARM64 已本机运行。准备 Xcode 或 Command Line Tools。</p>',
            '<div data-kg="launch">'
            + code("ktpane doctor\nktpane new hello\ncd hello\nktpane dev")
            + "</div>",
            '<p class="kg-text" data-kg="launch-note" aria-live="polite">安装好 CLI 后，在存放应用的父目录运行。输入标题，点击 Set window title。</p>',
            links(("/docs/quick-start/", "从源码安装 CLI"), EXISTING, ENV),
        ),
        sec(
            "dev",
            "调试窗口",
            p(
                "打开 `webApp/src/App.kt`，修改 `Hello, KtPane` 并保存。编译成功后，桌面进程继续运行，页面重新加载。退出时在终端按 Ctrl+C。"
            ),
            links(
                ("/docs/development/", "刷新与状态恢复"),
                ("/docs/cli/", "命令参考"),
                ("/docs/input/", "测试中文输入"),
            ),
        ),
        sec(
            "sdk",
            "从 Kotlin 调用宿主",
            p(
                "模板已经接入本地 `ktpane-sdk` 和 `ktpane-ui`。窗口标题可直接修改，文本文件、剪贴板与系统对话框需要单独启用。"
            ),
            links(
                ("/sdk/getting-started/", "调用窗口 API"),
                ACCESS,
                ("/templates/editor/", "从 Notes 开始"),
            ),
        ),
        sec(
            "delivery",
            "构建与交付",
            p("在目标系统构建，先断网检查可执行文件，再验证安装包和签名。"),
            links(("/docs/build/", "构建与打包"), MATRIX),
        ),
        sec(
            "versions",
            "版本与兼容性",
            p(
                f"本文对应 KtPane {VERSION} 源码和本地 CLI 包。生成的应用从 0.1.0 开始独立编号。使用旧版 CLI 创建的项目，请先检查受管理的文件。"
            ),
            links(("/docs/upgrade/", "从 0.1.0 迁移"), ("/docs/architecture/", "工程结构")),
        ),
    )

    add(
        pages,
        "/docs/quick-start/",
        "快速开始",
        "从手边的 KtPane 源码安装 CLI，启动一个能修改系统标题的应用。已有 Kotlin 工程也可以保留原入口。",
        sec(
            "install",
            "1. 安装 Rust CLI",
            p(
                "先取得有权使用的源码副本，在仓库根目录执行。CLI 本身要求 Rust 1.89+，建议直接准备 Rust 与 Cargo 1.92+，以满足生成的桌面宿主要求。安装包另需 Tauri CLI 2。"
            ),
            code("cargo install --locked --path .\nktpane --version"),
            p(
                f"看到 `ktpane {VERSION}` 后，切到准备存放应用的父目录。找不到命令时，先确认 Cargo 的可执行文件目录在 PATH 中。"
            ),
            links(ENV, MATRIX),
        ),
        sec(
            "diagnose",
            "2. 检查本机环境",
            code("ktpane doctor"),
            p(
                "在普通空目录执行会检查工具并提示创建项目。进入项目后再执行一次，核对框架快照、模块、包装脚本和窗口关闭权限。打包前用 `ktpane doctor --build` 检查配置和工具。有错误时先修复再继续。"
            ),
        ),
        sec(
            "project",
            "3. 准备应用",
            options(
                "选择起点",
                (
                    "新建",
                    code("ktpane new hello")
                    + p("终端提示 `Created hello (dev.ktpane.hello)`。该目录应不存在或为空。")
                    + code("cd hello")
                    + p("新目录内有 `project.yaml`、`webApp/`、`src-tauri/` 和两个本地 Kotlin 模块。"),
                ),
                (
                    "已有工程",
                    p(
                        "进入已经包含顶层 `wasm-js/app` 模块的 Kotlin Toolchain 工程。将 `webApp` 换成实际模块名，先检查差异。"
                    )
                    + code("ktpane init --module webApp --dry-run")
                    + p("核对文件清单后执行接入，原应用界面将继续作为入口。")
                    + code("ktpane init --module webApp")
                    + links(EXISTING),
                ),
            ),
        ),
        sec(
            "launch",
            "4. 启动桌面窗口",
            code("ktpane dev"),
            p(
                "首次构建可能下载 Kotlin Toolchain 0.15.0、JDK、pnpm 和依赖。模板搭配 Kotlin 2.5.0 与 Compose 1.13.0。只在可信项目执行，构建将运行项目包装脚本和 Cargo 脚本。"
            ),
            checks(
                "新建应用中输入「工作笔记」，点击 Set window title。系统标题栏应同步改变。",
                "修改 `webApp/src/App.kt` 的欢迎文字并保存，观察页面更新。",
                "Ctrl+C 停止后运行 `ktpane preview`。浏览器里仍可编辑，改标题会提示启用桌面宿主。",
            ),
            links(
                ("/templates/", "换一套模板"),
                ("/sdk/window/", "窗口控制"),
                ("/docs/development/", "刷新时保留草稿"),
            ),
        ),
    )

    add(
        pages,
        "/docs/environment/",
        "开发环境与诊断",
        "按目标系统检查构建前提。下方只展示命令与 CLI 诊断示例，网页不会扫描你的电脑。",
        sec(
            "system",
            "平台开发工具",
            p(
                "所有平台先准备 Rust 和 Cargo 1.92+。打包默认调用 `cargo tauri`，也可把 `KTPANE_TAURI_CLI` 指向 Tauri CLI 2 可执行文件。"
            ),
            options(
                "目标系统",
                (
                    "macOS",
                    p("选择 Xcode 或 Command Line Tools，确认 clang 路径有效。打包时还会用到 codesign。")
                    + code("xcode-select -p\nclang --version\nrustc --version\nktpane doctor"),
                ),
                (
                    "Linux",
                    p(
                        "安装发行版对应的 C 编译器、pkg-config、GTK 3 和 WebKitGTK 4.1 开发文件。需要图形会话才能查看窗口。"
                    )
                    + code(
                        "cc --version\npkg-config --modversion gtk+-3.0\npkg-config --modversion webkit2gtk-4.1\nktpane doctor"
                    ),
                ),
                (
                    "Windows",
                    p(
                        "准备 Visual Studio 的 C++ 桌面开发工具、Windows SDK、Rust MSVC 工具链与 WebView2。检测不到 Evergreen 时核实是否采用固定版本。桌面运行尚待实机验证。"
                    )
                    + code("rustc -vV\ncargo --version\nktpane doctor", "PowerShell"),
                ),
            ),
            links(("https://v2.tauri.app/start/prerequisites/", "Tauri 平台依赖"), MATRIX),
        ),
        sec(
            "scope",
            "选择检查范围",
            table(
                ("运行位置", "检查内容"),
                ("普通目录", "Rust、Cargo、打包工具与平台依赖。"),
                ("应用根目录", "追加 Kotlin 包装脚本版本声明、模块、宿主配置、权限与暂存资源。"),
            ),
            code("ktpane --project hello doctor"),
            p(
                "在 hello 的父目录运行上面的命令。检查过程不会执行 Kotlin 包装脚本，也无法证明 WebView 能启动或上次构建仍是最新。"
            ),
        ),
        sec(
            "messages",
            "从诊断定位问题",
            p(
                "下面摘录 CLI 的消息格式，版本号为示例。先处理 `[error]`，再结合要运行的命令判断 `[warn]` 是否影响交付。"
            ),
            disclosure(
                "缺少打包工具",
                code(
                    "[warn] Tauri CLI 2 required for packaging. cargo tauri: unavailable or unknown version. Check KTPANE_TAURI_CLI or use build --no-bundle.",
                    "输出片段",
                )
                + p(
                    "开发和生成可执行文件可先跳过打包。需要安装包时，先确认 Tauri CLI 主版本为 2。显式配置的无效路径会报错。"
                )
                + code("cargo tauri --version\nktpane doctor"),
            ),
            disclosure(
                "Rust 版本冲突",
                code("[error] rustc 1.89.0 is too old. Select Rust 1.92.0 or later.", "输出片段")
                + p("在应用目录选择满足宿主 Cargo 清单要求的工具链。检查是否有目录级版本覆盖。")
                + code("rustc --version\ncargo --version\nktpane doctor"),
            ),
            disclosure(
                "工具可运行，版本未经验证",
                code("[warn] cargo runs but its version could not be verified", "输出片段")
                + p(
                    "检查 PATH 中是否有改写版本输出的脚本。工具链包装器版本只读声明，实际兼容性请在工程中构建核对。"
                )
                + code("cargo --version\nktpane doctor\nktpane web"),
            ),
        ),
    )

    files = [
        (
            "webApp/src/App.kt",
            "业务 UI 与按钮回调。修改标题文字、编辑区和预览从这里开始。保存后重新编译并整页刷新。",
        ),
        (
            "webApp/src/Main.kt",
            "Compose Web 的启动入口。通常保留原样。接入已有工程时沿用原项目自己的入口。",
        ),
        (
            "project.yaml",
            "顶层模块列表。与各模块 YAML 一起定义 Kotlin Toolchain 工程，无需配置 Gradle。",
        ),
        ("webApp/module.yaml", "声明 wasm-js/app、Compose、ktpane-ui 和 ktpane-sdk 依赖。"),
        ("ktpane.toml", "web_module 记录 CLI 选择的顶层应用模块。"),
        ("ktpane-sdk/ · ktpane-ui/", "随应用编译的本地模块。若直接修改框架源码，升级前请核对差异。"),
        ("web-static/", "入口脚本、样式和浏览器适配层。只改静态资源可复用有效的调试产物。"),
        ("src-tauri/src/main.rs", "宿主命令注册、Tauri 窗口和事件。修改 Rust 后需正常关闭当前窗口，CLI 再重启宿主。"),
        (
            "src-tauri/capabilities/main.json",
            "本地主窗口的权限清单。用 ktpane add 按需修改，然后重建宿主。",
        ),
        (
            "src-tauri/tauri.conf.json",
            "设置初始标题、窗口尺寸、应用 ID 和打包目标。修改后正常关闭窗口以应用新配置。",
        ),
        (
            "ktpane.lock · src-tauri/Cargo.lock",
            "前者记录框架文件基准，后者锁定 Rust 依赖。保留两份文件以便升级与复现。",
        ),
    ]
    add(
        pages,
        "/docs/architecture/",
        "架构与目录",
        "Rust CLI 组织编译。Kotlin/Wasm 与 Skiko 负责界面，系统 WebView 承载页面，Tauri 宿主执行原生操作。",
        sec(
            "flow",
            "从命令到窗口",
            options(
                "调用路径",
                (
                    "绘制界面",
                    p(
                        "运行 ktpane dev，Kotlin Toolchain 读取 YAML，生成 Wasm 和 Compose 资源。CLI 校验前端资源，Cargo 启动 Tauri，系统 WebView 加载页面。"
                    )
                    + code("App.kt → Kotlin/Wasm → Skiko → WebView 画布", "UI 数据流"),
                ),
                (
                    "修改系统标题",
                    p(
                        "按下 minimal 的按钮，SDK 通过 Tauri IPC 发出请求。窗口权限检查通过后，Rust 设置标题，并向调用方窗口发送标题变更消息。"
                    )
                    + code(
                        "KtPane.window.setTitle → IPC → ktpane_set_title\nDesktopResult          ← IPC ← Rust 返回值",
                        "宿主调用",
                    ),
                ),
            ),
        ),
        sec(
            "tree",
            "定位文件",
            p("以下为 new 生成的应用结构。展开路径，判断该改应用代码还是宿主配置。"),
            *(disclosure(f"`{path}`", p(info)) for path, info in files),
        ),
        sec(
            "module",
            "应用模块的依赖",
            code(read("templates/base/webApp/module.yaml"), "webApp/module.yaml"),
            links(EXISTING, ACCESS, ("/docs/upgrade/", "查看受管理的文件")),
        ),
    )

    def init_case(module):
        return (
            code(f"ktpane init --module {module} --dry-run")
            + code(
                f"~ project.yaml\n~ {module}/module.yaml\n+ ktpane.toml\n+ src-tauri/Cargo.toml\n+ src-tauri/capabilities/main.json\nDry run. No files written.",
                "差异示意 · 节选",
            )
            + p("确认选中模块和新增文件后再执行。")
            + code(f"ktpane init --module {module}")
        )

    add(
        pages,
        "/docs/existing-project/",
        "接入现有工程",
        "在已有 Kotlin Toolchain 工程上增加 Tauri 宿主和本地模块。原有 Kotlin 入口与业务界面保持不变。",
        sec(
            "inspect",
            "找到应用模块",
            p(
                "从 `project.yaml` 顶层 modules 找到应用目录，确认对应 `module.yaml` 中有 `product: wasm-js/app`。单个匹配模块可以自动选择，多模块请指明目标。"
            ),
            code("modules:\n  - webApp\n  - webClient", "project.yaml · 多模块示例"),
        ),
        sec(
            "attach",
            "先预检，再接入",
            options(
                "项目样本",
                (
                    "单模块 · webApp",
                    p("仅有 webApp 时也可以省略 --module webApp。") + init_case("webApp"),
                ),
                (
                    "多模块 · webClient",
                    p("两个模块均为 wasm-js/app，只接入 webClient。") + init_case("webClient"),
                ),
                (
                    "目录冲突",
                    code("ktpane init --module webApp --dry-run")
                    + code("ktpane: refusing to overwrite existing src-tauri/", "预检失败")
                    + p(
                        "首次接入遇到同名 src-tauri、ktpane-ui 或 ktpane-sdk 目录会停止。保留原工程，在独立副本中核对现有宿主与模块的用途，再解决冲突。"
                    ),
                ),
            ),
            p(
                "接入会在项目清单中加入 SDK 和 UI，在所选模块中加入本地依赖。复杂 YAML 无法安全编辑时，先按提示核对顶层列表。"
            ),
        ),
        sec(
            "verify",
            "确认接入结果",
            code("ktpane init --dry-run\nktpane doctor\nktpane dev"),
            p(
                "再次预检同一模块应显示 `Already configured. No changes.`。窗口仍应显示原先界面。选中的模块写在 ktpane.toml，已配置的工程不能靠再次 init 切换目标。"
            ),
            links(("/sdk/getting-started/", "增加原生操作"), ENV),
        ),
    )

    snapshot = source_block("docs/ui.md", "kotlin", "rememberDevSnapshot")
    imports = """import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.ktpane.ui.*"""
    add(
        pages,
        "/docs/development/",
        "预览、刷新与状态",
        "选对运行方式，再决定哪些状态值得跨开发刷新保留。重要文稿仍需显式保存到文件。",
        sec(
            "modes",
            "同一份界面，三种运行方式",
            options(
                "运行方式",
                (
                    "dev",
                    code("ktpane dev") + p("启动系统窗口，监听前端和宿主。可调用已授权的原生能力。"),
                ),
                (
                    "preview",
                    code("ktpane preview")
                    + p(
                        "在浏览器打开终端显示的本机地址。桌面命令返回 Unavailable，仍能试用界面与应用内快捷键。"
                    ),
                ),
                (
                    "web",
                    code("ktpane web") + p("编译 Debug 前端到 build/ktpane/web/ 后退出，不启动服务。"),
                ),
            ),
            p("同一工程一次运行一个监听或构建任务。切换前先按 Ctrl+C。"),
        ),
        sec(
            "changes",
            "保存文件后会发生什么",
            options(
                "变更类型",
                *[
                    (k, code(line, "开发时间线") + p(desc))
                    for k, line, desc in [
                        (
                            "Kotlin",
                            "保存 → 编译 → 暂存 → 整页重载",
                            "试改 App.kt 的欢迎语。桌面进程保留，普通 remember 状态会随页面重建。",
                        ),
                        (
                            "静态文件",
                            "保存 → 检查上次 Debug 产物 → 同步 → 整页重载",
                            "只改 web-static/ 时可以复用有效的 Kotlin 链接结果。页面内存仍会重置。",
                        ),
                        (
                            "Rust 与权限",
                            "保存源码 → 等待正常关闭窗口 → 重启宿主",
                            "修改 Rust、权限或窗口配置后，CLI 会等待你关闭当前窗口。先保存文稿，再用窗口关闭按钮退出。Notes 里取消关闭会保留窗口和草稿。宿主重启不恢复页面快照，强制结束进程也无法保证触发关闭回调。",
                        ),
                        (
                            "编译错误",
                            "编译失败 → 保留上次页面 → 修正后重新编译",
                            "在已运行的窗口中试改错一个函数名。终端定位错误，改回后再次保存。首次编译失败时没有可保留的应用。",
                        ),
                    ]
                ],
            ),
            p(
                "反复修改应用文案或布局时，可以复用当前项目的 Kotlin/Wasm 编译器。首次构建仍走标准流程。在 webApp/src 中修改已有文件，看到 `ready (fast)` 表示本次已使用加速。新增文件、调整依赖和修改 UI 库时会自动调用标准构建。"
            ),
            code("ktpane dev --fast"),
            p(
                "首次准备链接缓存时会在后台预热。JVM 默认堆上限 1024 MiB，进程还会占用堆外内存。可用 `KTPANE_FAST_HEAP_MB` 和 `KTPANE_FAST_IDLE_SECS` 调整堆上限与空闲回收时间，默认空闲 180 秒退出。"
            ),
            p(
                "只想启动一次时关闭监听。终端的资源就绪时间与页面发出 `window.ktpaneReady` 的时间分别记录，均不能直接当作按键响应时间。"
            ),
            code("ktpane dev --no-watch"),
        ),
        sec(
            "snapshot",
            "只恢复登记的状态",
            p(
                "在应用模块新建 SearchBox.kt，使用与 App.kt 相同的包名。在主题内调用 `SearchBox()`。同页多份实例要分别指定唯一的键。"
            ),
            code("package dev.ktpane.app\n\n" + imports + "\n\n" + snapshot, "SearchBox.kt"),
            p(
                "开发客户端重载前把字符串写入当前标签页的 sessionStorage，新页读取后删除。组词期间返回 null 会延后刷新，客户端每 400 毫秒重试。不要登记密钥或敏感内容。"
            ),
            checks(
                "键入测试内容，改一行文案，确认自动刷新后搜索词还在。",
                "手动刷新后搜索词应重置。",
                "在 Notes 试选区方向和字号。滚动位置、撤销历史和临时拼音不会恢复。",
            ),
            links(("/templates/editor/", "试用 Notes"), ("/docs/input/", "测试输入法")),
        ),
    )
    cli(pages)
    input_lab(pages)
    delivery(pages)


def cli(pages):
    commands = [
        (
            "new",
            "创建项目",
            "new hello",
            "PATH [--template minimal|desktop|editor|showcase] [--id ID]",
            "生成独立工程，打印 Created、目录和后续命令。默认使用 minimal。",
            "目标非空或为符号链接时停止。使用新的空目录。",
        ),
        (
            "init",
            "接入已有模块",
            "init --module webApp",
            "[--module NAME] [--name NAME] [--id ID] [--dry-run]",
            "打印 Web module 和变更清单。原项目入口保留，重复接入无差异。",
            "未找到顶层 wasm-js/app，或同名宿主目录已存在。核对 project.yaml 与冲突路径。",
        ),
        (
            "add",
            "授予窗口权限",
            "add documents",
            "documents|clipboard|dialog [--dry-run]",
            "为本地 main 窗口补齐一组权限。重新构建后生效。",
            "宿主未声明命令时停止，先检查 src-tauri/build.rs 与框架版本。",
        ),
        (
            "upgrade",
            "升级框架",
            "upgrade",
            "[--dry-run]",
            "比较锁文件、本地文件和当前 CLI，列出保留与更新的路径。",
            "没有 ktpane.lock、快照未知、尝试降级或两边都改过同一文件时停止。先恢复原始基准再比较。",
        ),
        (
            "clean",
            "清理暂存目录",
            "clean",
            "[--dry-run]",
            "列出将移除的 Web 暂存目录。目录不存在时可无输出。",
            "缺少 project.yaml、暂存路径包含符号链接或运行中的任务占锁时，检查路径并先停止任务。",
        ),
        (
            "doctor",
            "诊断环境",
            "doctor",
            "[--build]",
            "输出工具版本、错误及警告计数。在工程内核对模块、框架快照和关闭权限。--build 还检查打包配置，启用打包时要求兼容的工具。",
            "工具缺失或版本过低时返回错误。修复 PATH 或切换工具链后重试。",
        ),
        (
            "web",
            "编译调试资源",
            "web",
            "无专用参数",
            "生成 build/ktpane/web/ 后退出。这里的资源供调试使用。",
            "Kotlin 构建或入口校验失败时检查模块、包装脚本和缺失的前端文件。",
        ),
        (
            "preview",
            "浏览器预览",
            "preview",
            "无专用参数",
            "在浏览器打开 Preview 后的本机地址，修改源码后自动刷新。",
            "首次编译失败时先用 ktpane web 定位问题。运行中编译失败会保留旧页面。",
        ),
        (
            "dev",
            "运行桌面窗口",
            "dev",
            "[--fast | --no-watch]",
            "启动宿主并监听修改。--fast 复用 Kotlin 编译器，--no-watch 只编译启动一次。两个选项互斥。",
            "编译器进程异常时自动回退，源码出错时保留上次页面。首次 Rust 构建失败时检查原生工具链。",
        ),
        (
            "build",
            "构建发行版",
            "build",
            "[--no-bundle]",
            "列出 Release binary。启用打包时还会打印本轮 Bundle 路径。",
            "没有 Tauri CLI 2 可改用 --no-bundle。打包失败时不要沿用目录中的旧包。",
        ),
    ]
    parts = []
    for name, title, example, args, success, failure in commands:
        command = "ktpane " + example
        control = code(command)
        if "--dry-run" in args:
            control = options(
                "执行方式", ("预检", code(command + " --dry-run")), ("应用变更", code(command))
            )
        elif name in ("dev", "build"):
            flags = ["--fast", "--no-watch"] if name == "dev" else ["--no-bundle"]
            control = options(
                "运行参数", ("默认", code(command)),
                *((opt, code(command + " " + opt)) for opt in flags),
            )
        parts.append(
            sec(
                name,
                f"ktpane {name} · {title}",
                f'<button type="button" class="kg-link" data-kg-hash="{name}" data-copy="">复制本节链接</button>',
                p(f"参数　`{args}`"),
                control,
                table(("结果", "说明"), ("成功", success), ("排错", failure)),
            )
        )
    add(
        pages,
        "/docs/cli/",
        "命令参考",
        "查找 Rust CLI 的十个子命令。示例中的目录与模块名可以替换，预检只列出变更。",
        sec(
            "usage-cli",
            "命令格式",
            p(
                "除 new 外，可用 `ktpane --project PATH 命令` 指定项目。new 直接接收目标路径。在同一工程切换任务前停止已有进程。命令失败会返回非零退出码。"
            ),
            code("ktpane --version\nktpane --help\nktpane new --help"),
            search("命令"),
        ),
        *parts,
    )


def input_lab(pages):
    add(
        pages,
        "/docs/input/",
        "中文输入与可访问性",
        "用同一套动作比较 Compose 与浏览器原生文本框。先核对组词和选区，再核对缩放、滚动后的候选位置。",
        sec(
            "compare",
            "并排输入",
            p(
                "点击加载真实 Wasm 示例，在两侧输入「石桥路 21 号」。连续拼音组词，在词尾选字，再选中中间两个字替换。试着用 Tab 和 Shift+Tab 穿过两栏。"
            ),
            """<div class="kg-lab" data-kg="ime">
<div class="kg-controls">
<label>输入类型<select data-kg="field"><option value="PaneTextArea">多行</option><option value="PaneTextField">单行</option></select></label>
<label>每栏宽度<select data-kg="width"><option value="0">自适应</option><option value="360">360 px</option><option value="640">640 px</option></select></label>
<label>显示缩放<select data-kg="zoom"><option value="1">100%</option><option value="1.25">125%</option><option value="1.5">150%</option><option value=".8">80%</option></select></label>
</div>
<div class="kg-pair">
<div><strong>Compose / Wasm</strong><div class="kg-scroll"><div class="kg-sized"><div data-kg="frame" class="kg-plane"></div></div></div></div>
<div><strong>浏览器原生输入</strong><div class="kg-scroll"><div class="kg-sized"><div class="kg-plane kg-native"><textarea aria-label="多行原生对照" placeholder="在此输入同一段文字"></textarea><input hidden aria-label="单行原生对照" placeholder="在此输入同一段文字"></div></div></div></div>
</div>
<div class="kg-actions"><button class="btn dark" data-kg="load">加载 Compose</button><button class="btn" data-kg="reset">复位尺寸</button></div>
<p class="kg-status" role="status" data-kg="load-status">按需加载，切换输入类型会重建左侧示例。</p>
<output data-kg="ime-status">原生栏 · 尚未输入</output></div>""",
            p(
                "宽度改变每栏的布局约束，显示缩放仅放大页面中的示例。两者均不代表操作系统缩放。原生栏只显示事件状态与选区偏移，不记录输入文字。"
            ),
            links(
                ("/components/text-field/", "单行用法与代码"),
                ("/components/text-area/", "多行用法与代码"),
            ),
        ),
        sec(
            "record",
            "记录本次测试",
            p(
                "系统候选窗由输入法控制，网页无法读取它在屏幕上的位置。请手工观察。以下记录只留在当前页面，复制时不含两栏输入的文稿。"
            ),
            """<div class="kg-lab" data-kg="report">
<div class="kg-controls"><label>系统与版本<input placeholder="例如 macOS 27"></label>
<label>输入法<input placeholder="例如系统拼音"></label><label>系统缩放<input placeholder="例如 125%"></label></div>"""
            + "".join(
                f'<label class="kg-evidence">{k}<select aria-label="{k}"><option>未测</option><option>两侧正常</option><option>仅 Compose 异常</option><option>仅原生异常</option><option>两侧异常</option></select></label>'
                for k in (
                    "拼音预编辑与取消",
                    "选词与替换选区",
                    "Tab 焦点与可见焦点",
                    "多行滚动后的候选位置",
                    "跨屏切换与缩放",
                )
            )
            + '<button class="btn" data-copy="">复制测试记录</button></div>',
            p(
                "再在源码仓库根目录运行桌面输入对照台。切换屏幕、滚动十行、拖动分隔条后重复相同动作，保持系统与输入法版本记录一致。"
            ),
            code("ktpane --project examples/ime-lab dev"),
        ),
        sec(
            "evidence",
            "已有输入记录",
            note(
                "macOS · Apple 芯片",
                "用户已在 Tauri 对照台确认 Compose 支持中文输入。该次手测没有完整的输入法与缩放记录，跨屏候选定位仍需复验。",
            ),
            p(
                "Chromium 的模拟组词可以检查提交和取消逻辑。Windows WebView2 与 Linux 桌面输入法仍需实机重复上述步骤。"
            ),
            links(MATRIX, ("/sdk/shortcuts/", "测试组词与快捷键")),
        ),
    )


def delivery(pages):
    add(
        pages,
        "/docs/build/",
        "构建与打包",
        "从应用目录构建当前平台的 Release。命令会输出实际文件路径，签名和分发资格需要分别检查。",
        sec(
            "target",
            "选择构建目标",
            code("ktpane doctor --build"),
            p("先核对当前项目的打包配置和工具。预检不编译工程，也不验证签名。"),
            '<div class="kg-controls">'
            + env_choice()
            + select("bundle", "输出", [("yes", "应用与打包产物"), ("no", "仅可执行文件")])
            + "</div>",
            '<div data-kg="build">' + code("ktpane build") + "</div>",
            '<p class="kg-text" data-kg="build-note" aria-live="polite">macOS 上默认生成 .app，需 Tauri CLI 2。</p>',
            '<div class="kg-path" data-kg="paths">src-tauri/target/release/notes<br>src-tauri/target/release/bundle/macos/notes.app</div>',
            p(
                "路径以 notes 工程和默认 Cargo 目录为例。配置了 target-dir、目标三元组或自定义包名时，以本次终端打印的 `Release binary` 与 `Bundle` 路径为准。"
            ),
            disclosure(
                "调整打包配置",
                p(
                    "模板启用 `src-tauri/tauri.conf.json` 的 `bundle.active`。可通过 `bundle.targets` 覆盖平台默认值。打包工具默认查找 cargo tauri，也接受 KTPANE_TAURI_CLI 指向 Tauri CLI 2。"
                )
                + code("cargo tauri --version\nktpane doctor"),
            ),
        ),
        sec(
            "release",
            "分清编译与分发",
            table(
                ("阶段", "本机检查"),
                ("Debug", "`ktpane web` 只准备调试前端。"),
                ("Release", "重新编译前端并校验入口、Wasm 和 Skiko 资源，Cargo 构建宿主。"),
                ("打包", "启用时再运行 Tauri 打包。只采用本次成功输出的文件。"),
                ("对外分发", "独立检查签名身份、证书与系统分发要求。macOS 临时签名不能证明已公证。"),
            ),
        ),
        sec(
            "offline",
            "断网复验 Notes",
            checks(
                "停止开发服务，断网后从本轮构建的应用启动。",
                "打开含中文、换行和 emoji 的 UTF-8 文本，取消一次另存并检查文稿。",
                "另存新文件，用系统编辑器重开核对内容。字体缺字与字节丢失要分开检查。",
                "如需交付安装包，在干净的目标环境另测安装、启动和卸载。",
            ),
            links(("/templates/editor/", "创建 Notes"), MATRIX),
        ),
    )

    add(
        pages,
        "/docs/upgrade/",
        "升级、清理与兼容",
        "升级对比框架源码，清理移除暂存资源。先停止当前项目的开发任务，保留一份可以恢复的完整副本。",
        sec(
            "preview-changes",
            "比较两种预检",
            options(
                "选择维护操作",
                (
                    "升级",
                    code("ktpane --version\nktpane upgrade --dry-run")
                    + p(
                        "使用新版 CLI 比较 ktpane.lock、本地文件和内置源码。新增文件标记 +，更新标记 ~。确认后执行正式命令。"
                    )
                    + disclosure(
                        "查看原始 1.0.0 升到 alpha 的差异示例",
                        code(
                            f"KtPane 1.0.0 → {VERSION}\n~ webApp/src/Main.kt\n+ webApp/composeResources/files/OFL-devanagari.txt\n+ webApp/composeResources/files/OFL-emoji.txt\n+ webApp/composeResources/files/noto-devanagari.woff2\n+ webApp/composeResources/files/noto-emoji.woff2\n~ web-static/ktpane.mjs\n~ ktpane.lock\nDry run. No files written.",
                            "输出示意 · 节选",
                        ),
                    )
                    + code("ktpane upgrade\nktpane doctor\nktpane dev"),
                ),
                (
                    "清理",
                    code("ktpane clean --dry-run")
                    + p(
                        "仅在暂存目录存在时显示。保留 Kotlin 缓存、Rust 产物、权限和源码。确认后清理，再重新编译调试资源。"
                    )
                    + disclosure(
                        "查看清理范围",
                        code(
                            "Would remove build/ktpane/web\nWould remove build/ktpane/web.next\nWould remove build/ktpane/web.previous",
                            "可能列出的目录",
                        ),
                    )
                    + code("ktpane clean\nktpane web"),
                ),
            ),
        ),
        sec(
            "owned",
            "哪些文件由框架管理",
            table(
                ("范围", "处理方式"),
                (
                    "SDK、UI、运行时脚本、宿主源码与测试、Rust 清单和锁文件、许可",
                    "只有框架一侧有改动时更新，本地单独修改会保留。",
                ),
                (
                    "App.kt、应用标识、窗口设置、权限、Kotlin 包装脚本与页面布局",
                    "原样保留。应用从 0.1.0 独立编号，模板后续修改需要手工合并。",
                ),
                (
                    "所选模块下的四份字体（简体中文、Emoji、符号、天城文）、四份 OFL 许可和预载入口",
                    "补齐资源，同名异内容先处理冲突。只迁移内容完全匹配旧模板的 Main.kt。自定义入口请对照新模板接入预载。",
                ),
                ("本地与框架对同一文件都有不同修改", "写入前停止，先人工对照。"),
            ),
        ),
        sec(
            "resolve",
            "遇到冲突时恢复",
            code(
                "ktpane: upgrade conflict in src-tauri/src/main.rs. Keep a copy of your edits and reconcile this file before retrying",
                "错误示例",
            ),
            p(
                "把当前宿主修改另存。在其他目录用原 CLI 生成同名基准项目，核对后将冲突文件恢复为旧版基准。重新预检，通过后升级，再逐项移回业务改动。若需回退，恢复整个工程副本和匹配版本的 CLI。"
            ),
            note(
                "保留 ktpane.lock",
                "同版本不同快照、来源未知或回退版本时会停止。不要编辑锁文件绕过检查。缺少原始锁文件时，可用新 CLI 创建独立项目再迁移应用。",
            ),
            links(("/docs/architecture/", "工程结构"), ("/sdk/custom-commands/", "保留自定义命令")),
        ),
    )

    platforms = [
        (
            "mac",
            "native",
            "macOS 27.2.1 · ARM64",
            "WKWebView",
            "CLI 与宿主",
            "开发与发行版",
            "中文已输入",
            "选择器待验",
            ".app",
            "本机临签",
            "同一开发进程在前端改动后再次更新系统标题。发布版读取最大化状态并设置标题。hello.app 和 notes.app 通过本地临时签名检查。",
            "在干净机器上安装，复验文件选择器、跨屏候选位置与正式签名、公证。",
        ),
        (
            "linux",
            "container",
            "Debian trixie · ARM64",
            "WebKitGTK 2.54.3",
            "CLI 与宿主",
            "Xvfb / Openbox",
            "系统输入法待验",
            "GTK 读写",
            "deb",
            "未验证",
            "在容器安装并断网运行 Notes，完成取消、另存、重开和卸载。带中文与 emoji 的文本字节一致。该包使用 macOS 生成的 Release Web 资源，在 Debian 编译宿主。Linux 另行运行 ktpane web 成功。",
            "用真实桌面复测中文输入、物理显示器、Wayland 和其他发行版。",
        ),
        (
            "win",
            "static",
            "Windows x64 · GNU 目标",
            "WebView2 待验",
            "CLI 静态检查",
            "未验证",
            "未验证",
            "未验证",
            "NSIS 待验",
            "未验证",
            "在 macOS 交叉执行 x86_64-pc-windows-gnu 目标的 cargo check，范围限 CLI 和测试代码。",
            "在 Windows 上使用 MSVC 编译，启动 WebView2，复测组词、文件占用、另存与安装卸载。",
        ),
    ]
    records = []
    for system, level, label, engine, *values in platforms:
        row = table(("WebView", "编译", "窗口", "输入", "文件", "打包", "签名"), (engine, *values[:6]))
        records.append(
            f'<article class="kg-platform" data-system="{system}" data-level="{level}"><h3>{label}</h3>{row}'
            + disclosure("2026-12-18 · 查看记录与复测项", p(values[6]) + note("复测", values[7]))
            + '<div class="kg-pending" hidden>'
            + note("待验项", values[7])
            + "</div></article>"
        )
    add(
        pages,
        "/docs/platforms/",
        "平台验证矩阵",
        "按系统、CPU 和验证方式查看 KtPane 1.0.0 的记录。未验证的项目不代表支持或不支持。",
        sec(
            "matrix",
            "查找验证记录",
            '<div class="kg-controls">'
            + select("os-filter", "系统与架构", [("", "全部系统"), *SYSTEMS])
            + select(
                "level",
                "验证环境",
                [
                    ("", "全部环境"),
                    ("native", "本机"),
                    ("container", "容器"),
                    ("static", "静态检查"),
                    ("pending", "只看待验项"),
                ],
            )
            + '</div><p class="kg-empty" hidden role="status">该组合暂无记录，请切换验证环境。</p>',
            *records,
        ),
        sec(
            "browser",
            "浏览器与系统窗口",
            p(
                "Chromium 中的 Wasm 测试覆盖界面、分栏、选区和开发草稿恢复。浏览器里的 Tauri 测试使用模拟接口。要验证系统文件选择器、IME 候选窗或签名，请使用目标系统的原生窗口。"
            ),
            links(
                ("/docs/input/", "记录输入法表现"),
                ("/docs/build/", "离线复验"),
                ("/sdk/documents/", "检查文件读写"),
            ),
        ),
    )


def templates(pages):
    count = len(re.findall(r'Control\("(\w+)",', read("templates/showcase/webApp/src/App.kt")))
    if not count:
        raise ValueError("Cannot find Showcase components")
    selector = select(
        "template", "应用模板", [(key, f"{title} · {key}") for key, (_, title, _) in TEMPLATES.items()]
    )
    add(
        pages,
        "/templates/",
        "模板概览",
        "从空白应用、三栏工作区或 Notes 文本编辑器起步。也可以从源码运行 Fieldnotes 和 Studio 两套本地示例。",
        sec(
            "create",
            "生成创建命令",
            '<div class="kg-controls">'
            + selector
            + """
<label>应用目录名<input data-kg="project" value="hello" autocapitalize="none" spellcheck="false" aria-describedby="kg-validate"></label>
<label>应用 ID（可选）<input data-kg="id" placeholder="dev.example.hello" autocapitalize="none" spellcheck="false" aria-describedby="kg-validate"></label></div>
<p class="kg-status" id="kg-validate" role="status">默认使用 minimal。请在新目录或空目录创建。</p>
<div data-kg="create">"""
            + code("ktpane new hello\ncd hello\nktpane dev")
            + "</div>",
            p(
                "目录名使用 1–64 位小写英文字母、数字和连字符，以字母开头，不能以连字符结尾。ID 使用反向域名。此处只生成命令，不会在设备上创建文件。"
            ),
            links(("/docs/quick-start/", "安装 CLI"), ("/templates/minimal/", "查看所选模板")),
        ),
        sec(
            "starters",
            "比较启动工程",
            cards([
                (f"/templates/{key}/", title, desc)
                for key, (_, title, desc) in TEMPLATES.items() if key != "showcase"
            ]),
            table(
                ("模板", "浏览器预览", "本地主窗口权限"),
                ("`minimal`", "输入标题并查看无宿主提示", "窗口和事件"),
                ("`desktop`", "拖动工作区，切换主题和字号", "窗口和事件"),
                ("`editor`", "编辑草稿和选区", "窗口、事件与 documents"),
            ),
            p(
                "工程入口均为 `webApp/src/App.kt`。在本机用 ktpane preview 体验界面，系统功能使用 ktpane dev。"
            ),
            links(("/components/", "浏览组件与用法"), ACCESS),
        ),
        sec(
            "offline",
            "可选的离线示例",
            p(f"Showcase 包含 {count} 个组件的综合示例，启用窗口和事件权限。需要在目标系统复测 WebView 行为时，可用 `--template showcase` 建立本地对照。"),
            links(("/templates/showcase/", "创建离线 Showcase")),
        ),
        sec(
            "workbench",
            "在桌面窗口中体验 Fieldnotes 和 Studio",
            p(
                "这两份示例位于源码仓库的 `examples/workbench/`，由脚本基于 minimal 生成。"
                "在仓库根目录编译 CLI，再选择一个示例。两者都要运行时，请分别打开终端。目标目录必须尚不存在，首次构建需要下载依赖。"
            ),
            code("cargo build --locked"),
            options(
                "本地工作台",
                (
                    "Fieldnotes · 动态流",
                    p("在「本机中继」打开「中继与身份」并投递 12 条动态。点击新消息提示，切换作者后返回。回复时输入 @ 选择同名成员，发送后点提及核对身份。签名文字通过本机 WebSocket 收发。媒体预览与发帖分开。")
                    + p("打开「工作台设置」→「常规 · 媒体」，将「自动加载媒体文件」从「始终」改为「从不」。在含两张图片的动态里点「显示 2 项媒体内容」，再进入详情单独确认。只有当前页面的这条动态会展开。设置保存在本机，手动展开状态不跨重启。")
                    + p("正文图片与视频分别限制 HTTPS 来源。自动加载或手动显示时，工作台会向允许的来源请求媒体。视频支持以 .mp4 或 .webm 结尾的直链，默认静音。「视频自动播放」默认开启，「视频循环播放」默认关闭。下方组件示例仅使用随包资源。")
                    + links(("/components/deferred-content/", "按需显示内容"), ("/components/media-gallery/", "等高图片集"),
                            ("/components/video-preview/#example-3", "双片预览"))
                    + code(workbench_commands("feed"))
                    + links(("/components/aspect-ratio/#example-3", "异步封面"), ("/components/prompt/#example-3", "同名候选")),
                ),
                (
                    "Studio · 会话",
                    p("在 macOS 安装匹配版本的 DeepSeek Harness 后，新建会话并输入 @Notes，选择第二份同名文件。发送后打开「收件箱」核对路径与内容。本机 dsh 进程将请求发给隔离的测试服务，回答可核对文件内容。此路径不请求外部模型。回放和模拟审批单独展示。")
                    + code(workbench_commands("chat"))
                    + links(("/components/message-scroller/#example-3", "跟随长回复"), ("/components/trace/#example-3", "保持展开状态")),
                ),
            ),
            p(
                "以上为 macOS 和 Linux 命令。再次打开已有示例时，只需运行对应的最后一行。"
                "Fieldnotes 的本地主窗口新增 `allow-feed-relay`、`allow-feed-watch`、`allow-feed-unwatch` 和 `allow-feed-open-url`。仅在允许联网获取摘要后，链接预览才会把完整网址交给 scout.jumble.social。"
                "Studio 新增 `allow-studio-submit`、`allow-studio-inbox`、`allow-replay-steps`、`allow-studio-watch`、"
                "`allow-studio-unwatch`、`allow-studio-start` 和 `allow-studio-runs`。"
                "测试身份仅用于本机，密钥未加密，请勿导入个人密钥或使用保密内容。"
            ),
        ),
    )

    contents = {
        "minimal": (
            "修改系统标题",
            checks(
                "运行 dev，输入「我的第一扇窗口」。",
                "点击 Set window title，确认系统标题栏发生变化，界面显示 Title updated。",
                "停止 dev，运行 ktpane preview，重复操作。页面会提示切换到桌面窗口。",
            ),
            "应用用 rememberTextFieldState 保存输入，按钮在协程内调用 KtPane.window.setTitle。默认权限已允许本地主窗口改标题。浏览器中调用会返回 Unavailable。",
            [("/sdk/window/", "窗口控制"), ("/components/text-field/", "输入框示例")],
        ),
        "desktop": (
            "调整三栏工作区",
            checks(
                "在较宽的窗口中编辑正文，右栏应同步显示内容。",
                "按 A+、A- 调整预览字号。拖动分隔条，继续在原位置输入。",
                "缩窄窗口，观察预览栏和导航栏收起。恢复宽度，切换深色主题并重置布局。",
            ),
            "从 App.kt 的 PaneScaffold 开始。中栏的输入和右栏预览共用 draft，在切换尺寸时保留状态。可将 navigation 换成项目目录、details 换成属性面板。浏览器里只能预览界面，修改系统标题需要 dev。",
            [
                ("/layouts/workspace/", "三栏布局实验"),
                ("/blocks/file-explorer/", "文件工作区区块"),
                ("/themes/builder/", "调色与导出"),
            ],
        ),
        "editor": (
            "验证未保存的草稿",
            checks(
                "输入「旅行清单」并另起一行，观察标题的未保存标记。",
                "选另存为并取消，确认草稿仍在。再另存到新的测试文件，用另一个编辑器核对内容。",
                "重新打开，追加一行，尝试关闭。选择取消应回到草稿。",
                "在有本地副本的前提下，再试放弃修改与正常关闭。",
            ),
            "创建时已为本地 main 窗口启用 documents。打开与另存需要系统选择器。浏览器可测试编辑、主题和开发刷新，不能验证原生选择器。Debian ARM64 容器已执行真实 GTK 读写，macOS 系统选择器和 Windows 桌面仍待实测。",
            [
                ("/sdk/documents/", "文档读写"),
                ("/blocks/editor-preview/", "编辑与预览"),
                ("/docs/development/#snapshot", "恢复开发草稿"),
            ],
        ),
        "showcase": (
            f"体验 {count} 个组件",
            links(("/components/", "在官网查找组件与代码"))
            + checks(
                "搜索 PaneButton，切换网格与列表，进入详情。",
                "点击主按钮，切换启用状态。展开导入并复制 Kotlin 用法。",
                "切换到分栏页，改变窗口宽度并观察布局。",
            ),
            "官网目录提供综合示例、最小用法和分场景代码。Showcase 只包含综合示例，供离线演示和桌面回归，对应官网每个组件的首个预览。修改示例时同时查看 webApp/src/ 下的 ExamplePage.kt 和各组 Examples.kt。",
            [("/components/", "浏览组件"), ("/layouts/split/", "双栏布局")],
        ),
    }
    for key, (name, title, desc) in TEMPLATES.items():
        subtitle, body, extra, related = contents[key]
        footer = "保留 Main.kt 的启动逻辑、模块声明、SDK 和 UI。"
        if key == "showcase":
            footer += "工作台依赖同目录的示例文件和构建产生的示例资源，单独复制 App.kt 不能重建目录。"
        add(
            pages,
            f"/templates/{key}/",
            title,
            desc,
            sec(
                "new-project",
                f"从 {key} 启动",
                code(f"{template_command(key)}\ncd {name}\nktpane dev"),
                p(
                    "先在应用父目录运行。切换到浏览器时按 Ctrl+C 退出当前任务，再从应用目录执行 `ktpane preview`。"
                ),
                links(("/docs/quick-start/", "安装 CLI"), ENV),
            ),
            sec("try", subtitle, body, p(extra), links(*related)),
            sec(
                "source",
                "从 App.kt 开始修改",
                p("模板创建后，先改 `webApp/src/App.kt` 中的文案和内容。" + footer),
                code(
                    f"{name}/\n  project.yaml\n  webApp/src/App.kt\n  webApp/src/Main.kt\n  ktpane-ui/\n  ktpane-sdk/\n  src-tauri/capabilities/main.json",
                    "工程结构 · 节选",
                ),
                disclosure("查看应用源码 · webApp/src/App.kt", code(app_source(key, name), "App.kt")),
                links(("/docs/architecture/", "完整目录说明"), ("/docs/build/", "构建发行版")),
            ),
        )


SDK_TOPICS = {
    "getting-started": (
        "连接 Tauri",
        "用 KtPane.isDesktop 判断运行环境，在 Compose 协程中修改窗口标题。",
    ),
    "results": ("返回值与失败处理", "用 DesktopResult 区分成功、用户取消、无桌面连接、拒绝与其他错误。"),
    "permissions": ("权限与预检", "对比本地主窗口的授权清单，用 ktpane add 按需启用能力。"),
    "window": ("窗口控制", "使用 KtPane.window 设置标题和尺寸，切换全屏，并在关闭前保护草稿。"),
    "documents": ("文档读写", "使用 KtPane.documents 打开 UTF-8 文本，另存草稿并处理取消和失败。"),
    "clipboard": ("剪贴板", "在用户主动操作后调用 KtPane.clipboard，读写纯文本并处理不支持的内容。"),
    "dialog": ("原生对话框", "用 KtPane.dialog 显示系统消息或确认框，区分否与取消。"),
    "events": ("事件与生命周期", "订阅窗口的尺寸、焦点、关闭请求以及 KtPane.events 的字符串通知。"),
    "shortcuts": (
        "应用内快捷键",
        "通过 KtPane.shortcuts 匹配当前页面收到的按键，保留输入法和系统的按键处理。",
    ),
    "custom-commands": (
        "扩展 Rust 命令",
        "把 inspect_text 注册到本地 Tauri 宿主，在 Kotlin 中接收结构化结果。",
    ),
}
IMPORTS = """import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane"""
CAPS = {
    "documents": ["allow-ktpane-open-text", "allow-ktpane-save-text-as"],
    "clipboard": ["allow-ktpane-read-text", "allow-ktpane-write-text"],
    "dialog": ["allow-ktpane-message", "allow-ktpane-confirm"],
}
RESULT_CASES = [
    ("成功", "Ok(value)", "显示已保存的文件名。只在草稿仍与写入快照一致时清除未保存标记。"),
    ("取消", "Cancelled", "用户关闭了选择器。保留草稿，不显示错误。"),
    ("无宿主", "Unavailable", "在浏览器提供复制或预览选项，需要系统选择器时改用 ktpane dev。"),
    ("拒绝", "Denied", "保留草稿。检查当前窗口权限与目标文件的写入权限。"),
    ("失败", "Failed(message)", "保留草稿并允许重试。不要把正文或底层 IPC 错误写入日志。"),
]


def cases(*rows):
    return options("模拟结果", *((label, note(f"模拟 · {state}", msg)) for label, state, msg in rows))


def sdk_page(pages, key, *body):
    add(pages, "/sdk/" + key + "/", *SDK_TOPICS[key], *body)


def enable(capability):
    return sec(
        "grant",
        "准备本地主窗口",
        p(f"在应用目录检查 {capability} 授权。先核对预检结果，再执行第二组命令。已有权限会显示无变更。"),
        code(f"ktpane add {capability} --dry-run"),
        code(f"ktpane add {capability}\nktpane dev"),
        p("已有任务请先退出。宿主重新构建后权限生效。浏览器里的原生命令仍返回 Unavailable。"),
        links(ACCESS, RESULTS, MATRIX),
    )


def sdk(pages):
    add(
        pages,
        "/sdk/",
        "桌面 SDK 概览",
        "Kotlin 通过本地 ktpane-sdk 模块访问 Tauri 2。默认开放本地主窗口控制与事件监听，文件、剪贴板和系统对话框按需授权。",
        sec(
            "connect",
            "判断当前环境",
            options(
                "运行环境",
                (
                    "桌面",
                    code("ktpane dev")
                    + p(
                        "在生成的应用根目录运行。KtPane.isDesktop 为 true 表示有桌面连接。实际调用仍可能因权限、取消或系统错误失败。"
                    ),
                ),
                (
                    "浏览器",
                    code("ktpane preview")
                    + p(
                        "系统调用返回 Unavailable，原生事件订阅提供可安全调用的空取消函数。页面快捷键仍能使用。"
                    ),
                ),
            ),
            code(source_block("docs/sdk.md", "kotlin", "fun updateTitle"), "Kotlin · 挂起函数"),
            links(("/sdk/getting-started/", "运行完整示例"), RESULTS, ACCESS),
        ),
        sec(
            "topics",
            "按任务查找",
            search("能力"),
            cards([(f"/sdk/{key}/", title, desc) for key, (title, desc) in SDK_TOPICS.items()]),
        ),
        sec(
            "security",
            "启用可选权限",
            p("在工程内先复制需要的预检命令。editor 已启用 documents。"),
            options(
                "权限",
                *(
                    (
                        name,
                        code(f"ktpane add {name} --dry-run")
                        + links((f"/sdk/{name}/", "查看授权与调用")),
                    )
                    for name in CAPS
                ),
            ),
            links(MATRIX, ("/templates/", "选用模板")),
        ),
    )

    sdk_page(
        pages,
        "getting-started",
        sec(
            "create",
            "运行一次完整调用",
            code("ktpane new journal\ncd journal"),
            table(
                ("命令", "点击 Set window title 后"),
                ("`ktpane preview`", "提示使用 ktpane dev，系统标题不变。"),
                ("`ktpane dev`", "有授权时标题栏改为输入的内容，界面显示 Title updated。"),
            ),
            options("启动方式", ("桌面", code("ktpane dev")), ("浏览器", code("ktpane preview"))),
            p(
                "两次运行之间按 Ctrl+C。打开项目 `webApp/module.yaml`，确认 dependencies 已包含 `../ktpane-sdk` 和 `../ktpane-ui`。"
            ),
        ),
        sec(
            "call",
            "从按钮启动协程",
            p(
                "下面是 journal 工程完整的 App.kt。按钮在 Compose 协程中调用 SDK，SDK 通过 IPC 等待 Tauri 的结果，随后更新页面提示。"
            ),
            code(app_source("minimal", "journal"), "webApp/src/App.kt"),
        ),
        sec(
            "connection",
            "区分连接与授权",
            code(
                IMPORTS
                + """

suspend fun renameWindow(title: String): DesktopResult<Unit> {
    if (!KtPane.isDesktop) return DesktopResult.Unavailable
    return KtPane.window.setTitle(title)
}""",
                "Kotlin",
            ),
            p(
                "isDesktop 只反映是否检测到宿主。不要据此假定文件、剪贴板或对话框可用。事件和快捷键注册则立即返回取消函数，在 DisposableEffect 的 onDispose 中调用。"
            ),
            links(RESULTS, ACCESS, ("/sdk/events/", "订阅与清理")),
        ),
    )

    sdk_page(
        pages,
        "results",
        sec(
            "branches",
            "试选一次保存结果",
            p("以下用固定的草稿状态演示各分支，不会打开文件或发出权限请求。"),
            cases(*RESULT_CASES),
        ),
        sec(
            "when",
            "用 when 处理五种状态",
            p(
                "在 editor 模板或已授权 documents 的应用中，把函数放入 Kotlin 文件，由保存按钮的协程调用。"
            ),
            code(IMPORTS + "\n\n" + source_block("docs/sdk.md", "kotlin", "fun saveDraft"), "Kotlin"),
            p(
                "在 ktpane dev 里用测试文件分别完成另存和取消。再停掉 dev，用 ktpane preview 比较无宿主路径。"
            ),
            links(("/sdk/documents/", "另存与快照"), ACCESS),
        ),
    )

    policy = json.loads(read("templates/base/src-tauri/capabilities/main.json"))
    sdk_page(
        pages,
        "permissions",
        sec(
            "diff",
            "对比 main 窗口的权限",
            '<div class="kg-controls">'
            + select("starter", "起始模板", [(k, v[1]) for k, v in TEMPLATES.items()])
            + select("grant", "授权能力", [(k, SDK_TOPICS[k][0] + " · " + k) for k in CAPS])
            + "</div>",
            f'<div data-kg="grants" data-capabilities="{escape(json.dumps(CAPS))}" data-base="{escape(json.dumps(policy))}">',
            '<p role="status" class="kg-status"></p>',
            '<div class="kg-pair">'
            + code(json.dumps(policy, indent=2), "原配置")
            + code(json.dumps(policy, indent=2), "应用后")
            + "</div>",
            code("ktpane add documents --dry-run", "第一步 · 查看差异"),
            code("ktpane add documents\nktpane dev", "第二步 · 修改并启动"),
            "</div>",
        ),
        sec(
            "scope",
            "确认授权边界",
            p(
                "上方从模板的 `src-tauri/capabilities/main.json` 生成对照。只有 editor 预置 documents。add 会补齐整组权限，只需单一操作时可在权限文件里手工收窄范围。"
            ),
            p(
                "预检不写文件。重启宿主后测试对应操作。未授权时 SDK 可能返回 Denied，先检查本地主窗口，再核对系统访问限制。普通浏览器预览始终缺少 Tauri 连接。"
            ),
            disclosure(
                "为什么添加失败",
                p(
                    "检查 ktpane.toml 和宿主 build.rs 中是否已有对应命令。遇到窗口范围冲突或命令缺失时先对照模板，不要向远端页面开放本地权限。"
                ),
            ),
            links(*[(f"/sdk/{k}/", SDK_TOPICS[k][0]) for k in CAPS]),
        ),
    )
    native(pages)
    interactions(pages)


def native(pages):
    window_actions = [
        ("标题", 'setTitle("项目笔记")', "项目笔记"),
        ("尺寸", "setSize(820, 540)", "820 × 540"),
        ("最小化", "minimize()", "已最小化"),
        ("最大化", "maximize()", "已最大化"),
        ("全屏", "setFullscreen(true)", "已进入全屏"),
        ("恢复", "setFullscreen(false)", "已退出全屏"),
        ("关闭请求", "close()", "保存更改后再关闭？"),
    ]
    previews = []
    for title, action, result in window_actions:
        mock = f'<div class="kg-window"><div class="kg-demo"><b>{result}</b><small>网页示意 · {title}</small></div></div>'
        if title == "关闭请求":
            mock = """<div class="kg-window"><div class="kg-demo" data-kg="close"><b role="status">保存更改后再关闭？</b>
<div class="kg-actions"><button class="btn" type="button">继续编辑</button><button class="btn" type="button">放弃并关闭</button></div>
<button class="btn" type="button" hidden>再次模拟关闭请求</button></div></div>"""
        previews.append(
            (
                title,
                mock
                + code(
                    IMPORTS + f"\n\nsuspend fun applyWindowChange() = KtPane.window.{action}", "Kotlin"
                ),
            )
        )
    sdk_page(
        pages,
        "window",
        sec(
            "controls",
            "选择窗口动作",
            p(
                "网页示意只展示操作意图，不会控制当前浏览器。在本地 minimal 工程里，用按钮的协程调用下方函数，检查返回值和系统窗口。默认 main 窗口已授权。"
            ),
            options("窗口动作", *previews),
        ),
        sec(
            "methods",
            "尺寸与窗口状态",
            table(
                ("KtPane.window", "行为"),
                ("`setTitle(title)`", "更新标题，含控制字符时失败。"),
                (
                    "`setSize(width, height)`、`center()`",
                    "尺寸用正整数逻辑像素，受系统与窗口最小值限制。center 单独执行居中。",
                ),
                ("`minimize()`、`unminimize()`", "最小化与恢复。"),
                ("`maximize()`、`unmaximize()`、`toggleMaximize()`", "控制最大化，与全屏分开。"),
                ("`isMaximized()`、`isFullscreen()`", "成功时返回 Ok(Boolean)。系统可能限制状态切换。"),
                ("`setFullscreen(enabled)`", "传 true 进入，传 false 退出全屏。"),
            ),
            p(
                "用 ktpane dev 在桌面运行，先试修改标题，再调用 setSize 并监听 onResized。高分屏上的事件像素可能大于请求的逻辑尺寸。浏览器中返回 Unavailable。"
            ),
        ),
        sec(
            "close",
            "在关闭前保护草稿",
            p(
                "close() 发起可拦截的请求。用 watchCloseRequests 确认监听成功后再依赖关闭保护。监听失败时应提示用户手动保存并检查权限。取消时继续编辑，保存成功或明确放弃后再调用 destroy()。回调中再次调用 close() 会重复触发请求。"
            ),
            links(("/blocks/unsaved-changes/", "未保存确认"), ("/sdk/events/", "监听与取消"), RESULTS),
        ),
    )

    sdk_page(
        pages,
        "documents",
        sec(
            "scenarios",
            "另存一份草稿",
            p(
                "以下均为网页模拟。文档由系统选择器指定，应用只能给出建议文件名。打开返回文件名和正文，保存仅返回实际文件名。"
            ),
            cases(
                RESULT_CASES[0],
                RESULT_CASES[1],
                RESULT_CASES[3],
                ("超限", "Failed", "8,388,609 字节超出限制。宿主在弹出保存对话框前返回失败。"),
                RESULT_CASES[2],
            ),
            table(
                ("正文", "UTF-8 字节数", "大小检查"),
                ("旅行清单", "12", "通过"),
                ("8 MiB", "8,388,608", "通过"),
                ("多一个字节", "8,388,609", "失败"),
            ),
            p(
                "普通 UTF-8 文本会保留换行。拒绝符号链接、空白文件名、单独的点或双点、路径分隔符、冒号和控制字符。每次另存都需再次选择目标。"
            ),
        ),
        enable("documents"),
        sec(
            "example",
            "打开与保存",
            p(
                "在按钮的协程里调用。保存前取一份不可变正文快照，等待选择器期间允许继续编辑。只在写入成功且当前正文仍等于快照时清除未保存标记。"
            ),
            code(
                IMPORTS
                + """

suspend fun openNote() = KtPane.documents.openText()

suspend fun saveNote(snapshot: String, current: () -> String): String =
    when (val result = KtPane.documents.saveTextAs("旅行清单.txt", snapshot)) {
        is DesktopResult.Ok -> if (current() == snapshot) {
            "已保存到 ${result.value.name}"
        } else {
            "旧版本已保存，仍有未保存修改"
        }
        DesktopResult.Cancelled -> "保留当前草稿"
        DesktopResult.Unavailable -> "请在桌面版保存"
        DesktopResult.Denied -> "没有写入权限"
        is DesktopResult.Failed -> "写入失败，请重试"
    }""",
                "Kotlin",
            ),
            p(
                "宿主先写同目录临时文件，检查完成后再替换。此过程无法阻止其他程序同时改写文件，协同编辑需要额外处理。"
            ),
        ),
        sec(
            "notes",
            "用 Notes 复验",
            code("ktpane new notes --template editor\ncd notes\nktpane dev"),
            checks(
                "新建测试草稿，执行另存后取消。",
                "另存到新文件，修改一行并核对未保存标记。",
                "用另一份测试文件验证打开和取消关闭。",
            ),
            p("Debian 容器已经验证 GTK 文件选择器。macOS 系统选择器与 Windows 实机需要独立复测。"),
            links(("/templates/editor/#source", "复制 Notes 源码"), ("/docs/build/", "检查离线运行")),
        ),
    )

    sdk_page(
        pages,
        "clipboard",
        sec(
            "text",
            "处理剪贴板内容",
            p(
                "这里用固定内容演示。网页只在你点击复制代码时写入浏览器剪贴板，不会自动读取任何系统内容。"
            ),
            cases(
                ("普通文本", "Ok", "读取到「旅行清单」，由用户决定是否插入草稿。"),
                ("空白文本", "Ok", "收到空格或空字符串时，先判断是否有可插入的内容。"),
                ("没有文本", "Failed", "仅含图片等非文本内容时，提示用户复制纯文本。"),
                ("无权限", "Denied", "检查本地 main 窗口的 clipboard 权限。"),
                RESULT_CASES[2],
            ),
        ),
        enable("clipboard"),
        sec(
            "calls",
            "由用户触发读写",
            code(
                IMPORTS
                + """

suspend fun copyList() = KtPane.clipboard.writeText("旅行清单")

suspend fun pasteList(insert: (String) -> Unit): String =
    when (val r = KtPane.clipboard.readText()) {
        is DesktopResult.Ok -> if (r.value.isBlank()) "内容为空" else {
            insert(r.value)
            "已粘贴"
        }
        DesktopResult.Unavailable -> "请在桌面端粘贴"
        DesktopResult.Denied -> "未获授权"
        DesktopResult.Cancelled -> "已取消"
        is DesktopResult.Failed -> "没有可用文本或读取失败"
    }""",
                "Kotlin",
            ),
            p(
                "在桌面工程放两个按钮，由协程分别调用 copyList 与 pasteList。测试写入会替换原剪贴板，请先保留重要内容。文本限 8 MiB 且不能包含 NUL。不要记录剪贴板原文。"
            ),
            checks(
                "点击复制，在系统编辑器里粘贴，核对「旅行清单」。",
                "复制一张仅有图像的数据，再点应用内的粘贴按钮，确认原文没有被清空。",
            ),
        ),
    )

    sdk_page(
        pages,
        "dialog",
        sec(
            "decision",
            "选择对话框类型",
            p(
                "让操作系统展示简短提示或标准确认时使用原生对话框。需要在内容中放置输入框、自定义布局或在浏览器测试完整流程时，使用 Compose 的 PaneDialog。"
            ),
            cases(
                ("是", "Ok(true)", "执行确认动作。"),
                ("否", "Ok(false)", "用户已明确否决本次操作。"),
                ("取消", "Cancelled", "保留当前状态并回到原界面。"),
            ),
            p("上方为返回值模拟。系统对话框的外观、按钮文字和顺序取决于当前平台。"),
        ),
        enable("dialog"),
        sec(
            "types",
            "在按钮回调里打开",
            options(
                "对话框类型",
                (
                    "原生确认",
                    code(
                        IMPORTS
                        + """

suspend fun confirmExport(): String =
    when (val r = KtPane.dialog.confirm("导出", "导出这份清单？")) {
        is DesktopResult.Ok -> if (r.value) "确认导出" else "拒绝导出"
        DesktopResult.Cancelled -> "已取消"
        DesktopResult.Unavailable -> "请打开桌面版"
        DesktopResult.Denied -> "没有对话框权限"
        is DesktopResult.Failed -> "暂时无法显示，请重试"
    }""",
                        "Kotlin",
                    ),
                ),
                (
                    "原生提示",
                    code(
                        IMPORTS
                        + '\n\nsuspend fun showDone() = KtPane.dialog.message("导出", "清单已导出")',
                        "Kotlin",
                    ),
                ),
                (
                    "应用内确认",
                    p("此处只需要项目内的 ktpane-ui 模块，无需 dialog 原生权限。")
                    + code(
                        """import androidx.compose.runtime.Composable
import dev.ktpane.ui.*

@Composable
fun ExportDialog(onCancel: () -> Unit, onExport: () -> Unit) {
    PaneDialog("导出", onDismissRequest = onCancel, actions = {
        PaneButton("取消", onClick = onCancel)
        PaneButton("导出", onClick = onExport)
    }) { PaneText("导出这份清单？") }
}""",
                        "Kotlin",
                    ),
                ),
            ),
            p(
                "用 dev 打开窗口，将 confirmExport 接到按钮协程。依次选择是、否与取消，检查三种不同结果。原生标题限 512 字节且不含控制字符，消息限 64 KiB 且不含 NUL。系统文件选择器和原生对话框共用并发限制，已有请求时新请求会失败。"
            ),
            links(("/components/dialog/", "运行 PaneDialog 交互示例")),
        ),
    )


def interactions(pages):
    sdk_page(
        pages,
        "events",
        sec(
            "stream",
            "订阅与停止",
            p(
                "网页模拟只记录点击产生的事件。先发送一次尺寸，再取消订阅并发送焦点变化，观察日志是否停止。重新订阅只接收之后的消息。"
            ),
            """<div class="kg-lab" data-kg="events"><div class="kg-actions"><button class="btn dark" data-kg="subscription" aria-pressed="true">取消订阅</button>
<button class="btn" data-event="onResized · 1640 × 1080 px">改变尺寸</button><button class="btn" data-event="onFocusChanged · false">窗口失焦</button>
<button class="btn" data-event="ktpane:title-changed · 旅行清单">标题消息</button><button class="btn" data-event="onCloseRequested · 等待确认">请求关闭</button></div>
<p role="status" class="kg-status">模拟 · 已订阅</p><ol aria-label="模拟事件日志" aria-live="polite"></ol></div>""",
            p(
                "setSize(820, 540) 请求逻辑像素。在 2 倍缩放、没有其他约束时，onResized 可报告 1640 × 1080 物理像素。焦点事件对应系统窗口的激活状态。"
            ),
        ),
        sec(
            "listen",
            "让订阅跟随页面",
            code(source_block("docs/sdk.md", "kotlin", "fun ObserveWindow"), "Kotlin"),
            p(
                "默认 main 已允许监听事件。在 minimal 的 App 内调用 `ObserveWindow { message = it }`，执行 ktpane dev，切换系统窗口、调整大小，再点改标题。浏览器里订阅返回可以安全调用的空函数。"
            ),
            p(
                "宿主异步注册监听器，事件没有历史回放。SDK 在取消时立即屏蔽回调，重复取消是安全的。离开页面时清理注册，避免多次监听同一动作。"
            ),
            disclosure(
                "拦截原生关闭请求",
                code(
                    """import androidx.compose.runtime.*
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane

@Composable
fun ConfirmClose(onStatus: (DesktopResult<Unit>) -> Unit, askUser: () -> Unit) {
    val status by rememberUpdatedState(onStatus)
    val latest by rememberUpdatedState(askUser)
    DisposableEffect(Unit) {
        val stop = KtPane.window.watchCloseRequests({ status(it) }) { latest() }
        onDispose { stop() }
    }
}""",
                    "Kotlin",
                )
                + p(
                    "旧入口 `onCloseRequested` 仍可用。新入口的 onStatus 会报告监听成功、未授权或失败，浏览器中返回 Unavailable。监听成功并不意味着有销毁权限。用户取消时保留草稿，保存成功或明确放弃后再从协程调用 KtPane.window.destroy() 并检查结果。"
                ),
            ),
        ),
        sec(
            "send",
            "从 Rust 发送消息",
            code(source_block("docs/sdk.md", "rust", "report_progress"), "Rust"),
            code(
                source_block("docs/sdk.md", "kotlin", "notes:progress"),
                "Kotlin · 在 DisposableEffect 内注册",
            ),
            p(
                "在 DisposableEffect 末尾用 `onDispose { stop() }` 取消。事件名可包含英文字母、数字与 `_ : / -`，保留 tauri:// 前缀。onMessage 仅交付字符串。调用是否成功仍应以命令返回值为准。"
            ),
            links(("/sdk/window/#close", "处理关闭"), ("/sdk/custom-commands/", "注册命令")),
        ),
    )

    shortcut = (
        source_block("docs/sdk.md", "kotlin", "fun SaveShortcut")
        .replace("SaveShortcut", "CheckShortcut")
        .replace("onSave", "onTrigger")
        .replace('"s"', '"Enter"')
    )
    sdk_page(
        pages,
        "shortcuts",
        sec(
            "practice",
            "试按组合键",
            p(
                "网页练习复现 SDK 的按键条件，只监听下面的练习区。选择平台，聚焦输入框或按钮后按所示组合键。输入拼音时先试回车选词，再试长按组合键。"
            ),
            """<div class="kg-lab" data-kg="keys">
<div class="kg-controls"><label>修饰键<select data-kg="mod"><option value="meta">macOS · ⌘</option><option value="ctrl">其他平台 · Ctrl</option></select></label>
<label>练习输入框<input placeholder="尝试拼音组词" autocomplete="off"></label></div>
<div class="kg-actions"><button class="btn" data-kg="target">聚焦后试按</button><button class="btn dark" data-kg="subscription" aria-pressed="true">取消注册</button></div>
<output>尚未触发</output></div>""",
            p(
                "切换焦点到外部文本或链接后，练习区停止接收键盘事件。组合键可能被操作系统或浏览器保留，判断真实桌面行为请在目标机器运行。"
            ),
        ),
        sec(
            "register",
            "在 Compose 中注册",
            code(
                "import androidx.compose.runtime.*\nimport dev.ktpane.sdk.KtPane\n\n" + shortcut,
                "Kotlin",
            ),
            p(
                '在 minimal 的 App 内调用 `CheckShortcut { message = "触发一次" }`，分别运行 ktpane preview 和 ktpane dev。注册随页面销毁时撤销，不需要额外授权。'
            ),
            p(
                "桌面 SDK 匹配整个当前页面，无法监听其他应用。使用单个 KeyboardEvent.key，大小写不敏感。主修饰键、Shift 与 Alt 须精确匹配。组词期间、isComposing 或键码 229 的事件会留给输入法，重复按键不会重复执行。不同键盘布局请分别验证。"
            ),
            links(("/docs/input/", "输入法对照"), ("/sdk/events/", "事件生命周期")),
        ),
    )

    custom = "examples/custom-command/"
    host = "templates/base/src-tauri/"
    main = (
        read(host + "src/main.rs")
        .replace("mod documents;", "mod documents;\nmod inspect;")
        .replace(
            "tauri::generate_handler![", "tauri::generate_handler![\n            inspect::inspect_text,"
        )
    )
    manifest = read(host + "build.rs").replace(
        '"ktpane_set_title",', '"ktpane_set_title",\n        "inspect_text",'
    )
    policy = json.loads(read(host + "capabilities/main.json"))
    policy["permissions"].append("allow-inspect-text")
    sdk_page(
        pages,
        "custom-commands",
        sec(
            "inspect",
            "查看 inspect_text 的返回值",
            p(
                "在下方输入测试文字。网页用 JavaScript 模拟 Rust 的 Unicode 标量计数和 UTF-8 长度检查，不向主机发送内容。"
            ),
            """<div class="kg-lab" data-kg="inspect"><div class="kg-actions"><button class="btn" data-preset="normal">正常</button><button class="btn" data-preset="empty">空输入</button><button class="btn" data-preset="long">超过 1024 字节</button></div>
<label>测试文字<textarea rows="3" spellcheck="false">KtPane 中文</textarea></label><output>9 个 Unicode 标量 · 13 个 UTF-8 字节</output></div>""",
            p(
                "组合字符可能由多个标量构成。Rust 先检查原输入的字节上限，再拒绝去掉首尾空白后为空的输入。"
            ),
        ),
        sec(
            "run",
            "创建本机示例",
            p("从 KtPane 源码根目录运行，准备 Python 3.9+ 和 Rust 桌面工具链。目标目录必须尚不存在。"),
            options(
                "操作系统",
                ("macOS / Linux", code(source_block(custom + "README.md", "sh", "create.py"))),
                (
                    "Windows · 待实测",
                    code(
                        "cargo build --locked\npython examples/custom-command/create.py target/text-inspector --cli target/debug/ktpane.exe\n./target/debug/ktpane.exe --project target/text-inspector dev",
                        "PowerShell",
                    ),
                ),
            ),
            checks(
                "保留 KtPane 中文，点击统计。确认结果为 9 个标量、13 字节，标题变为 KtPane · 13 B。",
                "清空后重试，查看 empty 错误。超过 1024 字节时查看 too_long。",
                "停止 dev，改用 preview，确认无宿主时界面不会显示成功。",
            ),
        ),
        sec(
            "files",
            "逐文件接入命令",
            p(
                "脚本从 minimal 创建新工程，下列内容与该示例的接入步骤对应。已有应用应合并所需改动，并保留自己已有的命令和权限。"
            ),
            *(
                disclosure(label, p(explain) + code(file, path))
                for label, path, explain, file in [
                    (
                        "1　实现 Rust 命令",
                        "src-tauri/src/inspect.rs",
                        "用可序列化的结构体返回统计结果，业务错误使用独立的代码。",
                        read(custom + "inspect.rs"),
                    ),
                    (
                        "2　注册调用处理器",
                        "src-tauri/src/main.rs",
                        "声明 inspect 模块，将 inspect::inspect_text 加入原 generate_handler!。",
                        main,
                    ),
                    (
                        "3　声明宿主命令",
                        "src-tauri/build.rs",
                        "AppManifest 列出 inspect_text，生成命令权限。",
                        manifest,
                    ),
                    (
                        "4　只授权本地主窗口",
                        "src-tauri/capabilities/main.json",
                        "添加 allow-inspect-text。CLI 的 add 只识别内置权限组。",
                        json.dumps(policy, indent=2),
                    ),
                    (
                        "5　解析宿主结果",
                        "webApp/src/Inspect.kt",
                        "通过 core.invoke 传入 text，校验响应类型，区分权限拒绝、业务失败和无宿主。",
                        read(custom + "Inspect.kt"),
                    ),
                    (
                        "6　把统计接到按钮",
                        "webApp/src/App.kt",
                        "只在统计成功后更新标题，失败时保留输入。",
                        read(custom + "App.kt"),
                    ),
                ]
            ),
            links(ACCESS, ("/docs/upgrade/", "升级时保留自定义内容"), MATRIX),
        ),
    )


def pages():
    result = {}
    docs(result)
    templates(result)
    sdk(result)
    return result
