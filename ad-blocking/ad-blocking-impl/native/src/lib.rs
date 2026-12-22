//! Dilobra's WebView bridge to Brave's adblock-rust. No URL storage or network access.
use adblock::{request::Request, Engine};
use jni::{
    objects::{JByteArray, JObject, JString},
    sys::jboolean,
    JNIEnv,
};
use std::{panic::catch_unwind, sync::OnceLock};

// The single-thread feature is disabled. WebView can call this from multiple IO threads.
static ENGINE: OnceLock<Engine> = OnceLock::new();

fn load(data: &[u8]) -> Option<Engine> {
    let mut engine = Engine::default();
    engine.deserialize(data).ok()?;
    Some(engine)
}

fn matches(engine: &Engine, url: &str, page: &str, kind: &str, method: &str) -> bool {
    Request::new(url, page, kind, method)
        .is_ok_and(|request| engine.check_network_request(&request).should_block())
}

// Only the built-in asset, generated with the same pinned library, can reach this method.
#[no_mangle]
pub extern "system" fn Java_com_duckduckgo_adblocking_impl_BraveNative_initialize(
    env: JNIEnv,
    _: JObject,
    data: JByteArray,
) -> jboolean {
    if ENGINE.get().is_some() {
        return 1;
    }
    let Ok(bytes) = env.convert_byte_array(data) else {
        return 0;
    };
    if let Ok(Some(engine)) = catch_unwind(|| load(&bytes)) {
        let _ = ENGINE.set(engine);
    }
    ENGINE.get().is_some() as jboolean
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
    catch_unwind(|| {
        ENGINE
            .get()
            .is_some_and(|engine| matches(engine, &url, &page, &kind, &method))
    })
    .unwrap_or(false) as jboolean
}

#[cfg(test)]
mod tests {
    use super::*;
    use adblock::{lists::ParseOptions, FilterSet};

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
    fn bundled_rules_block_ads_and_allow_page_resources() {
        let rules = std::fs::read("../src/main/assets/dilobra-easylist.dat").unwrap();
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
