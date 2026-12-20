// Cargo packages and source builds must embed exactly the same reviewed files.
// In particular, never walk a local Kotlin project looking for assets.
use std::{collections::BTreeMap, env, fs, path::PathBuf};

fn main() {
    let manifest: toml::Table = include_str!("Cargo.toml").parse().unwrap();
    let include = manifest["package"]["include"].as_array().unwrap();
    let mut files = BTreeMap::new();
    let mut examples = Vec::new();
    println!("cargo:rerun-if-changed=Cargo.toml");
    for entry in include {
        let path = entry
            .as_str()
            .and_then(|s| s.strip_prefix('/'))
            .expect("package.include must contain rooted paths");
        let mut source = PathBuf::new();
        for part in path.split('/') {
            assert!(
                !matches!(part, "" | "." | "..")
                    && part
                        .bytes()
                        .all(|c| c.is_ascii_alphanumeric() || b".-_".contains(&c)),
                "expected a literal package path: {path}"
            );
            source.push(part);
            let meta = source
                .symlink_metadata()
                .unwrap_or_else(|err| panic!("{}: {err}", source.display()));
            assert!(!meta.is_symlink(), "symlink in package path: {path}");
        }
        assert!(source.is_file(), "expected a file: {path}");

        if !["templates/", "kotlin/", "runtime/web/", "examples/ime-lab/"]
            .iter()
            .any(|prefix| path.starts_with(prefix))
        {
            continue;
        }
        println!("cargo:rerun-if-changed={path}");
        // Cargo excludes nested crates from .crate archives, even when listed.
        let name = match path {
            "templates/base/src-tauri/Cargo.toml.in" => "templates/base/src-tauri/Cargo.toml",
            _ => path,
        };
        assert!(
            files.insert(name.to_owned(), path).is_none(),
            "duplicate asset: {name}"
        );
        // The showcase reads the same Kotlin files it compiles as Compose resources.
        if let Some(file) = path
            .strip_prefix("templates/showcase/webApp/src/")
            .filter(|file| !file.contains('/') && file.ends_with("Examples.kt"))
        {
            examples.push(file);
            let resource = format!("templates/showcase/webApp/composeResources/files/{file}.txt");
            assert!(
                files.insert(resource, path).is_none(),
                "duplicate showcase resource for {path}"
            );
        }
    }

    let mut code = String::from("&[\n");
    for (name, path) in files {
        code.push_str(&format!(
            "({name:?}, include_bytes!(concat!(env!(\"CARGO_MANIFEST_DIR\"), \"/\", {path:?})) as &[u8]),\n"
        ));
    }
    code.push(']');
    let dest = PathBuf::from(env::var_os("OUT_DIR").unwrap());
    fs::write(dest.join("examples.rs"), format!("&{examples:?}")).unwrap();
    fs::write(dest.join("files.rs"), code).unwrap();
}
