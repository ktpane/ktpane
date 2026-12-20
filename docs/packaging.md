# 在本机打包 KtPane CLI

需要 Python 3.11 或更新版本，以及 [Cargo.toml](../Cargo.toml) 指定版本或更新版本的 Rust 工具链。目标平台由 `rustc -vV` 的 `host` 字段决定。脚本只构建本机的 CLI，不启动 Tauri 窗口，也不调用 Kotlin 包装器。

## 生成并检查

在仓库根目录执行。依赖尚未缓存时，先联网执行一次 `cargo fetch --locked`。

```sh
python3 tests/packaging.py
```

[打包脚本](../tests/packaging.py) 的 Cargo 命令使用 `--offline --locked`。临时安装、编译缓存和输出都在 `target/package-qa/` 下，不会替换已安装到用户目录的 `ktpane`。脚本允许工作区有未提交的修改，源码包包含清单中各文件在本次构建时的内容。它不会提交代码、上传制品或申请签名。

| 产物 | 用途 |
| --- | --- |
| `package/ktpane-<version>.crate` | Cargo 源码包。脚本从这个包解压源码并执行本机 Release 安装 |
| `dist/ktpane-<version>-<host>.tar.gz` | 解压即可运行的 CLI、Apache-2.0 许可证、NOTICE 和四份字体许可（`OFL.txt`、`OFL-emoji.txt`、`OFL-symbols.txt`、`OFL-devanagari.txt`） |
| `dist/ktpane-<version>-<host>.tar.gz.sha256` | 在同一个目录校验压缩包的 SHA-256 |

下面的命令在 macOS 上校验并解压到独立的临时目录。Linux 可以用 `sha256sum -c` 替换 `shasum -a 256 -c`。Windows 上的可执行文件名为 `ktpane.exe`。

```sh
cd target/package-qa/dist
host=$(rustc -vV | awk '/^host: / { print $2 }')
version=$(python3 -c 'import tomllib; print(tomllib.load(open("../../../Cargo.toml", "rb"))["package"]["version"])')
archive="ktpane-$version-$host.tar.gz"
dest=$(mktemp -d)
shasum -a 256 -c "$archive.sha256" &&
tar -xzf "$archive" -C "$dest" &&
"$dest/ktpane" --version &&
"$dest/ktpane" new "$dest/hello"
```

长期使用时可将压缩包解压到自己的工具目录，并把该目录加入 `PATH`。创建工程可离线完成。编译桌面应用还需要 Kotlin Toolchain、Rust 和相应平台的 Tauri 依赖，详见[使用指南](usage.md)。

## 检查范围

1. 先逐项检查 `package.include`，拒绝通配符、目录、缺失文件和路径中的符号链接。预读每份输入并比对包内原文摘要，清单按 `Cargo.toml.orig` 核对。解压 Cargo 源码包时，只接受清单中的普通文件以及 Cargo 自动写入的原始清单和可选版本控制信息。
2. 在解压副本中放入含有测试标记的模拟密钥、额外脚本和 Kotlin 文件。安装后检查可执行文件中是否混入标记或本机构建路径。这项检查无法判断已列入清单的源码是否写入了真实密钥，仍需人工审查变更。
3. 移走安装时的源码目录，调用安装好的 CLI 分别生成 `minimal`、`desktop`、`editor` 和 `showcase`。检查文件集合、替换后的模板内容、编辑器文件访问权限、许可证和包装器执行权限。用 `cargo metadata --offline --locked --no-deps` 解析生成的宿主工程。
4. 通过检查后，按固定顺序、权限和时间戳写入压缩包。保持源码、依赖、工具链和构建环境一致，连续运行两次脚本即可比较两次输出的摘要。摘要用于检验内容一致性。跨机器、跨工具链构建和签名分发需要额外验证。

## 维护模板

[build.rs](../build.rs) 与 Cargo 共用 `package.include`。新增 CLI 源文件、模板、SDK、UI 或 Web 运行时文件时，使用相对仓库根目录、以 `/` 起始的完整文件名逐项登记。SDK 的 `Bridge.kt`、`bridge.mjs` 和宿主 `tests/acl.rs` 随新工程交付，仓库内 CLI 测试和本地编译输出不随包交付。

Cargo 会跳过包含独立 `Cargo.toml` 的嵌套工程。因此模板宿主清单在仓库中使用 [Cargo.toml.in](../templates/base/src-tauri/Cargo.toml.in)，嵌入 CLI 时恢复为 `src-tauri/Cargo.toml`。同一目录的 `Cargo.lock` 也要随包交付。生成后可按[验证记录](verification.md) 继续检查真实桌面应用。
