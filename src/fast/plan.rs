//! Recover the two invocations from the completed Kotlin Toolchain build.
//! A trace is a hint, not a command line to execute. Accept only the pinned
//! template's compiler, plugin, inputs and output layout.
use super::{COMPILER, JDK, TOOLCHAIN};
use anyhow::{Context, Result, ensure};
use serde_json::Value;
use std::{
    collections::HashSet,
    env, fs,
    io::{BufRead, BufReader, ErrorKind},
    path::{Path, PathBuf},
};

pub(super) struct Plan {
    pub java: PathBuf,
    pub classpath: String,
    pub compile: Vec<String>,
    pub link: Vec<String>,
}

pub(crate) struct Capture {
    root: PathBuf,
    previous: HashSet<PathBuf>,
    observed: Option<(PathBuf, u64)>,
}

fn logs(root: &Path) -> Result<HashSet<PathBuf>> {
    let path = root.join("build/logs");
    let entries = match fs::read_dir(&path) {
        Err(e) if e.kind() == ErrorKind::NotFound => return Ok(HashSet::new()),
        result => result?,
    };
    ensure!(path.canonicalize()? == path, "linked build logs");
    let mut logs = HashSet::new();
    for entry in entries {
        let entry = entry?;
        let name = entry.file_name();
        let name = name.to_string_lossy();
        if name.starts_with("amper_") && name.ends_with("_build") {
            logs.insert(entry.path());
        }
    }
    Ok(logs)
}

impl Capture {
    pub(super) fn begin(root: &Path) -> Result<Self> {
        let root = root.canonicalize()?;
        Ok(Self {
            previous: logs(&root)?,
            observed: None,
            root,
        })
    }

    fn trace(&self) -> Result<PathBuf> {
        let current = logs(&self.root)?;
        let mut added = current.difference(&self.previous);
        let dir = added.next().context("no fresh Kotlin build log")?;
        ensure!(added.next().is_none(), "concurrent Kotlin builds");
        let path = dir.join("telemetry/kotlin_cli_traces.jsonl");
        ensure!(
            path.is_file() && path.canonicalize()? == path,
            "invalid trace path"
        );
        ensure!(
            path.metadata()?.len() <= 32 * 1024 * 1024,
            "trace too large"
        );
        Ok(path)
    }

    // Only successful compile spans from this invocation may start a JVM.
    // KTC flushes OTLP batches as JSON lines. Partial writes, cache hits,
    // and unrecognized tasks simply miss this opportunity.
    pub(super) fn preview(&mut self, module: &str) -> Result<Plan> {
        crate::project::validate_module(module)?;
        let path = self.trace()?;
        let key = (path.clone(), path.metadata()?.len());
        ensure!(self.observed.as_ref() != Some(&key), "no new spans");
        self.observed = Some(key);
        let plan = parse(BufReader::new(fs::File::open(path)?), module, true)?;
        plan.validate_compile(&self.root, module, &cache_root()?)?;
        Ok(plan)
    }

    pub(super) fn finish(self, root: &Path, module: &str) -> Result<Plan> {
        crate::project::validate_module(module)?;
        let root = root.canonicalize()?;
        ensure!(self.root == root, "build root changed");
        let plan = parse(
            BufReader::new(fs::File::open(self.trace()?)?),
            module,
            false,
        )?;
        let cache = cache_root()?;
        let plugin = plan.validate_compile(&root, module, &cache)?;
        validate_args(&plan.link, &root, module, &cache, &plugin, true)?;
        Ok(plan)
    }
}

fn cache_root() -> Result<PathBuf> {
    let path = if let Some(dir) = env::var_os("KTPANE_KOTLIN_CACHE_DIR") {
        ensure!(!dir.is_empty(), "empty Kotlin cache");
        PathBuf::from(dir)
    } else if cfg!(windows) {
        PathBuf::from(env::var_os("LOCALAPPDATA").context("missing LOCALAPPDATA")?)
            .join("JetBrains/Kotlin")
    } else {
        let home = PathBuf::from(env::var_os("HOME").context("missing HOME")?);
        home.join(if cfg!(target_os = "macos") {
            "Library/Caches/JetBrains/Kotlin"
        } else {
            ".cache/JetBrains/Kotlin"
        })
    };
    Ok(path.canonicalize()?)
}

fn array(value: &Value) -> Result<&[Value]> {
    value
        .as_array()
        .map(Vec::as_slice)
        .context("invalid trace array")
}

fn attr<'a>(span: &'a Value, key: &str) -> Result<&'a Value> {
    let mut matches = array(&span["attributes"])?
        .iter()
        .filter(|a| a["key"] == key);
    let item = matches.next().with_context(|| format!("missing {key}"))?;
    ensure!(matches.next().is_none(), "duplicate {key}");
    Ok(&item["value"])
}

fn string<'a>(span: &'a Value, key: &str) -> Result<&'a str> {
    attr(span, key)?["stringValue"]
        .as_str()
        .with_context(|| format!("invalid {key}"))
}

fn args(span: &Value, key: &str) -> Result<Vec<String>> {
    array(&attr(span, key)?["arrayValue"]["values"])?
        .iter()
        .map(|v| {
            let s = v["stringValue"].as_str().context("invalid argument")?;
            ensure!(
                !s.chars().any(char::is_control),
                "invalid control character"
            );
            Ok(s.to_owned())
        })
        .collect()
}

fn parse(input: impl BufRead, module: &str, compile_only: bool) -> Result<Plan> {
    // OTLP emits children before their parents and can split them across lines.
    let mut spans = Vec::new();
    for line in input.lines() {
        let row: Value = serde_json::from_str(&line?)?;
        for resource in array(&row["resourceSpans"])? {
            ensure!(
                string(&resource["resource"], "service.version")? == TOOLCHAIN
                    && string(&resource["resource"], "service.name")? == "KTC",
                "unknown toolchain, fast adapter requires KTC {TOOLCHAIN}"
            );
            for scope in array(&resource["scopeSpans"])? {
                for span in array(&scope["spans"])? {
                    if matches!(
                        span["name"].as_str(),
                        Some("java-exec" | "kotlin-wasm_js-compilation" | "kotlin-wasm_js-link")
                    ) {
                        spans.push(span.clone());
                    }
                }
            }
        }
    }
    let select = |name: &str| -> Result<(&Value, Vec<String>)> {
        let mut parents = spans
            .iter()
            .filter(|s| s["name"] == name && string(s, "amper-module").ok() == Some(module));
        let parent = parents.next().with_context(|| format!("missing {name}"))?;
        ensure!(
            parents.next().is_none() && string(parent, "compiler-version")? == COMPILER,
            "unexpected Kotlin task, fast adapter requires one Kotlin {COMPILER} task"
        );
        ensure!(
            parent["traceId"].is_string() && parent["spanId"].is_string(),
            "missing span ID"
        );
        let mut children = spans.iter().filter(|s| {
            s["name"] == "java-exec"
                && s["traceId"] == parent["traceId"]
                && s["parentSpanId"] == parent["spanId"]
        });
        let child = children.next().context("missing compiler invocation")?;
        ensure!(
            children.next().is_none() && attr(child, "exit-code")?["intValue"] == "0",
            "ambiguous or failed compiler invocation"
        );
        ensure!(
            string(child, "main-class")? == "org.jetbrains.kotlin.cli.js.KotlinWasmCompiler"
                && args(child, "jvm-args")? == ["--enable-native-access=ALL-UNNAMED"],
            "unexpected compiler JVM"
        );
        let command = args(child, "program-args")?;
        ensure!(
            command == args(parent, "compiler-args")?,
            "inconsistent compiler arguments"
        );
        Ok((child, command))
    };
    let (a, compile) = select("kotlin-wasm_js-compilation")?;
    let java = string(a, "java-executable")?;
    let classpath = string(a, "classpath")?;
    if compile_only {
        return Ok(Plan {
            java: java.into(),
            classpath: classpath.into(),
            compile,
            link: vec![],
        });
    }
    let (b, link) = select("kotlin-wasm_js-link")?;
    ensure!(
        a["traceId"] == b["traceId"]
            && a["parentSpanId"] != b["parentSpanId"]
            && java == string(b, "java-executable")?
            && classpath == string(b, "classpath")?,
        "unpaired compiler invocations"
    );
    Ok(Plan {
        java: java.into(),
        classpath: classpath.into(),
        compile,
        link,
    })
}

fn regular(path: &Path) -> Result<()> {
    ensure!(
        path.is_file() && path.canonicalize()? == path,
        "unexpected compiler input"
    );
    Ok(())
}

impl Plan {
    fn validate_compile(&self, root: &Path, module: &str, cache: &Path) -> Result<PathBuf> {
        regular(&self.java)?;
        let relative = self.java.strip_prefix(cache.join("extract.cache"))?;
        let bin = if cfg!(windows) {
            "bin/java.exe"
        } else {
            "bin/java"
        };
        ensure!(
            relative.ends_with(bin)
                && relative.components().next().is_some_and(|c| c
                    .as_os_str()
                    .to_string_lossy()
                    .contains(&format!("-OpenJDK{JDK}U-jdk_"))),
            "unexpected JDK"
        );
        let maven = cache.join(".m2.cache/org/jetbrains");
        let jars = [
            ("kotlin/kotlin-compiler-embeddable", COMPILER),
            ("kotlin/kotlin-build-tools-api", COMPILER),
            ("kotlin/kotlin-stdlib", COMPILER),
            ("kotlin/kotlin-reflect", "1.6.10"),
            ("kotlin/kotlin-daemon-embeddable", COMPILER),
            ("kotlinx/kotlinx-coroutines-core-jvm", "1.8.0"),
            ("annotations", "23.0.0"),
        ];
        let mut cp = env::split_paths(&self.classpath);
        for (artifact, version) in jars {
            let name = artifact.rsplit('/').next().unwrap();
            let path = maven.join(format!("{artifact}/{version}/{name}-{version}.jar"));
            ensure!(
                cp.next().as_ref() == Some(&path),
                "unexpected Kotlin classpath"
            );
            regular(&path)?;
        }
        ensure!(cp.next().is_none(), "extra compiler classpath entry");
        let plugin = maven.join(format!("kotlin/kotlin-compose-compiler-plugin-embeddable/{COMPILER}/kotlin-compose-compiler-plugin-embeddable-{COMPILER}.jar"));
        regular(&plugin)?;
        validate_args(&self.compile, root, module, cache, &plugin, false)?;
        Ok(plugin)
    }
}

fn validate_args(
    args: &[String],
    root: &Path,
    module: &str,
    cache: &Path,
    plugin: &Path,
    link: bool,
) -> Result<()> {
    let klib = |name: &str| root.join(format!("build/tasks/_{name}_compileWasmJs/{name}.klib"));
    let output = root.join(format!(
        "build/artifacts/CompiledWebArtifact/{module}wasmJsdebug"
    ));
    // Parse the wrapper's exact grammar in order. Never ignore additional
    // flags or accept a second directive that overrides a validated path.
    let mut it = args.iter().map(String::as_str).peekable();
    macro_rules! take {
        ($arg:expr) => {
            ensure!(it.next() == Some($arg), "unsupported compiler arguments")
        };
    }
    take!("-Xwasm-target=wasm-js");
    take!("-Xmulti-platform");
    let mut sources = Vec::new();
    if !link {
        take!("-Xfragments=web");
        take!("-Xfragment-refines=web:common");
        for (fragment, prefix) in [
            ("common", "-Xfragment-sources=common:"),
            ("wasmJs", "-Xfragment-sources=wasmJs:"),
        ] {
            take!(format!("-Xfragments={fragment}").as_str());
            if fragment == "wasmJs" {
                take!("-Xfragment-refines=wasmJs:web");
            }
            while let Some(src) = it.peek().and_then(|s| s.strip_prefix(prefix)) {
                let path = Path::new(src);
                ensure!(
                    path.extension().is_some_and(|s| s == "kt")
                        && (path.starts_with(root.join(module).join("src"))
                            || path.starts_with(root.join(format!(
                                "build/generated/{module}/{fragment}/src/compose/resources"
                            )))),
                    "unexpected source"
                );
                regular(path)?;
                sources.push(src);
                it.next();
            }
        }
        ensure!(!sources.is_empty(), "missing sources");
    }
    take!(format!("-Xplugin={}", plugin.display()).as_str());
    take!("-P");
    take!(
        "plugin:androidx.compose.compiler.plugins.kotlin:generateFunctionKeyMetaAnnotations=true"
    );
    take!("-P");
    take!("plugin:androidx.compose.compiler.plugins.kotlin:sourceInformation=true");
    take!("-ir-output-name");
    take!(module);
    if !link {
        take!(format!("-Xir-module-name={module}").as_str());
    }
    take!("-ir-output-dir");
    let app = klib(module);
    regular(&app)?;
    if link {
        take!(
            output
                .join("kotlin-output")
                .to_str()
                .context("invalid output path")?
        );
        take!("-Xir-produce-js");
        take!(
            format!(
                "-Xcache-directory={}",
                output.join("kotlin-ic-data").display()
            )
            .as_str()
        );
        for name in ["kotlin-output", "kotlin-ic-data"] {
            let path = output.join(name);
            ensure!(
                path.is_dir() && path.canonicalize()? == path,
                "unexpected link output"
            );
        }
    } else {
        take!(
            app.parent()
                .and_then(Path::to_str)
                .context("invalid klib path")?
        );
    }
    take!("-libraries");
    let mut required = HashSet::from([klib("ktpane-ui"), klib("ktpane-sdk")]);
    if link {
        required.insert(app.clone());
    }
    for path in env::split_paths(it.next().context("missing libraries")?) {
        ensure!(
            required.remove(&path)
                || (path.starts_with(cache.join(".m2.cache"))
                    && path.extension().is_some_and(|s| s == "klib")),
            "unexpected library (extra local modules require the standard build)"
        );
        regular(&path)?;
    }
    ensure!(required.is_empty(), "missing project libraries");
    if link {
        take!(format!("-Xinclude={}", app.display()).as_str());
    }
    ensure!(it.eq(sources), "extra arguments or changed sources");
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn rejects_old_or_ambiguous_builds() -> Result<()> {
        let tmp = tempfile::tempdir()?;
        let root = tmp.path().canonicalize()?;
        let logs = root.join("build/logs");
        fs::create_dir_all(logs.join("amper_old_build"))?;
        let capture = Capture::begin(&root)?;
        let no_build = Capture::begin(&root)?
            .finish(&root, "webApp")
            .err()
            .unwrap();
        assert!(no_build.to_string().contains("no fresh"));
        fs::create_dir(logs.join("amper_new_build"))?;
        fs::create_dir(logs.join("amper_other_build"))?;
        let concurrent = capture.finish(&root, "webApp").err().unwrap();
        assert!(concurrent.to_string().contains("concurrent"));
        Ok(())
    }

    #[test]
    fn link_is_bound_to_debug_outputs_and_the_original_module() -> Result<()> {
        let tmp = tempfile::tempdir()?;
        let root = tmp.path().canonicalize()?;
        let base = root.join("build/artifacts/CompiledWebArtifact/webAppwasmJsdebug");
        let plugin = root.join("compose.jar");
        let output = base.join("kotlin-output");
        let ic = base.join("kotlin-ic-data");
        fs::create_dir_all(&output)?;
        fs::create_dir_all(&ic)?;
        let libs = ["ktpane-ui", "ktpane-sdk", "webApp"]
            .map(|name| root.join(format!("build/tasks/_{name}_compileWasmJs/{name}.klib")));
        for file in &libs {
            fs::create_dir_all(file.parent().unwrap())?;
            fs::write(file, [])?;
        }
        let mut args = vec![
            "-Xwasm-target=wasm-js".into(),
            "-Xmulti-platform".into(),
            format!("-Xplugin={}", plugin.display()),
            "-P".into(),
            "plugin:androidx.compose.compiler.plugins.kotlin:generateFunctionKeyMetaAnnotations=true".into(),
            "-P".into(),
            "plugin:androidx.compose.compiler.plugins.kotlin:sourceInformation=true".into(),
            "-ir-output-name".into(),
            "webApp".into(),
            "-ir-output-dir".into(),
            output.display().to_string(),
            "-Xir-produce-js".into(),
            format!("-Xcache-directory={}", ic.display()),
            "-libraries".into(),
            env::join_paths(&libs)?.into_string().unwrap(),
            format!("-Xinclude={}", libs[2].display()),
        ];
        let check = |a: &[String]| validate_args(a, &root, "webApp", &root, &plugin, true);
        check(&args)?;
        for index in [2, 8, 10, 12, 15] {
            let mut changed = args.clone();
            changed[index].push_str("/other");
            assert!(check(&changed).is_err());
        }
        args.push(args[12].clone());
        assert!(check(&args).is_err());
        Ok(())
    }

    fn pair(name: &str, trace: &str) -> Vec<Value> {
        let strings = |key: &str, values: &[&str]| {
            let values = values
                .iter()
                .map(|v| json!({"stringValue": v}))
                .collect::<Vec<_>>();
            json!({"key":key,"value":{"arrayValue":{"values":values}}})
        };
        let field = |key: &str, s: &str| json!({"key":key,"value":{"stringValue":s}});
        let task = format!("kotlin-wasm_js-{name}");
        vec![
            json!({"name":"java-exec","traceId":trace,"parentSpanId":name,"attributes":[
                field("java-executable","java"),field("classpath","cp"),
                field("main-class","org.jetbrains.kotlin.cli.js.KotlinWasmCompiler"),
                strings("jvm-args",&["--enable-native-access=ALL-UNNAMED"]),
                strings("program-args",&[name]),{"key":"exit-code","value":{"intValue":"0"}}
            ]}),
            json!({"name":task,"traceId":trace,"spanId":name,"attributes":[
                field("compiler-version","2.5.0"),field("amper-module","webApp"),
                strings("compiler-args",&[name])
            ]}),
        ]
    }

    #[test]
    fn pairs_only_unambiguous_children_from_same_trace() {
        let read_trace = |spans: Vec<Value>, early| {
            let row = json!({"resourceSpans":[{"resource":{"attributes":[
                {"key":"service.name","value":{"stringValue":"KTC"}},
                {"key":"service.version","value":{"stringValue":"0.15.0"}}
            ]},"scopeSpans":[{"spans":spans}]}]})
            .to_string();
            parse(row.as_bytes(), "webApp", early)
        };
        let read = |spans| read_trace(spans, false);
        let mut spans = pair("compilation", "a");
        let early = read_trace(spans.clone(), true).unwrap();
        assert_eq!(early.compile, ["compilation"]);
        assert!(early.link.is_empty());
        let mut duplicate = spans.clone();
        duplicate.extend(spans.clone());
        assert!(read_trace(duplicate, true).is_err());
        assert!(read(spans.clone()).is_err());
        spans.extend(pair("link", "b"));
        assert!(read(spans.clone()).is_err());
        spans.truncate(2);
        spans.extend(pair("link", "a"));
        let plan = read(spans.clone()).unwrap();
        assert_eq!(plan.compile, ["compilation"]);
        assert_eq!(plan.link, ["link"]);
        spans.push(spans[2].clone());
        assert!(read(spans.clone()).is_err());
        spans.pop();
        spans[2]["attributes"][4]["value"]["arrayValue"]["values"][0]["stringValue"] = json!("bad");
        assert!(read(spans).is_err());
    }
}
