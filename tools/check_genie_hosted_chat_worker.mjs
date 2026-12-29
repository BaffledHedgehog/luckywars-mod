import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { replayCheck } from './genie_chat_verify.mjs';
import { chatCookies, probeHostedChat, runHostedWish } from './genie_hosted_chat_worker.mjs';

const origin = 'https://chatgpt.com';
const conversation = origin + '/c/test-wish';
const receipt = { ok: true, verifier: 'test-verifier', program_sha256: 'program', contract_sha256: 'contract' };
const reply = JSON.stringify({ decision: 'grant', program: { large: 'wish'.repeat(7_000) }, receipt });
const request = {
    adapter: '({})',
    prompt: 'Text and "quotes".\nSecond line stays text.',
    files: ['/request with spaces/verify_genie_program.py', '/request with spaces/contract.json',
        '/request with spaces/game_knowledge.json']
};

function scenario(options = {}) {
    let url = 'about:blank';
    let selected = options.controls ? 'GPT-5.6 High' : 'GPT-5.6 Medium';
    let chat = !options.controls;
    let menuOpen = false;
    let sent = false;
    let reloaded = false;
    let now = 0;
    let gaveWrongReceipt = false;
    const events = [];
    const timing = {
        clock: () => now, pause: async ms => { now += ms; }, timeout: 10_000, interval: 1_000, reloadAfter: 3_000
    };
    const upload = {
        evaluate: async () => !options.fileChooser,
        setInputFiles: async (files, {timeout}) => {
            events.push(['input files', files]);
            if (timeout < 30_000 || options.failUpload) throw new Error('Attachment timeout');
        },
        click: async () => { events.push('native attachment picker'); }
    };
    const textBox = {
        isVisible: async () => !options.hiddenComposer,
        isEditable: async () => !options.readOnlyComposer,
        fill: async text => { events.push(['fill', text]); }
    };
    const page = {
        url: () => url,
        goto: async target => {
            events.push(['navigate', target]);
            url = options.redirect ?? target;
            return { status: () => options.http ?? 200 };
        },
        evaluate: async expression => {
            if (typeof expression === 'function') return options.challenge ?? false;
            if (sent && options.forbidResponseDOM) assert.fail('HTTP-backed replies must not depend on DOM rendering');
            if (expression.includes('const button=')) return { active: true };
            if (expression.includes("getAttribute('aria-checked')")) return { selected: false };
            if (expression.includes('document.activeElement')) return { focused: true };
            if (expression.includes('open:document.querySelector')) return { open: menuOpen };
            if (!sent || options.waitForReload && !reloaded) {
                return { url, selected, chat: String(chat), work: String(!chat),
                    exactModel: !options.wrongModel && selected.endsWith('Medium') && (!options.modern || options.solSelected && (menuOpen || options.drafted)), replies: [],
                    modernModelPicker: !!options.modern, modelMenuOpen: menuOpen, modelLocked: !!options.drafted,
                    olderModelsVisible: !!options.older && !options.submenu,
                    modelSubmenuVisible: !!options.nested && !options.older && !options.submenu,
                    modelSelectionLocked: !!options.lockedModel,
                    family56Medium: !options.wrongModel && selected.endsWith('Medium'),
                    modelChoicesVisible: !options.nested || !!options.submenu,
                    solSelected: !!options.solSelected, selectedEffort: selected.endsWith('Medium') ? 'medium' : 'high' };
            }
            if (expression.includes('text.slice(')) {
                const [, a, b] = /text\.slice\((\d+),(\d+)\)/.exec(expression);
                return { url, message: 'assistant-1', length: reply.length, text: reply.slice(Number(a), Number(b)) };
            }
            const executions = options.wrongReceiptFirst && !gaveWrongReceipt
                ? [{ ...receipt, program_sha256: 'wrong' }] : [receipt];
            gaveWrongReceipt = true;
            return { url, replies: [{ message: 'assistant-1', length: reply.length, closed: true }], executions };
        },
        locator: selector => ({
            waitFor: async () => { if (options.loggedOut) throw new Error('model is absent'); },
            evaluate: async () => {
                assert.ok(selector.includes('Send'));
                assert.equal(sent, false, 'the native submit handler runs once');
                sent = true; url = conversation; events.push('submit'); options.cancelOnSend?.abort();
            },
            click: async () => {
                if (selector.includes('Send')) {
                    assert.equal(sent, false, 'the accepted turn is never submitted twice');
                    sent = true;
                    url = conversation;
                    events.push('submit');
                    options.cancelOnSend?.abort();
                } else if (selector.includes('Select ChatGPT model')) {
                    if (options.modalTrigger && menuOpen) throw new Error('modal menu blocks pointer input on its trigger');
                    assert.ok(!options.modern || !options.drafted, 'the real composer locks model selection once text is entered');
                    menuOpen = !menuOpen;
                    events.push('model menu');
                } else if (selector.includes('gpt-5-6-thinking')) {
                    events.push('model family');
                } else assert.fail(selector);
            }
        }),
        getByRole: (role, input) => {
            assert.equal(input.exact, true);
            if (role === 'textbox' && input.name === 'Ask ChatGPT') return { ...textBox,
                fill: async text => { options.drafted = true; await textBox.fill(text); } };
            if (input.name === 'Log in') return { first: () => ({ isVisible: async () => !!options.loggedOut }) };
            if (role === 'menuitem' && ['Select model', 'Older models'].includes(input.name)) return { click: async () => {
                if (options.older) assert.equal(input.name, 'Older models');
                options.submenu = true; events.push('model submenu');
            } };
            if (role === 'menuitemradio' && input.name instanceof RegExp && input.name.test('GPT-5.6 Sol Leaving on December 23')) return { click: async () => {
                options.solSelected = true; events.push('sol model');
            } };
            if (role === 'button' && input.name === 'Chat') return { click: async () => { chat = true; events.push('chat mode'); } };
            if (role === 'button' && input.name === 'Stop') return { click: async () => { events.push('stop'); } };
            assert.fail(`Unexpected role: ${role}/${input.name}`);
        },
        getByLabel: (label, input) => {
            assert.equal(label, 'Attach files');
            assert.equal(input.exact, true);
            return upload;
        },
        keyboard: { press: async key => {
            if (key === 'Escape') { menuOpen = false; events.push('dismiss model menu'); return; }
            assert.equal(key, 'ArrowLeft');
            if (!options.wrongModel) selected = 'GPT-5.6 Medium';
            events.push('medium effort');
        } },
        waitForEvent: async event => {
            assert.equal(event, 'filechooser');
            return { setFiles: async files => { events.push(['chooser files', files]); } };
        },
        reload: async () => {
            assert.equal(sent, true);
            assert.equal(reloaded, false);
            reloaded = true;
            events.push('reload');
            return { status: () => options.reloadHttp ?? 200 };
        },
        close: async () => { events.push('close'); }
    };
    return { events, timing, context: { newPage: async () => { events.push('new page'); return page; } } };
}

const native = scenario({ controls: true, fileChooser: true, wrongReceiptFirst: true });
assert.deepEqual(await runHostedWish(native.context, request, undefined, native.timing), { reply, executions: [receipt] });
assert.ok(native.events.includes('chat mode') && native.events.includes('medium effort'));
assert.ok(native.events.includes('native attachment picker'));
assert.deepEqual(native.events.find(e => e[0] === 'chooser files'), ['chooser files', request.files]);
assert.deepEqual(native.events.find(e => e[0] === 'fill'), ['fill', request.prompt]);
assert.equal(native.events.filter(e => e === 'submit').length, 1);
assert.equal(native.events.at(-1), 'close');

const direct = scenario({ waitForReload: true });
assert.equal((await runHostedWish(direct.context, request, undefined, direct.timing)).reply, reply);
assert.deepEqual(direct.events.find(e => e[0] === 'input files'), ['input files', request.files]);
assert.equal(direct.events.filter(e => e === 'reload').length, 1);
assert.equal(direct.events.filter(e => e === 'submit').length, 1);

const failedUpload = scenario({ failUpload: true });
await assert.rejects(runHostedWish(failedUpload.context, request, undefined, failedUpload.timing), /Chat upload failed/);
assert.equal(failedUpload.events.filter(e => e[0] === 'input files').length, 1);
assert.ok(!failedUpload.events.includes('submit'));
assert.equal(failedUpload.events.at(-1), 'close');

const probe = scenario({ controls: true });
assert.deepEqual(await probeHostedChat(probe.context, request.adapter, undefined, probe.timing), { ready: true });
assert.ok(probe.events.includes('medium effort'));
assert.equal(probe.events.at(-1), 'close');
assert.ok(!probe.events.some(e => ['submit', 'fill', 'input files', 'chooser files'].includes(Array.isArray(e) ? e[0] : e)));

const modern = scenario({ controls: true, modern: true });
assert.deepEqual(await probeHostedChat(modern.context, request.adapter, undefined, modern.timing), { ready: true });
assert.ok(modern.events.includes('sol model') && modern.events.includes('medium effort'));
assert.ok(!modern.events.includes('submit'));
const nested = scenario({ controls: true, modern: true, nested: true });
assert.deepEqual(await probeHostedChat(nested.context, request.adapter, undefined, nested.timing), { ready: true });
assert.ok(nested.events.includes('model submenu') && nested.events.includes('sol model'));
const older = scenario({ controls: true, modern: true, nested: true, older: true });
assert.deepEqual(await probeHostedChat(older.context, request.adapter, undefined, older.timing), { ready: true });
assert.ok(older.events.includes('model submenu') && older.events.includes('sol model'));
const lockedModel = scenario({ controls: true, modern: true, lockedModel: true });
await assert.rejects(probeHostedChat(lockedModel.context, request.adapter, undefined, lockedModel.timing),
    error => error.status === 'MODEL_UNAVAILABLE');
assert.ok(!lockedModel.events.includes('sol model') && !lockedModel.events.includes('submit'));
const regular56 = scenario({ modern: true, lockedModel: true });
assert.deepEqual(await probeHostedChat(regular56.context, request.adapter, undefined, regular56.timing, undefined, 'GPT-5.6'), { ready: true });
assert.ok(!regular56.events.includes('model menu') && !regular56.events.includes('sol model'));
const regularWish = scenario({ modern: true, lockedModel: true });
assert.equal((await runHostedWish(regularWish.context, { ...request, targetModel: 'GPT-5.6' }, undefined, regularWish.timing)).reply, reply);
assert.equal(regularWish.events.filter(e => e === 'submit').length, 1);
const modalTrigger = scenario({ controls: true, modern: true, modalTrigger: true });
assert.deepEqual(await probeHostedChat(modalTrigger.context, request.adapter, undefined, modalTrigger.timing), { ready: true });
assert.ok(modalTrigger.events.includes('dismiss model menu'));
const modernWish = scenario({ controls: true, modern: true });
assert.equal((await runHostedWish(modernWish.context, request, undefined, modernWish.timing)).reply, reply);
assert.equal(modernWish.events.filter(e => e === 'submit').length, 1);
assert.ok(!modernWish.events.slice(modernWish.events.findIndex(e => Array.isArray(e) && e[0] === 'fill')).includes('model menu'),
    'read the explicit locked model label after filling; never click the disabled picker');

const payloads = [{ name: 'contract.json', mimeType: 'application/json', buffer: Buffer.from('{}') }];
const buffered = scenario();
await runHostedWish(buffered.context, { ...request, filePayloads: payloads }, undefined, buffered.timing);
assert.deepEqual(buffered.events.find(e => e[0] === 'input files'), ['input files', payloads]);

const httpBacked = scenario({ forbidResponseDOM: true });
let observed = 0;
assert.deepEqual(await runHostedWish(httpBacked.context, { ...request,
    observeConversation: async () => ++observed < 3 ? { generating: true } : { generating: false, observation: { reply, executions: [receipt] } }
}, undefined, httpBacked.timing), { reply, executions: [receipt] });
assert.equal(httpBacked.events.filter(e => e === 'submit').length, 1);
assert.ok(!httpBacked.events.includes('reload'));

// A real successful program with its tool message omitted, as seen on hosted Sol.
const bundled = await readFile(new URL('./verify_genie_program.py', import.meta.url));
const schema = JSON.stringify({ language: 'luckywars-item-script', version: 1, canonical: 'unicode-utf16-bigdecimal-v2',
    events: ['use'], api: {}, limits: Object.fromEntries('nodes depth number_precision number_scale characters collection functions parameters instructions stack'
        .split(' ').map(key => [key, 4096])), opcodes: { CONST: { width: 2, pops: 0, pushes: 1 }, RETURN: { width: 1, pops: 1, pushes: 0 } } });
const valid = { decision: 'grant', program: { version: 1, state: {}, handlers: { use: 'test' },
    functions: { test: { parameters: ['event'], code: [['CONST', 0], ['RETURN']] } } },
    receipt: { ok: true, verifier: 'luckywars-script-1.2.0', functions: 1, instructions: 2,
        program_sha256: '85042ace111762b3c0814df5c091000dd35267fe298d87937141b45f1e564569',
        contract_sha256: 'abc2a0a671f883d95720d121880cd1a54fd500f30cad2602c1903ac5515b37a5' } };
async function hostedGrant(body, executions = [], checker = bundled) {
    const turn = scenario({ forbidResponseDOM: true });
    try {
        return await runHostedWish(turn.context, { ...request,
            observeConversation: async () => ({ generating: false, observation: { reply: body, executions } }),
            replayCheck: input => replayCheck(input, schema, checker)
        }, undefined, turn.timing);
    } finally { assert.equal(turn.events.filter(e => e === 'submit').length, 1); }
}
const json = JSON.stringify(valid);
assert.deepEqual((await hostedGrant(json)).executions, [valid.receipt]);
await assert.rejects(hostedGrant(json, [receipt]));
await assert.rejects(hostedGrant(json.replace('["CONST",0]', '["CONST",1]')));
await assert.rejects(hostedGrant(json.replace('"CONST"', '"UNRECOGNIZED"')));
await assert.rejects(hostedGrant(json.replace('"version":1', '"version":0,"version":1')));
await assert.rejects(hostedGrant(json, [], Buffer.from('not the bundled checker')));

for (const [options, status] of [
    [{ redirect: 'https://auth.openai.com/log-in' }, 'AUTH_REQUIRED'],
    [{ loggedOut: true }, 'AUTH_REQUIRED'],
    [{ http: 403 }, 'ACCESS_CHALLENGE'],
    [{ challenge: true }, 'ACCESS_CHALLENGE'],
    [{ http: 429 }, 'RATE_LIMITED'],
    [{ redirect: 'https://chatgpt.com.example/' }, 'UNEXPECTED_PAGE'],
    [{ hiddenComposer: true }, 'UNAVAILABLE']
]) {
    const failed = scenario(options);
    await assert.rejects(probeHostedChat(failed.context, request.adapter, undefined, failed.timing), { status });
    assert.equal(failed.events.at(-1), 'close');
    assert.ok(!failed.events.includes('submit'));
}

const mismatched = scenario({ wrongModel: true });
await assert.rejects(probeHostedChat(mismatched.context, request.adapter, undefined, mismatched.timing));
assert.ok(!mismatched.events.includes('submit'));

const interrupted = new AbortController();
const cancelled = scenario({ cancelOnSend: interrupted });
await assert.rejects(runHostedWish(cancelled.context, request, interrupted.signal, cancelled.timing), { status: 'CANCELLED' });
assert.equal(cancelled.events.filter(e => e === 'submit').length, 1);
assert.equal(cancelled.events.filter(e => e === 'stop').length, 1);
assert.equal(cancelled.events.at(-1), 'close');

const afterSendLimit = scenario({ waitForReload: true, reloadHttp: 429 });
await assert.rejects(runHostedWish(afterSendLimit.context, request, undefined, afterSendLimit.timing), { status: 'UNAVAILABLE' });
assert.equal(afterSendLimit.events.filter(e => e === 'submit').length, 1);
assert.equal(afterSendLimit.events.at(-1), 'close');

const cookie = { domain: '.chatgpt.com', path: '/', expires: -1, name: 'fixture', value: 'synthetic',
    secure: true, httpOnly: true, sameSite: 'Lax' };
assert.deepEqual(chatCookies({ cookies: [cookie], origins: [] }), [cookie]);
assert.throws(() => chatCookies({ cookies: [cookie, { ...cookie, domain: 'chatgpt.com.example' }] }),
    { status: 'INVALID_BROWSER_STATE' });
assert.throws(() => chatCookies({ cookies: [cookie], origins: [{ origin }] }), { status: 'INVALID_BROWSER_STATE' });

const { expires, ...exportFields } = cookie;
const editor = [
    { ...exportFields, domain: 'chatgpt.com', expirationDate: 1900000000.123, session: false,
        sameSite: 'no_restriction', hostOnly: true, storeId: '0' },
    { ...exportFields, name: 'session', session: true, sameSite: 'unspecified' },
    { ...exportFields, name: 'strict', sameSite: 'strict' },
    { ...exportFields, name: 'lax', sameSite: 'lax' },
];
assert.deepEqual(chatCookies(editor), [
    { ...cookie, domain: 'chatgpt.com', expires: 1900000000.123, sameSite: 'None' },
    { ...cookie, name: 'session', sameSite: 'Lax' },
    { ...cookie, name: 'strict', sameSite: 'Strict' },
    { ...cookie, name: 'lax', sameSite: 'Lax' },
]);
for (const invalid of [
    [],
    [...editor, { ...editor[0], domain: 'openai.com' }],
    [{ ...editor[0], expirationDate: '1900000000' }],
    [{ ...editor[0], sameSite: 'anywhere' }],
    [{ ...editor[0], sameSite: 2 }],
    [{ ...editor[0], session: 'true' }],
    [{ ...editor[0], value: 'x'.repeat(16385) }],
    Array(257).fill(editor[0]),
]) {
    assert.throws(() => chatCookies(invalid), { status: 'INVALID_BROWSER_STATE' });
}

console.log('GENIE_HOSTED_CHAT_WORKER_PASS owned tab, exact UI, attachments, verifier witness, no-submit probe, challenges, cancellation and cookie scope');
