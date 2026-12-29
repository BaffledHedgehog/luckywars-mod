import { execFile } from 'node:child_process';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';

const checker = new URL('./verify_genie_program.py', import.meta.url);
const normalized = bytes => bytes.toString('utf8').replaceAll('\r\n', '\n');

// Only the checker installed in the image is executable. Neither uploaded Python,
// the model's answer nor any filenames from a request are ever executed.
export async function replayCheck(observation, contract, attachedChecker, signal) {
    if (observation.executions.length) return observation;
    let response;
    try { response = JSON.parse(observation.reply); } catch { return observation; }
    if (response?.decision !== 'grant' || !response.program || !response.receipt) return observation;
    if (normalized(await readFile(checker)) !== normalized(attachedChecker)) {
        throw new Error('Chat bundled verifier version failed');
    }
    signal?.throwIfAborted();
    const receipt = await new Promise((resolve, reject) => {
        const failure = () => reject(new Error('Chat isolated verifier failed'));
        const child = execFile(process.platform === 'win32' ? 'python' : 'python3',
            ['-I', '-B', '-S', fileURLToPath(new URL('./genie_chat_verify.py', import.meta.url))],
            { signal, timeout: 5000, killSignal: 'SIGKILL', maxBuffer: 4096, windowsHide: true,
                ...(process.getuid?.() === 0 ? { uid: 65534, gid: 65534 } : {}) },
            (error, stdout) => {
                if (error) return failure();
                try { resolve(JSON.parse(stdout)); } catch { failure(); }
            });
        child.stdin?.on('error', failure);
        // Preserve the original JSON tokens, including arbitrary precision numbers.
        child.stdin?.end(JSON.stringify([contract, observation.reply]));
    });
    // The usual worker still requires exact agreement with the model's receipt.
    return { reply: observation.reply, executions: [receipt] };
}
