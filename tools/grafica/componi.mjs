// Compone la grafica del Play Store con Chromium (Playwright). Istruzioni in LEGGIMI.md.
//   node tools/grafica/componi.mjs [cartella di uscita] [scena…]
import { createServer } from 'node:http';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { createRequire } from 'node:module';
import { basename, dirname, extname, join, normalize, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const { chromium } = createRequire(import.meta.url)('playwright');
const here = dirname(fileURLToPath(import.meta.url));
const repo = resolve(here, '../..');
const site = resolve(process.env.BCW_LP ?? join(repo, '../BCW-lp'));
const [out, ...only] = process.argv.slice(2);

// Scena, file, larghezza, altezza e densità. Senza una cartella di uscita ogni file va al suo posto nella repo.
const STORE = 'docs/play-store';
const SCENES = [
  ...['dashboard', 'voti', 'e-se-prendessi', 'orario', 'lezione-in-corso', 'widget', 'piano-di-studio', 'colori']
    .map((title, i) => [`telefono-${i + 1}`, `${STORE}/telefono-0${i + 1}-${title}.png`, 360, 640, 4]),
  ...['orario', 'dashboard', 'voti', 'bacheca'].map((title, i) => [`tablet-${i + 1}`, `${STORE}/tablet-0${i + 1}-${title}.png`, 1280, 720, 2]),
  ['in-primo-piano', `${STORE}/in-primo-piano-1024x500.png`, 1024, 500, 1],
  ['icona', `${STORE}/icona-512x512.png`, 512, 512, 1],
  ['icona-sfondo', 'app/src/main/res/drawable-nodpi/ic_launcher_background.webp', 432, 432, 1],
  ['banner', 'docs/banner.png', 1920, 480, 1],
  ['schermate', 'docs/screenshots.png', 1296, 688, 2],
].filter(([name]) => !only.length || only.some((o) => name.startsWith(o)));

// Un server locale con la landing page in /lp, le schermate in /schermate e questa cartella nella radice.
const ROOTS = [['/lp/', site], ['/schermate/', join(repo, 'app/build/screenshots')], ['/', here]];
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.png': 'image/png', '.woff2': 'font/woff2' };
const server = createServer(async (request, response) => {
  const path = normalize(decodeURIComponent(new URL(request.url, 'http://x').pathname));
  const [prefix, root] = ROOTS.find(([p]) => path.startsWith(p));
  try {
    const data = await readFile(join(root, path.slice(prefix.length)));
    response.writeHead(200, { 'content-type': TYPES[extname(path)] ?? 'application/octet-stream' }).end(data);
  } catch {
    response.writeHead(404).end();
  }
}).listen(0, '127.0.0.1');
await new Promise((r) => server.on('listening', r));
const base = `http://127.0.0.1:${server.address().port}`;

// La luce è WebGL: senza scheda grafica la disegna SwiftShader. «Riduci movimento» la ferma all'istante 0.
const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
// Le schermate di Chromium sono a 24 bit: l'icona del Play Store ne vuole 32, lo sfondo di quella dell'app è un WebP.
const encode = async (page, png, type) => Buffer.from(await page.evaluate(async ([data, type]) => {
  const image = await createImageBitmap(await (await fetch(`data:image/png;base64,${data}`)).blob());
  const canvas = Object.assign(document.createElement('canvas'), { width: image.width, height: image.height });
  canvas.getContext('2d').drawImage(image, 0, 0);
  return canvas.toDataURL(type, 0.95).split(',')[1];
}, [png.toString('base64'), type]), 'base64');

const queue = [...SCENES];
let failed = false;
await Promise.all([0, 1, 2].map(async () => {
  for (let scene; (scene = queue.shift());) {
    const [name, file, width, height, deviceScaleFactor] = scene;
    const page = await browser.newPage({ viewport: { width, height }, deviceScaleFactor, reducedMotion: 'reduce' });
    const problem = (text) => { failed = true; console.error(name, text); };
    page.on('pageerror', (e) => problem(e.message));
    page.on('response', (r) => { if (r.status() >= 400 && !r.url().endsWith('favicon.ico')) problem(`manca ${r.url()}`); });
    await page.goto(`${base}/scena.html?s=${name}`);
    await page.waitForSelector('body[data-ready]', { timeout: 30_000 });
    console.log(name, `titolo largo ${await page.getAttribute('body', 'data-ready')} su ${width}`);
    const image = await page.screenshot();
    const path = out ? join(out, basename(file)) : join(repo, file);
    await mkdir(dirname(path), { recursive: true });
    await writeFile(path, name.startsWith('icona') ? await encode(page, image, file.endsWith('.webp') ? 'image/webp' : 'image/png') : image);
    await page.close();
  }
}));
await browser.close();
server.close();
process.exit(failed ? 1 : 0);
