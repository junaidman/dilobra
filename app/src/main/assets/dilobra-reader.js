// Extract readable text from the rendered page without changing it or loading resources.
(() => {
    const excluded = 'nav,aside,footer,form,button,dialog,[hidden],[inert],[aria-hidden="true"],' +
        '[role="navigation"],[role="complementary"],[role="advertisement"],' +
        '.ad,.ads,.advertisement,.sponsored,.related,.comments,.newsletter,.social-share';
    const text = node => (node.innerText || '').replace(/[ \t]+/g, ' ').trim();
    const visible = node => !node.closest(excluded) && node.getClientRects().length &&
        getComputedStyle(node).visibility !== 'hidden';
    const blocks = [];
    const candidates = new Map();
    const preferred = 'article,main,[role="main"],[itemprop="articleBody"]';
    const nodes = document.querySelectorAll('p,h2,h3,h4,blockquote,li,pre,figcaption');
    for (let i = 0; i < Math.min(nodes.length, 4500); i++) {
        const node = nodes[i];
        if (!visible(node) || node.querySelector('p,li,pre,blockquote')) continue;
        const value = text(node);
        if (!value || value.length < 2) continue;
        const linked = Array.from(node.querySelectorAll('a')).reduce((n, a) => n + text(a).length, 0);
        if (linked > value.length * 0.65) continue;
        blocks.push({node, value});
        if (value.length < 38 || node.matches('h2,h3,h4,figcaption')) continue;
        const weight = Math.min(value.length, 1000);
        const roots = new Set([node.closest(preferred), node.parentElement, node.parentElement?.parentElement]);
        for (const root of roots) {
            if (!root || root === document.documentElement) continue;
            const boost = root.matches('article,[itemprop="articleBody"]') ? 2.6 :
                root.matches('main,[role="main"]') ? 1.9 : root === document.body ? 0.2 : 1;
            candidates.set(root, (candidates.get(root) || 0) + weight * boost);
        }
    }
    const root = Array.from(candidates.entries()).sort((a,b) => b[1] - a[1])[0]?.[0];
    if (!root) return null;
    const heading = root.querySelector('h1') || document.querySelector('h1');
    const title = (heading && visible(heading) ? text(heading) : document.title).slice(0,350);
    const paragraphs = [];
    let length = 0;
    for (const {node,value} of blocks) {
        if (!root.contains(node) || value === title || value === paragraphs[paragraphs.length - 1]) continue;
        paragraphs.push(value.slice(0, 180000 - length));
        length += value.length;
        if (length >= 180000) break;
    }
    return length < 120 ? null : {title, body:paragraphs.join('\n\n')};
})()
