(() => {
    if (location.href.split('#')[0] !== /*PAGE*/ || !document.documentElement) return;
    const key = Symbol.for('dilobra.contentProtection');
    if (!document[key]) {
        const state = { selectors: new Set(), style: null };
        Object.defineProperty(document, key, { value: state });
        const scriptletGlobals = Object.create(null);
        try {
            /*SCRIPTLETS*/
        } catch {}
    }
    const state = document[key];
    const selectors = /*SELECTORS*/;
    if (!selectors.length) return;
    if (!state.style?.isConnected) {
        state.style = document.createElement('style');
        (document.head || document.documentElement).appendChild(state.style);
        state.selectors.clear();
    }
    const sheet = state.style.sheet;
    if (!sheet) return;
    for (const selector of selectors) {
        if (state.selectors.has(selector)) continue;
        try {
            sheet.insertRule(selector + '{display:none!important}', sheet.cssRules.length);
            state.selectors.add(selector);
        } catch {}
    }
})();
