"use strict";
let state = null;
let engine;
let sequence = 0;
const models = [];

function invoke(name, args, transfer = []) {
    return new Promise((resolve, reject) => {
        const id = ++sequence;
        engine.onerror = reject;
        engine.onmessage = ({data}) => {
            if (data.id !== id || data.error) reject(new Error("Engine error"));
            else resolve(data.result);
        };
        engine.postMessage({id, name, args}, transfer);
    });
}

async function asset(name) {
    const response = await fetch("/" + name, {credentials: "omit", cache: "no-store"});
    if (!response.ok) throw new Error("Missing local data");
    return response.arrayBuffer();
}

async function program(name) {
    return URL.createObjectURL(new Blob([await asset(name)], {type: "text/javascript"}));
}

async function initialize(packs) {
    state = null;
    try {
        engine = new Worker(await program("translator-worker.js"));
        const glue = await program("bergamot-translator-worker.js");
        const wasm = await asset("bergamot-translator-worker.wasm");
        await invoke("initialize", [{glue, wasm}], [wasm]);
        for (const {from, to, files} of packs) {
            const model = await asset(files.model);
            const shortlist = await asset(files.lex);
            const vocabs = files.vocab ? [await asset(files.vocab)] :
                [await asset(files.srcvocab), await asset(files.trgvocab)];
            const pair = {from, to};
            await invoke("loadTranslationModel", [pair, {model, shortlist, vocabs}], [model, shortlist, ...vocabs]);
            models.push(pair);
        }
        state = true;
    } catch {
        state = false;
    }
}

async function translate(lines) {
    state = null;
    try {
        const texts = lines.map(text => ({text, html: false, qualityScores: false}));
        const outputs = await invoke("translate", [{models, texts}]);
        state = outputs.map(value => value.target.text);
    } catch {
        state = false;
    }
}
