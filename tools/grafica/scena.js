// Compone una scena: il nome è in ?s=. Le schermate vengono da `StoreShots` (vedi LEGGIMI.md).
import { initLight } from '/lp/assets/js/light.js';

const name = new URLSearchParams(location.search).get('s');
const main = document.querySelector('main');
const shot = (file) => `/schermate/store-${file}.png`;

// L'ora a cui sono ferme le schermate (`StoreShots.now`).
const [HOUR, MINUTE] = ['10', '40'];
const STATUS = `<div class="status"><span>${HOUR}:${MINUTE}</span><svg viewBox="0 0 58 16"><path d="M9 14.6.6 5.2a12.3 12.3 0 0 1 16.8 0Z"/><path d="M34.5 14.2H22.4c-.8 0-1.2-.9-.6-1.5L33.4 1.6c.6-.6 1.6-.2 1.6.7v11.4c0 .3-.2.5-.5.5Z"/><path d="M42.5 3.5h10a3 3 0 0 1 3 3v4a3 3 0 0 1-3 3h-10a3 3 0 0 1-3-3v-4a3 3 0 0 1 3-3Zm13.8 3.2c.8 0 1.2.6 1.2 1.8s-.4 1.8-1.2 1.8Z"/></svg></div>`;
const screen = (file) => `<div class="screen">${STATUS}<i class="camera"></i><img src="${shot(file)}" alt=""></div>`;
const phone = (file) => `<div class="phone">${screen(file)}</div>`;
const tablet = (file) => `<div class="window"><div class="screen">${STATUS}<img src="${shot(file)}" alt=""></div></div>`;
const icon = (id) => `<svg><use href="/lp/assets/icons.svg#${id}"/></svg>`;

const THEMES = [['rosa', '#ffb1c6'], ['oro', '#e3c36c'], ['viola', '#cfbdfe'], ['verde', '#92d5ab'], ['blu', '#a5c8ff']];

const SCENES = {
  'telefono-1': ['Il registro,<br>migliorato.', phone('dashboard')],
  'telefono-2': ['Le medie<br>che ti servono.', phone('grades')],
  'telefono-3': ['E se prendessi<br>un <em>9</em>?', `<div class="card" style="top:186px"><img src="${shot('whatif')}" alt=""></div>`],
  'telefono-4': ["L'orario si<br>scrive da solo.", phone('day')],
  'telefono-5': ['La lezione,<br>in diretta.', `<div class="phone"><div class="screen lock">${STATUS}<i class="camera"></i><p class="date">Lun 25 gennaio</p><time>${HOUR}<br>${MINUTE}</time><div class="live"><img src="${shot('live')}" alt=""></div></div></div>`],
  'telefono-6': ['La giornata<br>sulla Home.', `<div class="home">${[['timetable', 1], ['now'], ['average'], ['agenda', 1]].map(([w, wide]) => `<img class="${wide ? 'wide' : ''}" src="${shot(`widget-${w}`)}" alt="">`).join('')}</div>`],
  'telefono-7': ['Cosa studiare,<br>e quando.', phone('plan')],
  'telefono-8': ['Il colore,<br>lo scegli tu.', `<div class="dots">${THEMES.map(([n, c]) => `<span><i class="${n === 'viola' ? 'on' : ''}" style="--c:${c}">${n === 'viola' ? icon('check') : ''}</i></span>`).join('')}</div><div class="strips">${THEMES.map(([n], i) => `<div style="--i:${i};background-image:url(${shot(`theme-${n}`)})"></div>`).join('')}</div>`],
  'tablet-1': ['La settimana, tutta insieme.', tablet('tablet-week')],
  'tablet-2': ["Le novità a colpo d'occhio.", tablet('tablet-dashboard')],
  'tablet-3': ['Le medie che ti servono.', tablet('tablet-grades')],
  'tablet-4': ['Letto e firmato.', tablet('tablet-notices')],
};

const widget = (file, left, top, width) => `<img class="widget" src="${shot(`widget-${file}`)}" alt="" style="left:${left}px;top:${top}px;width:${width}px">`;
const LOGO = `<svg class="mark" viewBox="-512 -512 1024 1024">${(await (await fetch('/lp/assets/img/favicon.svg')).text()).match(/<path[^>]*>/g).join('')}</svg>`;

const OTHERS = {
  icona: ['marchio', LOGO],
  'icona-sfondo': ['marchio', ''],
  'in-primo-piano': ['fascia', `<h1>Il registro,<br>migliorato.</h1>${widget('average', -28, -84, 238)}${widget('now', -28, 166, 238)}${widget('test', -28, 416, 238)}${widget('timetable', 814, -16, 486)}${widget('agenda', 814, 256, 486)}`],
  banner: ['fascia', `<h1>BCW<br>per Android.</h1>${widget('timetable', -40, 20, 420)}${widget('agenda', -40, 257, 420)}${widget('now', 392, 139, 203)}${widget('test', 1325, 139, 203)}${widget('average-wide', 1540, 20, 420)}${widget('timetable-tall', 1540, 235, 420)}`],
  schermate: ['fascia fila', ['dashboard', 'grades', 'day', 'plan'].map(phone).join('')],
};

if (SCENES[name]) {
  const [title, body] = SCENES[name];
  document.body.className = `${name.startsWith('tablet') ? 'tablet' : 'telefono'} ${Number(name.at(-1)) % 2 ? '' : 'mirror'}`;
  main.innerHTML = `<h1>${title}</h1>${body}`;
} else {
  [document.body.className, main.innerHTML] = OTHERS[name];
}
// Un solo corpo per tutte le otto: il più grande con cui sta anche il titolo più lungo.
document.body.style.setProperty('--title', '40px');

await document.fonts.ready;
await Promise.all([...document.images].map((i) => i.decode()));
initLight();
await new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)));
const range = document.createRange();
range.selectNodeContents(main.querySelector('h1') ?? main);
document.body.dataset.ready = Math.round(range.getBoundingClientRect().width);
