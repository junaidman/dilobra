//! Offline request and cosmetic filtering. Only app-bundled resources can supply executable code.
pub mod filters;

use adblock::{request::Request, resources::Resource, Engine};
use jni::{
    objects::{JByteArray, JObject, JString},
    sys::{jboolean, jbyteArray, jstring},
    JNIEnv,
};
use std::{
    panic::catch_unwind,
    ptr,
    sync::{Arc, OnceLock, RwLock},
};

static ENGINE: RwLock<Option<Arc<Engine>>> = RwLock::new(None);

fn active() -> Option<Arc<Engine>> {
    ENGINE.read().ok()?.clone()
}

fn load(data: &[u8]) -> Option<Engine> {
    let mut engine = Engine::default();
    engine.deserialize(data).ok()?;
    let resources: Vec<Resource> =
        serde_json::from_slice(include_bytes!(concat!(env!("OUT_DIR"), "/resources.json"))).ok()?;
    engine.use_resources(resources);
    Some(engine)
}

fn matches(engine: &Engine, url: &str, page: &str, kind: &str, method: &str) -> bool {
    Request::new(url, page, kind, method)
        .is_ok_and(|request| engine.check_network_request(&request).should_block())
}

#[no_mangle]
pub extern "system" fn Java_com_duckduckgo_adblocking_impl_BraveNative_initialize(
    env: JNIEnv,
    _: JObject,
    data: JByteArray,
) -> jboolean {
    let Ok(bytes) = env.convert_byte_array(data) else {
        return 0;
    };
    let Ok(Some(engine)) = catch_unwind(|| load(&bytes)) else {
        return 0;
    };
    let Ok(mut guard) = ENGINE.write() else {
        return 0;
    };
    *guard = Some(Arc::new(engine));
    1
}

#[no_mangle]
pub extern "system" fn Java_com_duckduckgo_adblocking_impl_BraveNative_shouldBlock(
    mut env: JNIEnv,
    _: JObject,
    url: JString,
    page: JString,
    kind: JString,
    method: JString,
) -> jboolean {
    let (Ok(url), Ok(page), Ok(kind), Ok(method)) = (
        env.get_string(&url),
        env.get_string(&page),
        env.get_string(&kind),
        env.get_string(&method),
    ) else {
        return 0;
    };
    let (url, page, kind, method): (String, String, String, String) =
        (url.into(), page.into(), kind.into(), method.into());
    catch_unwind(|| active().is_some_and(|engine| matches(&engine, &url, &page, &kind, &method)))
        .unwrap_or(false) as jboolean
}

// Browser rule updates must never replace the domain-only VPN rules.
static APP_ADS: OnceLock<Engine> = OnceLock::new();

#[no_mangle]
pub extern "system" fn Java_com_duckduckgo_adblocking_impl_BraveNative_initializeAppAds(
    env: JNIEnv,
    _: JObject,
    data: JByteArray,
) -> jboolean {
    let Ok(bytes) = env.convert_byte_array(data) else {
        return 0;
    };
    catch_unwind(|| {
        let mut engine = Engine::default();
        if engine.deserialize(&bytes).is_err() {
            return false;
        }
        APP_ADS.get_or_init(|| engine);
        true
    })
    .unwrap_or(false) as jboolean
}

fn blocks_app_domain(engine: &Engine, host: &str) -> bool {
    let host = host.strip_suffix('.').unwrap_or(host);
    if host.len() > 253
        || !host.contains('.')
        || host.split('.').any(|label| {
            label.is_empty()
                || label.len() > 63
                || label.starts_with('-')
                || label.ends_with('-')
                || !label
                    .bytes()
                    .all(|c| c.is_ascii_alphanumeric() || c == b'-')
        })
        || !host
            .rsplit('.')
            .next()
            .unwrap_or("")
            .bytes()
            .any(|c| c.is_ascii_alphabetic())
    {
        return false;
    }
    let url = format!("https://{}/", host.to_ascii_lowercase());
    matches(engine, &url, &url, "other", "GET")
}

#[no_mangle]
pub extern "system" fn Java_com_duckduckgo_adblocking_impl_BraveNative_shouldBlockAppDomain(
    mut env: JNIEnv,
    _: JObject,
    domain: JString,
) -> jboolean {
    let Ok(host) = env.get_string(&domain) else {
        return 0;
    };
    let host: String = host.into();
    catch_unwind(|| {
        APP_ADS
            .get()
            .is_some_and(|engine| blocks_app_domain(engine, &host))
    })
    .unwrap_or(false) as jboolean
}

fn recompile(bytes: &[u8]) -> Option<Vec<u8>> {
    if bytes.len() > 16 * 1024 * 1024 {
        return None;
    }
    let engine = filters::compile_update(std::str::from_utf8(bytes).ok()?)?;
    if !matches(
        &engine,
        "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
        "https://news.example/",
        "script",
        "GET",
    ) || matches(
        &engine,
        "https://news.example/main.js",
        "https://news.example/",
        "script",
        "GET",
    ) {
        return None;
    }
    Some(engine.serialize())
}

// Remote updates enter as bounded UTF-8 lists. Never deserialize downloaded engine snapshots.
#[no_mangle]
pub extern "system" fn Java_com_duckduckgo_adblocking_impl_BraveNative_compileLists(
    env: JNIEnv,
    _: JObject,
    input: JByteArray,
) -> jbyteArray {
    let Ok(data) = env.convert_byte_array(input) else {
        return ptr::null_mut();
    };
    let Ok(Some(out)) = catch_unwind(|| recompile(&data)) else {
        return ptr::null_mut();
    };
    env.byte_array_from_slice(&out)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}

fn page_script(engine: &Engine, page: &str, tokens: &str) -> Option<String> {
    let resources = engine.url_cosmetic_resources(page);
    let mut selectors = resources.hide_selectors;
    if !resources.generichide && tokens.len() <= 96 * 1024 {
        if let Ok((classes, ids)) = serde_json::from_str::<(Vec<String>, Vec<String>)>(tokens) {
            selectors.extend(engine.hidden_class_id_selectors(classes, ids, &resources.exceptions));
        }
    }
    selectors.retain(|css| css.len() <= 2048 && !css.contains(['{', '}', '@', ';', '\0']));
    let css = serde_json::to_string(&selectors).ok()?;
    let scriptlets = resources.injected_script;
    let url = serde_json::to_string(page.split('#').next()?).ok()?;
    Some(
        include_str!("page.js")
            .replace("/*SCRIPTLETS*/", &scriptlets)
            .replacen("/*SELECTORS*/", &css, 1)
            .replacen("/*PAGE*/", &url, 1),
    )
}

#[no_mangle]
pub extern "system" fn Java_com_duckduckgo_adblocking_impl_BraveNative_pageScript(
    mut env: JNIEnv,
    _: JObject,
    page: JString,
    tokens: JString,
) -> jstring {
    let (Ok(page), Ok(tokens)) = (env.get_string(&page), env.get_string(&tokens)) else {
        return ptr::null_mut();
    };
    let (page, tokens): (String, String) = (page.into(), tokens.into());
    let Ok(Some(script)) = catch_unwind(|| page_script(active()?.as_ref(), &page, &tokens)) else {
        return ptr::null_mut();
    };
    env.new_string(script)
        .map(|s| s.into_raw())
        .unwrap_or(ptr::null_mut())
}
#[cfg(test)]
mod tests {
    use super::*;
    use adblock::{lists::ParseOptions, FilterSet};

    #[test]
    fn app_rules_only_match_whole_domains() {
        let engine = filters::compile_app_ads(
            "||ads.example.org^\n@@||ok.ads.example.org^\n||media.example.org/preroll\n||cdn.example.org^$script",
        );
        assert!(blocks_app_domain(&engine, "A.AdS.Example.org."));
        for host in [
            "ok.ads.example.org",
            "notads.example.org",
            "media.example.org",
            "cdn.example.org",
            "ads.example.org/abc",
            "x@ads.example.org",
            "a..ads.example.org",
            "127.0.0.1",
            "::1",
            "",
            "ads.example.org:443",
        ] {
            assert!(!blocks_app_domain(&engine, host), "{host}");
        }
    }

    #[test]
    fn app_snapshot_separates_ads_from_shared_services() {
        let rules = filters::compile_app_ads(include_str!("../easylist.txt")).serialize();
        let mut engine = Engine::default();
        engine.deserialize(&rules).unwrap();
        for host in [
            "googleads.g.doubleclick.net",
            "pagead2.googlesyndication.com",
            "ads.unity3d.com",
            "ms.applovin.com",
            "ads.inmobi.com",
            "ads.vungle.com",
        ] {
            assert!(blocks_app_domain(&engine, host), "{host}");
        }
        for host in [
            "graph.facebook.com",
            "google.com",
            "youtube.com",
            "google-analytics.com",
            "api.stripe.com",
            "fonts.googleapis.com",
            "github.com",
            "unity3d.com",
        ] {
            assert!(!blocks_app_domain(&engine, host), "{host}");
        }
    }

    #[test]
    fn checks_real_rules_and_respects_exceptions() {
        let mut set = FilterSet::new(false);
        set.add_filter_list(
            "||ads.example^$script,third-party\n@@||ads.example/allowed.js$script".into(),
            ParseOptions::default(),
        );
        let engine = Engine::new_with_filter_set(set);
        let page = "https://news.test/";
        let ad = "https://ads.example/banner.js";
        assert!(matches(&engine, ad, page, "script", "GET"));
        assert!(!matches(
            &engine,
            "https://ads.example/allowed.js",
            page,
            "script",
            "GET"
        ));
        assert!(!matches(&engine, ad, page, "image", "GET"));
        assert!(!matches(
            &engine,
            ad,
            "https://ads.example/",
            "script",
            "GET"
        ));
        assert!(!matches(&engine, "invalid", page, "script", "GET"));
        assert!(load(b"invalid rules").is_none());
    }

    #[test]
    fn rejects_incomplete_or_invalid_filter_updates() {
        assert!(recompile(&[0xff]).is_none());
        assert!(recompile(b"").is_none());
        assert!(recompile(&vec![0; 16 * 1024 * 1024 + 1]).is_none());
        assert!(recompile(include_bytes!("../easylist.txt")).is_none());
    }

    #[test]
    fn accepts_a_complete_update_and_rejects_extra_sources() {
        let sources: Vec<serde_json::Value> = serde_json::from_str(filters::MANIFEST).unwrap();
        let mut update = sources
            .iter()
            .map(|s| std::fs::read_to_string(s["file"].as_str().unwrap()).unwrap())
            .collect::<Vec<_>>()
            .join("\0");
        assert!(recompile(update.as_bytes()).is_some());
        update.push('\0');
        assert!(recompile(update.as_bytes()).is_none());
    }

    fn compiled_rules() -> Vec<u8> {
        if let Ok(dir) = std::env::var("DILOBRA_ADBLOCK_ASSETS_OUT") {
            if let Ok(bytes) = std::fs::read(format!("{dir}/dilobra-easylist.dat")) {
                return bytes;
            }
        }
        if let Ok(bytes) = std::fs::read("../src/main/assets/dilobra-easylist.dat") {
            return bytes;
        }
        let sources: Vec<serde_json::Value> = serde_json::from_str(filters::MANIFEST).unwrap();
        let texts = sources
            .iter()
            .map(|s| std::fs::read_to_string(s["file"].as_str().unwrap()).unwrap())
            .collect::<Vec<_>>();
        let lists = texts.iter().map(String::as_str).collect::<Vec<_>>();
        filters::compile_bundled(&lists).unwrap().serialize()
    }

    #[test]
    fn filter_tracker_probes_but_allow_media_and_first_party_content() {
        let rules = compiled_rules();
        let engine = load(&rules).unwrap();
        let page = "https://news.example/";
        assert!(matches(
            &engine,
            "https://www.google-analytics.com/analytics.js",
            page,
            "xmlhttprequest",
            "HEAD"
        ));
        for stream in [
            "https://media.example/album.mp3",
            "https://video.example/v.m3u8",
            "https://r1---sn-abc.googlevideo.com/videoplayback?itag=251",
        ] {
            assert!(!matches(&engine, stream, page, "media", "GET"));
            assert!(!matches(&engine, stream, page, "xmlhttprequest", "GET"));
        }
        assert!(!matches(
            &engine,
            "https://news.example/logo.svg",
            page,
            "image",
            "GET"
        ));
    }

    #[test]
    fn bundled_rules_block_ads_and_allow_page_resources() {
        let rules = compiled_rules();
        let engine = load(&rules).unwrap();
        let page = "https://news.example/";
        assert!(matches(
            &engine,
            "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
            page,
            "script",
            "GET"
        ));
        assert!(!matches(
            &engine,
            "https://news.example/article.js",
            page,
            "script",
            "GET"
        ));
    }
}
