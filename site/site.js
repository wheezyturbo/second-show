import { films, thread, clock } from './film.js'
import { critter, audience, leaving } from './crowd.js'

const $ = id => document.getElementById(id)
const clamp = (v, a, b) => Math.min(b, Math.max(a, v))
const still = matchMedia('(prefers-reduced-motion: reduce)').matches

// ---- The audience
const seat = ([letter, colour, prop], i) => `<button type="button" aria-label="Poke the letter ${letter}" style="--i:${i}">${critter(letter, colour, prop)}</button>`
const crowd = $('crowd')
crowd.innerHTML = audience.map(seat).join('')
$('end').innerHTML = leaving.map(seat).join('').replaceAll('<button type="button"', '<button type="button" tabindex="-1"')
$('clerk').innerHTML = critter('O', 'pink', 'usher').replace('<svg', '<svg width="150" height="224"')
for (const b of document.querySelectorAll('.crowd button')) {
  b.onclick = () => { b.classList.remove('hop'); void b.offsetWidth; b.classList.add('hop') }
  b.onanimationend = e => { if (e.animationName === 'hop') b.classList.remove('hop') }
}

// ---- The film on the paper phone
const film = films.boat, LEN = film.length, glass = $('glass'), feel = $('feel'), place = $('place'), house = $('house')
const show = thread(film, $('film'))
const lines = [[4, 12, 'Off we go, then.'], [54, 63, 'Something large is coming up on the right.'], [64, 74, 'Mind the mast!'], [104, 124, 'It wasn’t in the forecast.'], [160, 178, 'Home before the second show.']]
let t = still ? 67.5 : 0, playing = !still, speed = 1, light = 1, loud = .5, seen = true, shown = true, hideAt = 6000

const eyes = [...crowd.querySelectorAll('button')].map(b => [b, b.querySelectorAll('.pupil')])
let seats = []
function measure() {
  const h = house.getBoundingClientRect(), g = glass.getBoundingClientRect()
  seats = eyes.map(([b, p]) => { const r = b.getBoundingClientRect(); return [p, r.left + r.width / 2 - h.left, r.top + r.height * .3 - h.top] })
  seats.glass = [g.left - h.left, g.top - h.top, g.width / 640]
}
new ResizeObserver(measure).observe(house)
document.fonts?.ready.then(measure)

const set = (el, text) => { if (el.textContent !== text) el.textContent = text }
let looked = [0, 0]
function draw() {
  const [fx, fy] = show(t)
  if (seats.glass && Math.hypot(fx - looked[0], fy - looked[1]) > 3) {
    looked = [fx, fy]
    const [gx, gy, k] = seats.glass
    for (const [pupils, x, y] of seats) {
      const dx = gx + fx * k - x, dy = gy + fy * k - y, d = Math.hypot(dx, dy) || 1
      for (const p of pupils) p.style.transform = `translate(${(dx / d * 5.5).toFixed(1)}px, ${(dy / d * 5.5).toFixed(1)}px)`
    }
  }
  set($('gone'), clock(t)); set($('left'), '−' + clock(LEN - t))
  set($('chapter'), film.chapters.findLast(c => c[0] <= t)[1])
  set($('words'), lines.find(l => t >= l[0] && t < l[1])?.[2] ?? '')
  if (document.activeElement !== place || playing) place.value = t
  place.style.setProperty('--at', t / LEN * 100 + '%')
  crowd.classList.toggle('awe', t > 63.5 && t < 72 || [111.4, 119.2, 126.8].some(s => t > s && t < s + 1.1))
  crowd.classList.toggle('loud', loud > 1.02)
  crowd.classList.toggle('dim', light < 0)
  crowd.classList.toggle('quick', speed > 1 && playing)
  $('shade').style.opacity = light >= 0 ? (1 - light) * .5 : .5 - light * .8
}

let last = 0
function tick(now) {
  if (!seen) return
  requestAnimationFrame(tick)
  if (now - last < 30) return // about 30 pictures a second is plenty, and easy on old laptops
  const dt = Math.min(now - last, 200) / 1000
  last = now
  if (playing && !hand.held) t = (t + dt * speed) % LEN
  if (shown && playing && !hand.held && now > hideAt) { shown = false; glass.classList.add('idle') }
  if (playing || hand.held || dirty) { dirty = false; draw() }
}
let dirty = true
const wake = () => { shown = true; glass.classList.remove('idle'); hideAt = performance.now() + 3200; dirty = true }
const run = on => { playing = on; glass.classList.toggle('paused', !on); $('play').setAttribute('aria-label', on ? 'Pause' : 'Play'); wake() }
new IntersectionObserver(([e]) => { const was = seen; seen = e.isIntersecting; if (seen && !was) { last = performance.now(); requestAnimationFrame(tick) } }).observe(glass)
$('play').onclick = () => run(!playing)
place.oninput = () => { t = Math.min(+place.value, LEN - .01); wake() }

// ---- Fingers. The same rules as the app: across moves the film, up the sides is light and volume, twice skips, holding speeds up.
let fading
function say(html, side = '', stay = 0) {
  clearTimeout(fading)
  feel.className = 'feel on ' + side
  feel.innerHTML = html
  if (stay) fading = setTimeout(() => { feel.className = 'feel' }, stay)
}
const hush = (after = 500) => { clearTimeout(fading); fading = setTimeout(() => { feel.className = 'feel' }, after) }
const done = what => document.querySelector(`[data-try=${what}]`).classList.add('done')
const meter = (v, a, b, words) => `<span class="meter" style="--v:${((v - a) / (b - a)).toFixed(3)}"><i></i></span><b>${words}</b>`

const hand = {
  held: false,
  down(x, y) {
    Object.assign(this, { held: true, x, y, way: '', base: t, start: 0 })
    this.wait = setTimeout(() => { if (playing) { this.way = 'hold'; speed = 2; this.held = false; say('2×'); shown = false; glass.classList.add('idle'); done('hold') } }, 420)
  },
  move(x, y) {
    const dx = x - this.x, dy = y - this.y
    if (!this.way && Math.hypot(dx, dy) > .03) {
      clearTimeout(this.wait)
      this.way = Math.abs(dx) > Math.abs(dy) * .5625 ? 'across' : this.x < .5 ? 'light' : 'loud'
      this.start = this.way === 'light' ? light : loud
    }
    if (this.way === 'across') {
      t = clamp(this.base + dx * 120, 0, LEN - .01)
      const by = t - this.base
      say(`<span>${clock(t)}<small>${by < 0 ? '−' : '+'}${clock(Math.abs(by))}</small></span>`)
    } else if (this.way === 'hold') {
      const v = clamp(Math.round((2 + dx * 6) * 4) / 4, .25, 4)
      if (v !== speed) { speed = v; say(v + '×') }
    } else if (this.way === 'light') {
      light = clamp(this.start - dy * 1.4, -.5, 1)
      say(meter(light, -.5, 1, light < 0 ? 'darker still' : Math.round(light * 100)), 'end')
    } else if (this.way === 'loud') {
      loud = clamp(this.start - dy * 1.4, 0, this.start >= .995 ? 2 : 1)
      say(meter(loud, 0, 2, Math.round(loud * 100)), 'start')
    }
    dirty = true
  },
  up(x) {
    clearTimeout(this.wait)
    const was = this.way
    this.held = false; this.way = ''
    if (was === 'hold') { speed = 1; hush(200) } else if (was) { done(was); hush() } else this.tap(x)
    dirty = true
  },
  stop() { clearTimeout(this.wait); this.held = false; this.way = ''; speed = 1; hush(0); dirty = true },
  tap(x) {
    const now = performance.now(), zone = x < .34 ? -1 : x > .66 ? 1 : 0, quick = now - (this.tapped ?? -9e9) < (this.streak ? 800 : 320) && zone === this.zone
    this.tapped = now; this.zone = zone
    clearTimeout(this.pending)
    if (quick && zone) {
      this.streak = (this.streak || 0) + 10 * zone
      t = clamp(t + 10 * zone, 0, LEN - .01)
      say((zone < 0 ? '−' : '+') + Math.abs(this.streak) + ' s', zone < 0 ? 'start' : 'end', 750)
      done('twice')
      return
    }
    this.streak = 0
    if (quick) return run(!playing)
    if (!shown) wake()
    else this.pending = setTimeout(() => { shown = false; glass.classList.add('idle') }, 330)
  },
}
const at = e => { const r = glass.getBoundingClientRect(); return [(e.clientX - r.left) / r.width, (e.clientY - r.top) / r.height] }
glass.onpointerdown = e => { if (e.button || e.target.closest('button, input') || showing) return; glass.setPointerCapture(e.pointerId); hand.id = e.pointerId; hand.down(...at(e)) }
glass.onpointermove = e => { if (e.pointerId === hand.id) hand.move(...at(e)) }
glass.onpointerup = e => { if (e.pointerId === hand.id) { hand.id = null; hand.up(...at(e)) } }
glass.onpointercancel = () => { if (hand.id != null) { hand.id = null; hand.stop() } }
glass.oncontextmenu = e => e.preventDefault()

// ---- The list beside it: a paper finger shows each one
const finger = $('finger')
let showing = false
const rest = ms => new Promise(go => setTimeout(go, ms))
const point = (x, y, press = true) => { const r = glass.getBoundingClientRect(); finger.style.opacity = 1; finger.style.transform = `translate(${x * r.width - 20}px, ${y * r.height}px) scale(${press ? 1 : 1.12})` }
async function drag(path, ms) {
  point(...path[0], false); await rest(260); hand.down(...path[0]); point(...path[0])
  const from = performance.now()
  for (let k = 0; k < 1;) {
    await new Promise(requestAnimationFrame)
    k = Math.min(1, (performance.now() - from) / ms)
    const f = k * (path.length - 1), i = Math.min(path.length - 2, Math.floor(f)), e = f - i, s = e * e * (3 - 2 * e)
    const p = [0, 1].map(n => path[i][n] + (path[i + 1][n] - path[i][n]) * s)
    point(...p); if (path.length > 1) hand.move(...p)
  }
  hand.up(...path.at(-1))
}
const demos = {
  across: async () => { const go = t < 60 ? 1 : -1; await drag([[.5 - .28 * go, .5], [.5 + .28 * go, .55]], 1500) },
  async twice() { for (let i = 0; i < 3; i++) { point(.86, .5, false); await rest(110); point(.86, .5); hand.down(.86, .5); hand.up(.86, .5); await rest(110) } },
  async hold() { if (!playing) run(true); point(.4, .5, false); await rest(200); point(.4, .5); hand.down(.4, .5); await rest(2600); hand.up(.4, .5) },
  async light() { light = 1; await drag([[.2, .15], [.2, .97], [.2, .15]], 2600) },
  async loud() { loud = 1; await drag([[.8, .85], [.8, .2], [.8, .85]], 2600); loud = .5 },
}
for (const b of document.querySelectorAll('[data-try]')) b.onclick = async () => {
  if (showing) return
  showing = true
  const r = glass.getBoundingClientRect()
  if (r.top < 0 || r.bottom > innerHeight) { glass.scrollIntoView({ block: 'center', behavior: still ? 'auto' : 'smooth' }); await rest(still ? 0 : 500) }
  try { await demos[b.dataset.try]() } finally { finger.style.opacity = 0; showing = false; done(b.dataset.try); dirty = true }
}

// ---- The torn ticket
const tear = $('tear'), stub = thread(film, $('stub'))
tear.oninput = () => {
  const p = +tear.value, left = Math.max(1, Math.ceil((1 - p) * 96))
  $('ticket').style.setProperty('--p', p)
  tear.style.setProperty('--at', p * 100 + '%')
  stub(p * (LEN - 1))
  set($('much'), left < 60 ? String(left) : Math.floor(left / 60) + ':' + String(left % 60).padStart(2, '0'))
  set($('unit'), left < 60 ? 'min left' : 'hours left')
}
tear.oninput()

if (still) run(false)
measure(); draw(); requestAnimationFrame(tick)
