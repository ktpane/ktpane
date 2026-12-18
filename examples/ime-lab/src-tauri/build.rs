fn main() {
    // generate_context! tracks existing files; a new web asset must also trigger embedding.
    println!("cargo:rerun-if-changed=../build/ktpane/web");
    tauri_build::build()
}
