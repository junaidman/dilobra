// Compile the offline list on the build host. The APK only needs the serialized network rules.
use adblock::{
    lists::{ParseOptions, RuleTypes},
    Engine, FilterSet,
};
use std::{fs, io};

fn main() -> io::Result<()> {
    let list = fs::read_to_string("easylist.txt")?;
    assert!(list.starts_with("[Adblock Plus") && list.contains("! Title: EasyList"));
    let mut set = FilterSet::new(false);
    let mut options = ParseOptions::default();
    options.rule_types = RuleTypes::NetworkOnly;
    set.add_filter_list(list, options);
    let data = Engine::new_with_filter_set(set).serialize();
    fs::create_dir_all("../src/main/assets")?;
    fs::write("../src/main/assets/dilobra-easylist.dat", data)
}
