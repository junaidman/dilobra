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

// Keep supplemental DNS rules third-party only. Ignore anything except plain host rules.
fn domain_rule(line: &str) -> Option<&str> {
    let host = line.strip_prefix("||")?.strip_suffix('^')?;
    (host.contains('.')
        && host.len() <= 253
        && host.split('.').all(|label| {
            !label.is_empty()
                && label.len() <= 63
                && label
                    .bytes()
                    .all(|c| c.is_ascii_alphanumeric() || c == b'-')
        }))
    .then_some(host)
}

pub fn compile_bundled(texts: &[&str]) -> Option<Engine> {
    compile(texts.iter().copied(), true)
}

pub(crate) fn compile_update(text: &str) -> Option<Engine> {
    // Split lazily so the manifest bounds the number of lists we process.
    compile(text.split('\0'), false)
}

fn compile<'a>(mut texts: impl Iterator<Item = &'a str>, bundled: bool) -> Option<Engine> {
    let specs: Vec<serde_json::Value> = serde_json::from_str(MANIFEST).ok()?;
    let mut filters = FilterSet::new(false);
    for spec in specs {
        let text = texts.next()?;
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
        let domains_only = spec["thirdPartyDomains"].as_bool().unwrap_or(false);
        active_lines(text, |line| {
            if domains_only {
                if domain_rule(line).is_some() {
                    rules.push_str(line);
                    rules.push_str("$third-party\n");
                }
            } else if line.len() <= 65536 && (bundled || !line.contains("+js(")) {
                rules.push_str(line);
                rules.push('\n');
            }
        });
        filters.add_filter_list(rules, Default::default());
    }
    if texts.next().is_some() {
        return None;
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
    // The fallback cannot resolve site boundaries for third-party-only rules.
    let sources: Vec<serde_json::Value> = serde_json::from_str(MANIFEST).expect("bundled manifest");
    for (text, spec) in texts.iter().zip(sources) {
        if spec["thirdPartyDomains"] == true {
            continue;
        }
        active_lines(text, |line| {
            if let Some(host) = domain_rule(line) {
                hosts.insert(host.to_ascii_lowercase());
            }
        });
    }
    hosts.into_iter().collect::<Vec<_>>().join("\n")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn supplemental_rules_only_accept_plain_domains() {
        assert_eq!(domain_rule("||ads.example.org^"), Some("ads.example.org"));
        for line in [
            "||com^",
            "||.org^",
            "||ads.*^",
            "||example.org^$important",
            "example.org##+js(foo)",
        ] {
            assert_eq!(domain_rule(line), None);
        }
    }
}

/// The VPN sees a host, not a page, resource type, URL path or request headers.
/// Only unconditional, whole-host ad rules and their exceptions are safe here.
pub fn compile_app_ads(easylist: &str) -> Engine {
    let mut rules = String::new();
    for text in [easylist, include_str!("../filters/dilobra-app-ads.txt")] {
        active_lines(text, |line| {
            if domain_rule(line.strip_prefix("@@").unwrap_or(line)).is_some() {
                rules.push_str(line);
                rules.push('\n');
            }
        });
    }
    let mut filters = FilterSet::new(false);
    filters.add_filter_list(rules, Default::default());
    Engine::new_with_filter_set(filters)
}
