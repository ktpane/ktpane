// This sample can only return synthetic events. It has no execution capability.
#[tauri::command]
pub fn replay_steps(generation: i32) -> Result<Vec<i32>, String> {
    if generation < 0 {
        return Err("invalid generation".into());
    }
    Ok(vec![101, 102, 102, 104, 103])
}

#[cfg(test)]
mod tests {
    #[test]
    fn fixture_is_deterministic() {
        assert_eq!(super::replay_steps(0).unwrap(), [101, 102, 102, 104, 103]);
        assert!(super::replay_steps(-1).is_err());
    }
}
