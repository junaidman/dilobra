use dilobra_adblock::filters::{self, MANIFEST};
use std::{env, fs, io, path::{Path, PathBuf}};

fn write_if_changed(path: &Path, content: &str) -> io::Result<()> {
    if fs::read_to_string(path).ok().as_deref() == Some(content) {
        return Ok(());
    }
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent)?;
    }
    fs::write(path, content)
}

fn main() -> io::Result<()> {
    let sources: Vec<serde_json::Value> = serde_json::from_str(MANIFEST)?;
    let texts = sources
        .iter()
        .map(|s| fs::read_to_string(s["file"].as_str().unwrap()))
        .collect::<Result<Vec<_>, _>>()?;
    let lists = texts.iter().map(String::as_str).collect::<Vec<_>>();
    let data = filters::compile_bundled(&lists)
        .expect("invalid filter source")
        .serialize();
    let rules = filters::scriptlet_rules(&lists);
    write_if_changed(Path::new("scriptlets/rules.txt"), &rules)?;
    write_if_changed(
        Path::new("../src/main/assets/dilobra-fallback.txt"),
        &filters::fallback_hosts(&lists),
    )?;
    let assets_out = env::var("DILOBRA_ADBLOCK_ASSETS_OUT")
        .map(PathBuf::from)
        .unwrap_or_else(|_| PathBuf::from("../src/main/assets"));
    fs::create_dir_all(&assets_out)?;
    println!(
        "Compiled {} filter lists into {} bytes",
        lists.len(),
        data.len()
    );
    let app_ads = filters::compile_app_ads(&fs::read_to_string("easylist.txt")?);
    fs::write(assets_out.join("dilobra-app-ads.dat"), app_ads.serialize())?;
    fs::write(assets_out.join("dilobra-easylist.dat"), data)
}
