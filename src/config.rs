//! Workload policy file. Unknown or malformed lines are errors.
//!
//! [workload hello]
//! image = docker.io/library/alpine@sha256:<64 hex>
//! allow = echo hello
use crate::Result;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Workload {
    pub id: String,
    pub image: String,
    pub allow: Vec<Vec<String>>,
}

pub fn parse(text: &str) -> Result<Vec<Workload>> {
    let mut all: Vec<Workload> = Vec::new();
    for (n, line) in text.lines().enumerate() {
        let line = line.trim();
        let bad = |why: &str| format!("config line {}: {why}", n + 1);
        if line.is_empty() || line.starts_with('#') {
            continue;
        }
        if let Some(head) = line.strip_prefix("[workload ") {
            let id = head
                .strip_suffix(']')
                .ok_or_else(|| bad("missing ]"))?
                .trim();
            if !valid_id(id) || all.iter().any(|w| w.id == id) {
                return Err(bad("invalid or duplicate workload id"));
            }
            all.push(Workload {
                id: id.into(),
                image: String::new(),
                allow: Vec::new(),
            });
            continue;
        }
        let (key, value) = line
            .split_once('=')
            .ok_or_else(|| bad("expected key = value"))?;
        let w = all
            .last_mut()
            .ok_or_else(|| bad("setting outside a [workload] section"))?;
        match key.trim() {
            "image" if w.image.is_empty() => {
                crate::container::check_image(value.trim()).map_err(|e| bad(&e))?;
                w.image = value.trim().into();
            }
            "allow" => {
                let argv: Vec<String> = value.split_whitespace().map(String::from).collect();
                if argv.is_empty() {
                    return Err(bad("empty allow rule"));
                }
                w.allow.push(argv);
            }
            _ => return Err(bad("unknown or repeated key")),
        }
    }
    if all.is_empty() || all.iter().any(|w| w.image.is_empty() || w.allow.is_empty()) {
        return Err("config: every workload needs an image and at least one allow rule".into());
    }
    Ok(all)
}

fn valid_id(id: &str) -> bool {
    !id.is_empty()
        && id.len() <= 64
        && id
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || "-_.".contains(c))
}
