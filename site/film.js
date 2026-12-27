// Paper films. Each one is a drawing plus pose(t): where every piece of paper is at second t.
// The page plays them, and .github/pictures/film.mjs turns the same drawings into real video files.

const mix = (a, b, k) => '#' + [1, 3, 5].map(i => Math.round(parseInt(a.substr(i, 2), 16) * (1 - k) + parseInt(b.substr(i, 2), 16) * k).toString(16).padStart(2, '0')).join('')
const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v))
/** Colour (or number) at t from a list of [second, value]. */
function key(list, t) {
  let i = list.findIndex(k => k[0] > t)
  if (i < 0) return list.at(-1)[1]
  if (i === 0) return list[0][1]
  const [a, b] = [list[i - 1], list[i]], k = (t - a[0]) / (b[0] - a[0])
  return typeof a[1] === 'string' ? mix(a[1], b[1], k) : a[1] + (b[1] - a[1]) * k
}
const move = (x, y, more = '') => `translate(${x.toFixed(1)} ${y.toFixed(1)})${more}`

/** A piece of cut paper: the shape, and its darker edge showing behind it. */
const cut = (d, fill, dark, by = '3 3', more = '') => `<path d="${d}" fill="${dark}" transform="translate(${by})"/><path d="${d}" fill="${fill}" ${more}/>`
/** A sheet of water, or hills: the same bump again and again, wider than the picture. */
const sheet = (len, high, deep) => { let d = `M${-len} ${deep} V0`; for (let x = -len; x < 640 + len; x += len) d += ` q${len / 2} ${-high} ${len} 0`; return d + ` V${deep}Z` }
const eye = (x, y, r) => `<circle cx="${x}" cy="${y}" r="${r}" fill="#fff"/><circle cx="${x + r * .2}" cy="${y}" r="${r * .5}" fill="#16201b"/>`

const cloud = 'M0 34 L16 14 L40 18 L58 0 L92 4 L106 20 L134 18 L148 36 L112 46 L30 48Z'
const house = (x, y, w, h, wall, roof, lit = '#ffe08a') => `<g transform="translate(${x} ${y})">${cut(`M0 ${-h} L${w} ${-h - 2} L${w} 0 L0 0Z`, wall, '#16201b33')}${cut(`M-6 ${-h + 1} L${w * .45} ${-h - 24} L${w + 7} ${-h - 1}Z`, roof, '#16201b44')}<path d="M${w * .2} ${-h * .72} h${w * .22} v${h * .26} h${-w * .22}Z M${w * .6} ${-h * .74} h${w * .22} v${h * .26} h${-w * .22}Z" fill="${lit}"/></g>`

// ---------------------------------------------------------------- The Paper Boat
const cam = t => t < 160 ? t * 14 : 2240 + 140 * (1 - (1 - (Math.min(t, 180) - 160) / 20) ** 2)
const rain = Array.from({ length: 60 }, (_, i) => { const x = (i * 97) % 760, y = (i * 53) % 400; return `M${x} ${y} l-9 22` }).join('')
const boat = {
  title: 'The Paper Boat', length: 180,
  chapters: [[0, 'Harbour'], [52, 'The whale'], [98, 'Weather'], [146, 'Home']],
  draw: () => `<rect data-k="sky" width="640" height="360"/>
<g data-k="stars" fill="#fff6e6">${Array.from({ length: 26 }, (_, i) => `<path d="M${(i * 131) % 640} ${(i * 47) % 150 + 6} l2.4 3 l-2.400 3 l-2.400 -3Z"/>`).join('')}</g>
<g data-k="sun"><circle r="70" fill="#fff6e6" opacity=".22"/><circle r="50" fill="#fff6e6" opacity=".3"/><path data-k="disc" d="M0 -31 L13 -28 L25 -18 L31 -4 L29 12 L19 25 L4 31 L-12 28 L-25 18 L-31 3 L-28 -13 L-17 -26Z"/></g>
<g data-k="far"><path data-k="hills" d="M-40 214 L40 150 L120 190 L210 128 L300 196 L380 160 L470 200 L560 142 L660 206 L760 150 L860 200 L960 136 L1060 214Z"/></g>
<g data-k="c1">${cut(cloud, '#fff6e6', '#16201b22')}</g><g data-k="c2">${cut(cloud, '#fff6e6', '#16201b22')}</g><g data-k="c3">${cut(cloud, '#fff6e6', '#16201b22')}</g>
<path data-k="sea1" d="${sheet(64, 14, 180)}"/>
<g data-k="mid">
${house(20, 222, 44, 40, '#f1b9b8', '#d8402b')}${house(74, 224, 38, 58, '#efdb8e', '#1e5c40')}${house(122, 222, 50, 36, '#cbbee6', '#d8402b')}${house(182, 224, 36, 50, '#a9dbb8', '#5a2a1c')}
${cut('M4 218 L236 216 L240 236 L0 238Z', '#8a4a34', '#5a2a1c')}
<g transform="translate(1352 0)">${cut('M-70 236 L-48 208 L-8 196 L46 204 L78 238Z', '#5f7a6b', '#3b5147')}${cut('M-18 200 L-11 92 L15 91 L22 201Z', '#fff6e6', '#c9b9a0')}<path d="M-16 172 L20 171 L19 150 L-14.500 151Z M-13 128 L17.500 127 L16.500 108 L-12 109Z" fill="#d8402b"/>${cut('M-15 92 L-13 70 L17 69 L19 91Z', '#ffd75e', '#c27a00')}${cut('M-20 71 L2 50 L24 70Z', '#d8402b', '#8f2318')}</g>
<g transform="translate(1808 0)">${cut('M-40 226 L30 200 L300 192 L420 240 L-40 240Z', '#2f7a58', '#1a4d37')}${house(26, 204, 46, 42, '#a9cbe2', '#d8402b')}${house(84, 200, 40, 64, '#f1b9b8', '#5a2a1c')}${house(136, 198, 54, 40, '#efdb8e', '#1e5c40')}${house(202, 197, 42, 54, '#fff6e6', '#d8402b')}${cut('M-60 224 L40 222 L40 232 L-60 233Z', '#8a4a34', '#5a2a1c')}</g>
</g>
<g data-k="whale"><g transform="scale(1.15)">${cut('M-66 8 Q-62 -30 -14 -34 Q34 -34 58 -6 Q66 -26 84 -32 Q84 -12 74 0 Q88 4 96 18 Q78 20 62 10 Q36 34 -14 34 Q-58 34 -66 8Z', '#4f78c4', '#2c4a86', '4 5')}<path d="M-64 14 Q-40 24 0 24 Q30 24 48 16 Q30 34 -14 34 Q-54 34 -64 14Z" fill="#dfe9f7"/>${eye(-40, -4, 7)}<path d="M-58 12 q9 7 18 1" fill="none" stroke="#16201b" stroke-width="3" stroke-linecap="round"/></g></g>
<path data-k="spout" d="M0 0 Q-4 -26 -22 -30 Q-10 -40 0 -26 Q10 -40 22 -30 Q4 -26 0 0Z" fill="#fff6e6"/>
<path data-k="sea2" d="${sheet(80, 20, 170)}"/>
<g data-k="boat">
<path d="M0 -8 V-66" stroke="#5a2a1c" stroke-width="4" stroke-linecap="round"/>
${cut('M4 -64 L44 -16 L4 -12Z', '#fff6e6', '#d9b8a6')}${cut('M-4 -56 L-30 -14 L-4 -12Z', '#f1b9b8', '#c98886')}
<path data-k="flag" d="M0 -66 L20 -72 L16 -64 L20 -58Z" fill="#d8402b"/>
${cut('M-62 -8 L-20 -4 L0 -12 L20 -4 L62 -8 L40 26 L-40 26Z', '#efdb8e', '#b99a3c', '4 5')}<path d="M-20 -4 L0 26 L20 -4 L0 -12Z" fill="#f7eab4"/>
${eye(22, 6, 7)}${eye(40, 5, 7)}<path d="M25 17 q7 6 14 -1" fill="none" stroke="#16201b" stroke-width="3" stroke-linecap="round"/></g>
<path data-k="sea3" d="${sheet(110, 26, 160)}"/><path data-k="sea4" d="${sheet(150, 26, 120)}"/>
<g data-k="storm"><g data-k="s1">${cut(cloud, '#55606b', '#39424b')}</g><g data-k="s2">${cut(cloud, '#4a545e', '#333b43')}</g><g data-k="s3">${cut(cloud, '#5f6a75', '#39424b')}</g></g>
<path data-k="rain" d="${rain}" stroke="#dfe9f7" stroke-width="2" stroke-linecap="round"/>
<path data-k="bolt" d="M0 0 L-26 58 L-6 54 L-30 118 L22 42 L2 46 L20 0Z" fill="#ffe89a"/>
<g data-k="gull"><path data-k="wings" d="M-20 -8 Q-8 -12 0 0 Q8 -12 20 -8 Q8 -4 0 6 Q-8 -4 -20 -8Z" fill="#fff6e6"/></g>`,
  pose(t) {
    const c = cam(t), wild = key([[0, 0], [98, 0], [110, 1], [130, 1], [142, 0]], t), night = key([[0, 0], [158, 0], [170, 1]], t)
    const at = (x, f) => x - c * f
    const bx = 268 + 34 * Math.sin(t * .11), by = 246 + 5 * Math.sin(t * 1.9) + wild * 13 * Math.sin(t * 2.6 + 1)
    const leap = (t - 63) / 9, up = leap > 0 && leap < 1
    const day = (t + 14) / 172, sunX = 40 + 560 * day, sunY = 205 - 165 * Math.sin(Math.PI * clamp(day, 0, 1.2))
    const moon = t > 161
    const flash = [111.4, 119.2, 126.8].some(s => t > s && t < s + .32)
    const sky = [[0, '#ffc4ac'], [22, '#b9dff0'], [84, '#a5d5ec'], [106, '#6d8795'], [134, '#7f8fa8'], [150, '#f7b08a'], [160, '#d9788a'], [172, '#33407a'], [180, '#26315f']]
    const drift = (x, y, f, s) => ({ transform: move(((x - c * f) % 860 + 860) % 860 - 170, y, ` scale(${s})`), opacity: (1 - wild * .7) * (1 - night * .75) })
    return {
      focus: up ? [at(1300, 1) * .5 + bx * .5, 210 - 150 * Math.sin(Math.PI * leap)] : [bx, by - 20],
      sky: { fill: flash ? '#fff2c4' : key(sky, t) }, stars: { opacity: night },
      sun: { transform: moon ? move(150, 150 - 84 * clamp((t - 161) / 14)) : move(sunX, sunY), opacity: 1 - wild * .65 },
      disc: { fill: moon ? '#fff6e6' : key([[0, '#fff0c0'], [30, '#ffe08a'], [140, '#ffe08a'], [156, '#ff8a4c']], t) },
      far: { transform: move(-c * .12, 0) }, hills: { fill: key([[0, '#f3a08c'], [22, '#8fbfd2'], [84, '#7fb2c8'], [110, '#5b707d'], [140, '#8a7d98'], [156, '#c9657c'], [172, '#232c5a']], t) },
      c1: drift(120, 40, .2, .9), c2: drift(430, 76, .28, .7), c3: drift(700, 26, .16, 1.1),
      sea1: { transform: move(-(c * .45) % 64, 212), fill: key([[0, '#6fb7b0'], [30, '#5cb3bd'], [106, '#4c7784'], [140, '#5a7f98'], [156, '#a0607f'], [172, '#24356a']], t) },
      mid: { transform: move(-c * .6, 0) },
      whale: { transform: up ? move(at(1300, 1), 330 - 205 * Math.sin(Math.PI * leap), ` rotate(${(46 - 92 * leap).toFixed(1)})`) : t > 46 && t < 63 || t > 72 && t < 90 ? move(at(1300, 1), 262 + 6 * Math.sin(t * 1.3)) : move(-400, 0) },
      spout: { transform: t > 52 && t < 61 ? move(at(1300, 1) - 12, 226 + 6 * Math.sin(t * 1.3), ` scale(${(.7 + .5 * Math.abs(Math.sin(t * 2.2))).toFixed(2)})`) : move(-400, 0) },
      sea2: { transform: move(-(c * .8) % 80, 250 + 2 * Math.sin(t)), fill: key([[0, '#3f9c9b'], [30, '#3397a6'], [106, '#36606e'], [140, '#41688a'], [156, '#7d4a78'], [172, '#1b2a58']], t) },
      boat: { transform: move(bx, by, ` rotate(${(3 * Math.sin(t * 1.4) + wild * 13 * Math.sin(t * 2.1)).toFixed(1)}) scale(1.18)`) },
      flag: { transform: `skewY(${(10 * Math.sin(t * 6)).toFixed(1)})` },
      sea3: { transform: move(-(c * 1.15) % 110, 282 + 4 * Math.sin(t * .9 + 1) + wild * 6 * Math.sin(t * 2.2)), fill: key([[0, '#237f86'], [30, '#1d7f93'], [106, '#274b58'], [140, '#2e5274'], [156, '#5a3969'], [172, '#141f47']], t) },
      sea4: { transform: move(-(c * 1.6) % 150, 322 + 5 * Math.sin(t * .8 + 2)), fill: key([[0, '#12626c'], [30, '#0f6278'], [106, '#1b3844'], [140, '#1f3d5c'], [156, '#432b54'], [172, '#0e1737']], t) },
      storm: { opacity: wild }, s1: { transform: move(20 - 200 * (1 - wild), 4, ' scale(1.8)') }, s2: { transform: move(240, -14 - 90 * (1 - wild), ' scale(2)') }, s3: { transform: move(430 + 220 * (1 - wild), 8, ' scale(1.7)') },
      rain: { opacity: wild * .75, transform: move(-(t * 130) % 40 - 20, (t * 420) % 53 - 40) },
      bolt: { opacity: flash ? 1 : 0, transform: move(key([[111, 430], [115, 430], [115.1, 160], [123, 160], [123.1, 500]], t), 60) },
      gull: { transform: move((t * 23) % 760 - 60, 104 + 16 * Math.sin(t * .7)), opacity: (1 - wild) * (1 - night) }, wings: { transform: `scale(1 ${(.35 + .65 * Math.abs(Math.sin(t * 5))).toFixed(2)})` },
    }
  },
}

// ---------------------------------------------------------------- Night Train, a series
const wheel = (x, y, r) => `<circle cx="${x}" cy="${y}" r="${r}" fill="#16201b"/><circle cx="${x}" cy="${y}" r="${r * .4}" fill="#fff6e6"/>`
const carriage = (x, fill, dark) => `<g transform="translate(${x} 0)">${cut('M0 -52 L104 -54 L106 0 L-2 0Z', fill, dark, '4 4')}<path d="M10 -42 h22 v20 h-22Z M42 -42 h22 v20 h-22Z M74 -43 h22 v20 h-22Z" fill="#ffe08a"/>${wheel(20, 3, 10)}${wheel(84, 3, 10)}</g>`
const train = (title, look) => ({
  title, length: 60, chapters: [],
  draw: () => `<rect width="640" height="360" fill="${look.sky}"/>
<g fill="#fff6e6">${Array.from({ length: 30 }, (_, i) => `<path d="M${(i * 137) % 640} ${(i * 41) % 160 + 6} l2.400 3 l-2.400 3 l-2.400 -3Z"/>`).join('')}</g>
<g transform="translate(${look.moon} 84)"><circle r="62" fill="#fff6e6" opacity=".14"/><path d="M0 -34 L15 -30 L28 -18 L34 -2 L29 16 L17 29 L0 34 L-16 29 L-29 17 L-34 0 L-28 -17 L-15 -30Z" fill="#fff6e6"/></g>
<path data-k="h1" d="${sheet(220, 120, 220)}" fill="${look.far}"/><path data-k="h2" d="${sheet(150, 74, 180)}" fill="${look.mid}"/>
<g data-k="poles">${[0, 1, 2, 3, 4].map(i => `<path d="M${i * 200} 170 v110 M${i * 200 - 16} 184 h32" stroke="#16201b" stroke-width="6" stroke-linecap="round"/><path d="M${i * 200} 186 q100 34 200 0" fill="none" stroke="#16201b" stroke-width="2"/>`).join('')}</g>
<path d="M0 286 H640 V300 H0Z" fill="#5a2a1c"/>
<g data-k="train"><g data-k="car3">${carriage(-10, '#cbbee6', '#8b7cb0')}</g><g data-k="car2">${carriage(108, '#a9cbe2', '#6b93ad')}</g><g data-k="car1">${carriage(226, '#f1b9b8', '#c98886')}</g>
<g transform="translate(344 0)">${cut('M0 -66 L44 -68 L44 -44 L128 -46 L140 -30 L142 0 L-2 0Z', '#d8402b', '#8f2318', '4 4')}${cut('M88 -44 L84 -76 L112 -78 L108 -45Z', '#16201b', '#000')}<path d="M8 -58 h26 v22 h-26Z" fill="#ffe08a"/>${eye(104, -26, 9)}${eye(126, -27, 9)}<path d="M108 -10 q10 7 20 -1" fill="none" stroke="#16201b" stroke-width="3" stroke-linecap="round"/>${wheel(22, 3, 12)}${wheel(66, 4, 10)}${wheel(108, 4, 10)}</g></g>
${[0, 1, 2, 3].map(i => `<path data-k="p${i}" d="M0 16 L10 2 L28 0 L42 12 L36 28 L12 30Z" fill="#fff6e6"/>`).join('')}
<path data-k="h3" d="${sheet(120, 22, 90)}" fill="${look.near}"/>`,
  pose(t) {
    const g = { focus: [440, 230], h1: { transform: move(-(t * 14) % 220, 268) }, h2: { transform: move(-(t * 46) % 150, 288) }, h3: { transform: move(-(t * 210) % 120, 318) }, poles: { transform: move(-(t * 150) % 200, 0) }, train: { transform: move(70 + 26 * Math.sin(t * .25), 280) } }
    for (const n of [1, 2, 3]) g['car' + n] = { transform: move(0, -1.5 * Math.abs(Math.sin(t * 9 + n))) }
    for (const n of [0, 1, 2, 3]) { const k = (t * .7 + n / 4) % 1; g['p' + n] = { transform: move(500 + 26 * Math.sin(t * .25) - k * 260, 176 - k * 70, ` scale(${(.4 + k).toFixed(2)})`), opacity: 1 - k } }
    return g
  },
})

// ---------------------------------------------------------------- Slow Balloon
const balloon = {
  title: 'Slow Balloon', length: 75, chapters: [],
  draw: () => `<rect width="640" height="360" fill="#ffd3c4"/><circle cx="470" cy="150" r="130" fill="#fff6e6" opacity=".35"/><circle cx="470" cy="150" r="84" fill="#fff6e6" opacity=".6"/>
<g data-k="c1">${cut(cloud, '#fff6e6', '#e6a596')}</g><g data-k="c2">${cut(cloud, '#fff6e6', '#e6a596')}</g>
<path data-k="h1" d="${sheet(260, 150, 240)}" fill="#e9967f"/><path data-k="h2" d="${sheet(190, 90, 200)}" fill="#cf6d62"/>
<g data-k="air">${cut('M0 -96 L34 -88 L58 -62 L64 -28 L46 8 L18 40 L-18 40 L-46 8 L-64 -28 L-58 -62 L-34 -88Z', '#a9cbe2', '#6b93ad', '5 6')}<path d="M0 -96 L16 -90 L24 -30 L10 40 L-10 40 L-24 -30 L-16 -90Z" fill="#fff6e6"/><path d="M34 -88 L58 -62 L64 -28 L46 8 L30 24 L44 -30Z M-34 -88 L-58 -62 L-64 -28 L-46 8 L-30 24 L-44 -30Z" fill="#d8402b"/>
<path d="M-16 40 L-12 62 M16 40 L12 62" stroke="#5a2a1c" stroke-width="3"/>${cut('M-18 60 L18 60 L14 86 L-14 86Z', '#b87848', '#7c4a28')}${eye(-22, -26, 11)}${eye(22, -26, 11)}<path d="M-10 -4 q10 9 20 0" fill="none" stroke="#16201b" stroke-width="4" stroke-linecap="round"/></g>
<path data-k="h3" d="${sheet(140, 46, 120)}" fill="#8d3f49"/>`,
  pose: t => ({ focus: [320, 150], h1: { transform: move(-(t * 7) % 260, 300) }, h2: { transform: move(-(t * 16) % 190, 322) }, h3: { transform: move(-(t * 34) % 140, 340) }, c1: { transform: move(560 - (t * 12) % 760, 50) }, c2: { transform: move(260 - (t * 7) % 760 + (t > 54 ? 760 : 0), 112, ' scale(.7)') }, air: { transform: move(230 + 60 * Math.sin(t * .12), 170 + 22 * Math.sin(t * .5), ` rotate(${(3 * Math.sin(t * .8)).toFixed(1)})`) } }),
}

export const films = {
  boat, balloon,
  train1: train('Night Train', { sky: '#26315f', moon: 500, far: '#33457f', mid: '#1f2c5c', near: '#111a3a' }),
  train2: train('Night Train', { sky: '#123a2c', moon: 150, far: '#1e5c40', mid: '#174a35', near: '#0a2118' }),
  train3: train('Night Train', { sky: '#4a2342', moon: 330, far: '#7a3a5f', mid: '#5a2a4c', near: '#2a1226' }),
}

/** The whole picture at second t, as one drawing. */
export function still(film, t) {
  const p = film.pose(t)
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 640 360">` + film.draw().replace(/data-k="(\w+)"/g, (_, k) => Object.entries(p[k] ?? {}).map(([a, v]) => `${a}="${v}"`).join(' ')) + '</svg>'
}

/** Puts a film into an <svg> on the page and hands back show(t). */
export function thread(film, svg) {
  svg.innerHTML = film.draw()
  const parts = [...svg.querySelectorAll('[data-k]')].map(e => [e.dataset.k, e, {}])
  return t => {
    const p = film.pose(t)
    for (const [k, e, was] of parts) for (const a in p[k]) if (was[a] !== p[k][a]) e.setAttribute(a, was[a] = p[k][a])
    return p.focus
  }
}
export const clock = s => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, '0')}`
