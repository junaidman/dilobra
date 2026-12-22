use adblock::{Engine, FilterSet};
use std::collections::BTreeSet;

pub const MANIFEST: &str = include_str!("../../src/main/assets/dilobra-lists.json");

// Process the platform guards here. Includes are separate, pinned manifest entries.
fn active_lines(text: &str, mut visit: impl FnMut(&str)) {
    let mut active = true;
    let mut stack = Vec::new();
    for line in text.lines().map(str::trim) {
        if let Some(test) = line.strip_prefix("!#if ") {
            stack.push(active);
            let matches = matches!(test.trim_start_matches('!'), "env_mobile" | "env_chromium");
            active &= matches != test.starts_with('!');
        } else if line == "!#else" {
            active = stack.last().is_some_and(|outer| *outer && !active);
        } else if line == "!#endif" {
            active = stack.pop().unwrap_or(true);
        } else if active
            && !line.is_empty()
            && !line.starts_with('!')
            && !line.starts_with("[Adblock")
        {
            visit(line);
        }
    }
}

pub fn compile(texts: &[&str], bundled: bool) -> Option<Engine> {
    let specs: Vec<serde_json::Value> = serde_json::from_str(MANIFEST).ok()?;
    if texts.len() != specs.len() {
        return None;
    }
    let mut filters = FilterSet::new(false);
    for (text, spec) in texts.iter().zip(specs) {
        let size = spec["bytes"].as_u64()? as usize;
        if text.len() < size / 2
            || text.len() > size * 3 + 32768
            || !text
                .lines()
                .take(16)
                .any(|line| line.trim() == spec["header"].as_str().unwrap_or(""))
        {
            return None;
        }
        let mut rules = String::with_capacity(text.len());
        active_lines(text, |line| {
            if line.len() <= 65536 && (bundled || !line.contains("+js(")) {
                rules.push_str(line);
                rules.push('\n');
            }
        });
        filters.add_filter_list(rules, Default::default());
    }
    if !bundled {
        // Only the reviewed, app-bundled rules may invoke JavaScript.
        filters.add_filter_list(
            include_str!("../scriptlets/rules.txt").to_owned(),
            Default::default(),
        );
    }
    Some(Engine::new_with_filter_set(filters))
}

pub fn scriptlet_rules(texts: &[&str]) -> String {
    let mut result = String::new();
    for text in texts {
        active_lines(text, |line| {
            if line.contains("+js(") {
                result.push_str(line);
                result.push('\n');
            }
        });
    }
    result
}

pub fn fallback_hosts(texts: &[&str]) -> String {
    let mut hosts = BTreeSet::new();
    for text in texts {
        active_lines(text, |line| {
            if let Some(host) = line.strip_prefix("||").and_then(|s| s.strip_suffix('^')) {
                if host.contains('.')
                    && host
                        .bytes()
                        .all(|c| c.is_ascii_alphanumeric() || c == b'-' || c == b'.')
                {
                    hosts.insert(host.to_ascii_lowercase());
                }
            }
        });
    }
    hosts.into_iter().collect::<Vec<_>>().join("\n")
}
