// Usage: node render.mjs <props.json> [out.mp4]
import {bundle} from '@remotion/bundler';
import {renderMedia, selectComposition} from '@remotion/renderer';
import {existsSync, readFileSync, mkdirSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const [propsFile, outArg] = process.argv.slice(2);
const inputProps = propsFile ? JSON.parse(readFileSync(propsFile, 'utf8')) : undefined;
const output = path.resolve(outArg ?? path.join(here, 'out', 'reel.mp4'));
mkdirSync(path.dirname(output), {recursive: true});

// Reuse a preinstalled headless Chrome when present (no download needed).
const candidates = [
  process.env.REMOTION_BROWSER,
  '/opt/pw-browsers/chromium_headless_shell-1243/chrome-headless-shell-linux64/chrome-headless-shell',
].filter(Boolean);
const browserExecutable = candidates.find((p) => existsSync(p)) ?? null;

const serveUrl = await bundle({entryPoint: path.join(here, 'src/index.ts'), publicDir: path.join(here, 'public')});
const composition = await selectComposition({serveUrl, id: 'Reel', inputProps, browserExecutable});
let last = -1;
await renderMedia({
  composition,
  serveUrl,
  codec: 'h264',
  outputLocation: output,
  inputProps,
  browserExecutable,
  onProgress: ({progress}) => {
    const pct = Math.round(progress * 100);
    if (pct % 10 === 0 && pct !== last) console.log(`Rendering ${(last = pct)}%`);
  },
});
console.log(`Done: ${output} (${composition.width}x${composition.height}, ${(composition.durationInFrames / composition.fps).toFixed(1)}s)`);
