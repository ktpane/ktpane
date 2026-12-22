//! Forward the real host's event channel to an isolated browser for UI tests.
//! Line-oriented commands use stdout. Subscription frames use stderr only.
mod common;
use fieldnotes_relay::{Result, Watch, Workbench};
use std::io::{self, BufRead};

fn main() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut host = Workbench::open(dir.path())?;
    let mut active: Option<(String, Watch)> = None;
    for line in io::stdin().lock().lines() {
        let line = line?;
        if let Some(payload) = line.strip_prefix("fixture-note ") {
            common::fixture_note(dir.path(), payload)?;
            println!("ok");
        } else if let Some(payload) = line.strip_prefix("fixture-warning ") {
            common::fixture_warning(dir.path(), payload)?;
            println!("ok");
        } else if let Some(payload) = line.strip_prefix("fixture-profile ") {
            println!(
                "{}",
                common::fixture_profile(dir.path(), &mut host, payload)
            );
        } else if let Some(scope) = line.strip_prefix("watch ") {
            let name = scope.to_owned();
            let reader = host.watch(move |message| {
                eprintln!("{name}\t{message}");
                true
            })?;
            active = Some((scope.into(), reader));
            println!("ok");
        } else if let Some(scope) = line.strip_prefix("unwatch ") {
            if active.as_ref().is_some_and(|(name, _)| name == scope) {
                active = None;
            }
            println!("ok");
        } else {
            println!(
                "{}",
                host.dispatch(&line).unwrap_or_else(|_| "error".into())
            );
        }
    }
    Ok(())
}
