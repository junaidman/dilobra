use base64::{engine::general_purpose::STANDARD, Engine as _};
use serde_json::{json, Value};
use std::{env, fs, path::PathBuf};

fn main() {
    println!("cargo:rerun-if-changed=scriptlets");
    let index: Vec<Value> = serde_json::from_str(include_str!("scriptlets/index.json")).unwrap();
    let resources: Vec<_> = index
        .iter()
        .map(|item| {
            let name = item["name"].as_str().unwrap();
            let helper = name.ends_with(".fn");
            let path = if helper {
                format!("{name}.js")
            } else {
                name.to_string()
            };
            let text = fs::read_to_string(format!("scriptlets/{path}")).unwrap();
            let start = text
                .find("\nfunction ")
                .or_else(|| text.find("\nclass "))
                .expect("scriptlet declaration");
            let function = text[start..].trim();
            assert!(helper || (function.starts_with("function ") && !name.starts_with("trusted-")));
            json!({
                "name": name,
                "aliases": item["aliases"],
                "kind": {"mime": if helper {"fn/javascript"} else {"application/javascript"}},
                "content": STANDARD.encode(function),
                "dependencies": item["dependencies"]
            })
        })
        .collect();
    let dest = PathBuf::from(env::var_os("OUT_DIR").unwrap());
    fs::write(
        dest.join("resources.json"),
        serde_json::to_vec(&resources).unwrap(),
    )
    .unwrap();
}
