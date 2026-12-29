import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import vm from "node:vm";
import { chatPageExpression } from './genie_chat_worker.mjs';

const source = readFileSync(new URL("./genie_chat_page.js", import.meta.url), "utf8");
const receipt = { ok: true, verifier: "luckywars-script-1.0.0", program_sha256: "test" };
function inspect({ selected = "Thinking effort\n5.6 Medium", chat = "true", work = "false",
    origin = "https://chatgpt.com", path = "/c/owned-test", output = true, fenced = false,
    stopVisible = false, stopDisabled = false, modern = false, sol = true, effort = 'medium', plain = false, partialMode = false, composer = true, inactiveModel = false } = {}) {
    const buttons = plain ? [] : partialMode ? [{ innerText: "Work", getAttribute: () => work }]
        : [{ innerText: "Chat", getAttribute: () => chat }, { innerText: "Work", getAttribute: () => work }];
    const final = { textContent: fenced ? "JSONCopy code" : JSON.stringify({ receipt }),
        closest: () => ({ getAttribute: () => "owned-reply" }),
        querySelector: selector => fenced && selector === "pre code" ? {textContent: JSON.stringify({ receipt })} : null };
    const main = {
        querySelectorAll: selector => selector === "button" ? buttons :
            selector.startsWith("[data-markdown") ? [final] :
            selector.includes('button[data-testid="stop-button"]') ? [{
                disabled: stopDisabled, getAttribute: () => null, getClientRects: () => stopVisible ? [{}] : []
            }] :
            selector === "pre.text-execution-output" && output ? [{ textContent: "stdout " + JSON.stringify(receipt) + "\nstderr diagnostics" }] : [],
    };
    const document = { querySelector: selector => selector === "main" ? main
        : selector.includes('role="textbox"') ? composer ? {} : null
        : { innerText: selected, getAttribute: name => modern ? ({ 'data-selected-reasoning-effort': effort, 'data-state': 'open', 'aria-controls': 'model-menu' })[name] ?? null : null },
        querySelectorAll: selector => selector.includes('menuitemradio')
            ? [{ textContent: 'GPT-5.6 Sol', getAttribute: () => String(sol), getClientRects: () => [{}], closest: () => inactiveModel ? {} : null }] : [],
        getElementById: () => ({}) };
    return vm.runInNewContext(chatPageExpression(source), { document, location: { origin, pathname: path, href: origin + path } });
}
const normal = inspect();
assert.equal(normal.exactModel, true);
assert.equal(normal.chat, "true");
assert.equal(normal.work, "false");
assert.equal(normal.generating, false, "the inactive hidden Stop control carries no progress");
assert.equal(inspect({ stopVisible: true }).generating, true, "visible Stop is proof of ongoing generation");
assert.equal(inspect({ stopVisible: true, stopDisabled: true }).generating, false, "disabled Stop is not an active turn");
assert.equal(normal.executions[0].program_sha256, "test");
assert.equal(JSON.parse(normal.replies[0].text).receipt.ok, true);
assert.equal(inspect({ selected: "Thinking effort 5.6 High" }).exactModel, false);
assert.equal(inspect({ selected: "6.2 Sol\nMedium", modern: true }).sol62Medium, true);
for (const selected of ["6.2 Sol Work Medium", "6.2 Astra Medium", "6.2 Sol High", "6.3 Sol Medium"])
    assert.equal(inspect({ selected, modern: true }).sol62Medium, false);
assert.equal(inspect({ selected: "6.2 Sol Medium", modern: true, effort: "high" }).sol62Medium, false);
assert.equal(inspect({ selected: "Thinking effort 6 Medium" }).exactModel, false);
assert.equal(inspect({ modern: true, selected: 'Medium' }).exactModel, true);
assert.equal(inspect({ modern: true, sol: false, selected: 'Medium' }).exactModel, false, 'Medium alone cannot identify the model');
assert.equal(inspect({ modern: true, effort: 'high' }).exactModel, false);
assert.equal(inspect({ modern: true, sol: false, selected: '5.6 Medium' }).exactModel, false,
    'the generic 5.6 label cannot distinguish Sol from the other 5.6 variants');
assert.equal(inspect({ modern: true, inactiveModel: true }).exactModel, false,
    'cached inert model controls cannot establish the active authorized model');
assert.equal(inspect({ output: false }).executions.length, 0, "a receipt in prose is not a code-execution witness");
assert.equal(JSON.parse(inspect({ fenced: true }).replies[0].text).receipt.ok, true);
assert.equal(inspect({ chat: "false", work: "true" }).work, "true");
assert.equal(inspect({ plain: true }).chat, "true", "ordinary Chat composer without a mode row");
assert.equal(inspect({ plain: true }).work, "false");
assert.equal(inspect({ partialMode: true, work: "true" }).chat, null, "a partial Work row cannot be treated as ordinary Chat");
assert.equal(inspect({ plain: true, composer: false }).chat, null, "missing composer cannot establish ordinary Chat");
assert.throws(() => inspect({ origin: "https://example.com" }), /Unexpected Chat origin/);
assert.throws(() => inspect({ path: "/g/private-unrelated-space" }), /conversation route/);
console.log("GENIE_CHAT_PAGE_PASS exact model, mode, native execution widgets, prose-only receipt, pending response and route guards");
