// The audience: letters cut from ticket paper, with faces. Drawn here so that index.html stays readable.
const INK = '#16201b'
const paper = { pink: ['#f1b9b8', '#c4807f'], yellow: ['#efdb8e', '#b99a3c'], blue: ['#a9cbe2', '#6b93ad'], green: ['#a9dbb8', '#5f9e75'], tan: ['#e4cda9', '#b3936a'], lilac: ['#cbbee6', '#8b7cb0'], red: ['#d8402b', '#8f2318'], cream: ['#fff6e6', '#cdb699'] }

// d: the letter in a 120 x 150 box. e: eyes. m: mouth. f: feet. a: shoulders.
const shapes = {
  S: { d: 'M112 36 L76 46 Q70 38 58 40 Q48 43 52 51 Q56 57 80 61 Q118 69 117 105 Q113 151 60 151 Q12 150 3 108 L42 99 Q47 114 61 113 Q74 111 72 102 Q69 95 46 90 Q6 82 7 47 Q12 1 60 0 Q102 1 112 36Z', e: [[40, 24], [68, 20]], m: [44, 66], f: [42, 78], a: [[8, 60], [114, 92]] },
  E: { d: 'M5 5 L113 0 L109 41 L50 43 L51 60 L99 57 L96 94 L52 96 L52 110 L115 106 L112 150 L8 147Z', e: [[30, 25], [60, 23]], m: [36, 42], f: [34, 84], a: [[12, 92], [108, 126]] },
  C: { d: 'M115 48 L76 57 Q72 42 60 42 Q45 44 45 76 Q46 108 61 109 Q73 108 77 94 L116 101 Q108 150 60 151 Q3 149 3 75 Q4 2 61 0 Q106 1 115 48Z', e: [[46, 24], [75, 21]], m: [25, 45], f: [42, 78], a: [[8, 92], [110, 118]] },
  O: { d: 'M61 0 Q119 3 118 75 Q117 150 58 150 Q1 147 2 76 Q4 3 61 0Z M60 62 Q43 64 45 90 Q47 114 61 113 Q78 111 76 86 Q75 62 60 62Z', e: [[44, 34], [74, 32]], m: [51, 49], f: [42, 78], a: [[10, 98], [112, 98]] },
  N: { d: 'M5 4 L46 0 L78 74 L76 3 L115 0 L117 148 L78 150 L44 78 L46 149 L4 147Z', e: [[24, 28], [96, 26]], m: [52, 84], f: [25, 98], a: [[8, 92], [114, 92]] },
  D: { d: 'M5 5 L56 0 Q119 6 118 76 Q116 148 54 150 L7 147Z M50 50 L51 106 Q76 104 76 77 Q75 52 50 50Z', e: [[34, 26], [64, 25]], m: [27, 43], f: [32, 74], a: [[9, 92], [114, 92]] },
  H: { d: 'M4 4 L45 0 L46 52 L74 51 L73 2 L116 5 L113 148 L74 150 L75 97 L46 98 L47 150 L6 147Z', e: [[25, 30], [95, 31]], m: [51, 70], f: [26, 94], a: [[9, 92], [112, 92]] },
  W: { d: 'M-3 4 L34 0 L43 78 L55 24 L73 23 L85 78 L90 0 L125 4 L108 149 L74 150 L64 100 L53 150 L19 147Z', e: [[19, 28], [106, 28]], m: [55, 62], f: [38, 90], a: [[10, 92], [116, 92]] },
}

// What they brought along.
const props = {
  popcorn: '<g class="popcorn"><path d="M84 104 L128 100 L122 150 L92 152Z" fill="#fff6e6"/><path d="M93 103 L102 102 L103 151 L97 151.500Z M110 101.500 L119 101 L115 150.500 L109 151Z" fill="#d8402b"/><path d="M84 104 q-6 -12 6 -14 q2 -10 12 -6 q8 -8 14 0 q12 -2 10 8 q6 6 0 9Z" fill="#fff0b8" stroke="#b99a3c" stroke-width="2"/></g>',
  specs: '<g stroke="#16201b" stroke-width="4"><path d="M12 11 L46 9 L45 38 L14 40Z" fill="#d8402b" fill-opacity=".55"/><path d="M50 9 L82 7 L79 36 L52 38Z" fill="#2b7fd8" fill-opacity=".55"/></g><path d="M80 10 L106 4" stroke="#16201b" stroke-width="5" stroke-linecap="round"/>',
  phones: '<path d="M12 40 Q20 -14 62 -13 Q104 -12 110 38" fill="none" stroke="#16201b" stroke-width="8" stroke-linecap="round"/><path d="M2 30 L18 26 L22 60 L6 62Z M102 26 L118 28 L116 60 L100 58Z" fill="#d8402b"/>',
  tophat: '<path d="M22 -2 L26 -40 L74 -42 L76 -4Z" fill="#16201b"/><path d="M6 2 L96 -5 L97 5 L7 12Z" fill="#26362e"/><path d="M25 -14 L75 -16 L76 -5 L24 -3Z" fill="#d8402b"/>',
  bow: '<path d="M84 -4 L64 -20 L62 8Z M88 -4 L110 -20 L110 8Z" fill="#d8402b"/><path d="M80 -10 h13 v13 h-13Z" fill="#8f2318"/>',
  usher: '<path d="M18 2 L22 -22 L78 -26 L84 -2Z" fill="#d8402b"/><path d="M18 -4 L84 -8 L84 0 L18 4Z" fill="#ffd75e"/><path d="M44 -20 l10 -1 l1 10 l-10 1Z" fill="#ffd75e"/>',
  beanie: '<path d="M0 6 Q4 -30 26 -30 Q46 -28 50 2Z" fill="#2b7fd8"/><path d="M-3 2 L53 -2 L53 9 L-3 13Z" fill="#fff6e6"/><circle cx="25" cy="-33" r="9" fill="#fff6e6"/>',
  leaf: '<path d="M58 4 Q56 -14 66 -20 M60 -8 Q44 -26 32 -16 Q42 -2 60 -8 M64 -14 Q78 -34 92 -22 Q82 -6 64 -14" fill="#5f9e75" stroke="#1e5c40" stroke-width="4" stroke-linejoin="round" stroke-linecap="round"/>',
  drink: '<g><path d="M-22 96 L12 93 L8 146 L-17 148Z" fill="#a9cbe2"/><path d="M-25 90 L15 87 L15 97 L-25 100Z" fill="#fff6e6"/><path d="M-4 90 L4 58 L16 55" fill="none" stroke="#d8402b" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/></g>',
}

const eye = ([x, y]) => `<g class="eye" style="transform-origin:${x}px ${y}px"><circle cx="${x}" cy="${y}" r="12.5" fill="#fff"/><g class="pupil"><circle cx="${x}" cy="${y}" r="6" fill="${INK}"/><circle cx="${x - 1.9}" cy="${y - 2.2}" r="1.8" fill="#fff"/></g></g>`

/** One letter, standing. */
export function critter(letter, colour, prop = '') {
  const s = shapes[letter], [fill, dark] = paper[colour], [[ax, ay], [bx, by]] = s.a, [mx, my] = s.m
  return `<svg class="critter" viewBox="-14 -36 150 224" aria-hidden="true"><g stroke="${INK}" stroke-width="7" stroke-linecap="round" stroke-linejoin="round" fill="none"><path class="leg" d="M${s.f[0]} 140 V180 h-11"/><path class="leg b" d="M${s.f[1]} 140 V180 h11"/></g><g class="body"><g stroke="${INK}" stroke-width="7" stroke-linecap="round" fill="none"><path class="arm" style="transform-origin:${ax}px ${ay}px" d="M${ax} ${ay} q-20 6 -17 27"/><path class="arm b" style="transform-origin:${bx}px ${by}px" d="M${bx} ${by} q22 6 19 27"/></g><path d="${s.d}" fill="${dark}" fill-rule="evenodd" transform="translate(6 5)"/><path d="${s.d}" fill="${fill}" fill-rule="evenodd"/><path class="smile" d="M${mx} ${my} q9 9 18 0" fill="none" stroke="${INK}" stroke-width="4.5" stroke-linecap="round"/><ellipse class="gasp" cx="${mx + 9}" cy="${my + 3}" rx="6" ry="7.5" fill="${INK}"/>${s.e.map(eye).join('')}${props[prop] ?? ''}</g></svg>`
}

export const audience = [['S', 'pink', 'drink'], ['E', 'yellow', 'specs'], ['C', 'blue', 'bow'], ['O', 'cream', 'phones'], ['N', 'green'], ['D', 'lilac', 'usher'], ['S', 'tan', 'leaf'], ['H', 'red', 'beanie'], ['O', 'yellow', 'popcorn'], ['W', 'blue']]
export const leaving = [['E', 'yellow', 'specs'], ['N', 'pink'], ['D', 'blue', 'tophat']]
