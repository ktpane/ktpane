use serde::Serialize;

#[derive(Serialize)]
pub struct TextStats {
    scalars: usize,
    bytes: usize,
}

#[derive(Serialize)]
#[serde(tag = "code", rename_all = "snake_case")]
pub enum InspectError {
    Empty,
    TooLong,
}

#[tauri::command]
pub fn inspect_text(text: String) -> Result<TextStats, InspectError> {
    if text.len() > 1024 {
        return Err(InspectError::TooLong);
    }
    if text.trim().is_empty() {
        return Err(InspectError::Empty);
    }
    Ok(TextStats {
        scalars: text.chars().count(),
        bytes: text.len(),
    })
}
