//! A line per JS invoke for the headless browser test. It owns an isolated
//! profile and runs exactly the Rust library used by the desktop command.
mod common;
use fieldnotes_relay::{Result, Workbench};
use std::io::{self, BufRead};

fn main() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut app = Workbench::open(dir.path())?;
    for line in io::stdin().lock().lines() {
        let line = line?;
        if let Some(payload) = line.strip_prefix("fixture-note ") {
            common::fixture_note(dir.path(), payload)?;
            println!("ok");
        } else if let Some(payload) = line.strip_prefix("fixture-warning ") {
            common::fixture_warning(dir.path(), payload)?;
            println!("ok");
        } else if let Some(payload) = line.strip_prefix("fixture-profile ") {
            println!("{}", common::fixture_profile(dir.path(), &mut app, payload));
        } else if line == "restart" {
            drop(app);
            app = Workbench::open(dir.path())?;
            println!("restarted");
        } else if line == "reader" {
            // Test driver only. Never exposed to application JavaScript.
            println!("{}", dir.path().join("reader.json").display());
        } else {
            println!(
                "{}",
                app.dispatch(&line).unwrap_or_else(|_| "error".to_string())
            );
        }
    }
    Ok(())
}
