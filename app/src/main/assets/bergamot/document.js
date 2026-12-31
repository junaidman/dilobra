(key => {
    const items = [];
    const ignore = "script,style,noscript,textarea,input,select,pre,code,kbd,svg,math,iframe,template,[hidden],[aria-hidden=true],[translate=no],.notranslate";
    const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    let total = 0;
    let truncated = false;
    let node;
    while ((node = walker.nextNode())) {
        const parent = node.parentElement;
        const raw = node.data;
        if (!parent || parent.isContentEditable || parent.closest(ignore) || !/\p{L}/u.test(raw)) continue;
        if (!parent.getClientRects().length || getComputedStyle(parent).visibility === "hidden") continue;
        if (total + raw.length > 180000 || items.length >= 3500) {
            truncated = true;
            break;
        }
        const text = raw.trim();
        if (/^https?:\/\/\S+$/i.test(text)) continue;
        items.push({node, raw, text});
        total += raw.length;
    }

    let cursor = 0;
    const session = {
        next() {
            const lines = [];
            let size = 0;
            for (let i = cursor; i < items.length && lines.length < 32 && size < 1800; i++) {
                lines.push(items[i].text);
                size += items[i].text.length;
            }
            return lines;
        },
        apply(values) {
            for (const value of values) {
                const item = items[cursor++];
                if (item.node.isConnected && item.node.data === item.raw && value.trim()) {
                    item.output = item.raw.replace(item.text, () => value);
                    item.node.data = item.output;
                }
            }
            return cursor;
        },
        undo() {
            for (const {node, output, raw} of items) {
                if (output !== undefined && node.isConnected && node.data === output) node.data = raw;
            }
            delete window[key];
        }
    };
    window[key] = session;
    return [items.length, truncated];
})
