use dilobra_adblock::filters::{self, MANIFEST};
use std::{fs, io, path::Path};

fn main() -> io::Result<()> {
    let sources: Vec<serde_json::Value> = serde_json::from_str(MANIFEST)?;
    let texts = sources
        .iter()
        .map(|s| fs::read_to_string(s["file"].as_str().unwrap()))
        .collect::<Result<Vec<_>, _>>()?;
    let lists = texts.iter().map(String::as_str).collect::<Vec<_>>();
    let data = filters::compile(&lists, true)
        .expect("invalid filter source")
        .serialize();
    let assets = Path::new("../src/main/assets");
    let rules = filters::scriptlet_rules(&lists);
    if fs::read_to_string("scriptlets/rules.txt").ok().as_ref() != Some(&rules) {
        fs::write("scriptlets/rules.txt", rules)?;
    }
    fs::write(
        assets.join("dilobra-fallback.txt"),
        filters::fallback_hosts(&lists),
    )?;
    println!(
        "Compiled {} filter lists into {} bytes",
        lists.len(),
        data.len()
    );
    fs::write(assets.join("dilobra-easylist.dat"), data)
}
