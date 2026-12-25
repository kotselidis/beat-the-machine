// A picture from the server, little-endian: a head of 56 bytes, then for every shop the sales of the last days, the sales that came,
// the low, middle and high forecast (0 to 254 of its best day, 255 is no record), its error and that of "same as last week".
const $ = id => document.getElementById(id)
const canvas = $('tiles'), pen = canvas.getContext('2d'), lens = $('lens'), glass = lens.getContext('2d')
const HEAD = 56, SHADES = 12, WORST = 0.45
let socket = null, on = false, paused = false, fresh = null, picture = null, mouse = null, grid = null, rates = []

const shade = k => { const a = [[53, 208, 165], [217, 198, 90], [240, 96, 63]], t = Math.min(1, k) * 2, i = Math.min(1, Math.floor(t)), f = t - i; return `rgb(${a[i].map((v, c) => Math.round(v + (a[i + 1][c] - v) * f))})` }
const COLORS = Array.from({ length: SHADES }, (_, i) => shade(i / (SHADES - 1)))

function read(buffer) {
  const v = new DataView(buffer), i = at => v.getInt32(at, true), f = at => v.getFloat32(at, true), shown = i(8), next = i(12)
  return { day: i(0), shops: i(4), shown, next, forecast: i(16), grading: i(20), better: i(24), graded: i(28), error: f(32), lazy: f(36), inside: f(40), made: v.getFloat64(48, true), size: shown + 4 * next + 2, bytes: new Uint8Array(buffer, HEAD) }
}

function connect() {
  if (!on || socket) return
  const mine = socket = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/wall`)
  mine.binaryType = 'arraybuffer'
  mine.onmessage = e => { if (paused) return; const now = performance.now(); fresh = read(e.data); rates.push([now, fresh.made]); while (rates.length > 2 && now - rates[0][0] > 2000) rates.shift() }
  mine.onclose = () => { if (socket === mine) { socket = null; rates = []; if (on) setTimeout(connect, 1000) } }
}

addEventListener('page', e => { on = e.detail === 'wall'; if (on) connect(); else if (socket) { const old = socket; socket = null; rates = []; old.close() } })
$('pause').onclick = () => { paused = !paused; $('pause').textContent = paused ? 'Go on' : 'Pause'; rates = [] }

/** The number of columns that makes the tiles largest at 1.5 times as wide as high. */
function layout(w, h, count) {
  let best = null
  for (let columns = 1; columns <= count; columns++) { const rows = Math.ceil(count / columns), size = Math.min(w / columns / 1.5, h / rows); if (!best || size > best.size) best = { columns, rows, size } }
  return { ...best, wide: w / best.columns, high: h / best.rows }
}

const color = (p, s) => { const e = p.bytes[s * p.size + p.size - 2]; return e === 255 ? -1 : Math.min(SHADES - 1, Math.floor(e / 254 / WORST * SHADES)) }

function draw() {
  requestAnimationFrame(draw)
  if (!on) return
  const dots = devicePixelRatio || 1, w = canvas.clientWidth, h = canvas.clientHeight
  const resized = canvas.width !== Math.round(w * dots) || canvas.height !== Math.round(h * dots)
  if (resized) { canvas.width = Math.round(w * dots); canvas.height = Math.round(h * dots) }
  if (fresh || (resized && picture)) {
    picture = fresh ?? picture; fresh = null
    const p = picture; grid = layout(w, h, p.shops)
    pen.setTransform(dots, 0, 0, dots, 0, 0); pen.clearRect(0, 0, w, h)
    const total = p.shown + p.next, wide = grid.wide - 3, high = grid.high - 3
    const before = new Path2D(), ahead = COLORS.map(() => new Path2D())
    const trace = (path, s, at, from, count) => {
      const x0 = (s % grid.columns) * grid.wide + 1.5, y0 = Math.floor(s / grid.columns) * grid.high + 1.5; let down = false
      for (let d = 0; d < count; d++) { const v = p.bytes[s * p.size + at + d]; if (v === 255) { down = false; continue } const x = x0 + wide * (from + d) / (total - 1), y = y0 + high * (1 - v / 254); down ? path.lineTo(x, y) : path.moveTo(x, y); down = true }
    }
    for (let s = 0; s < p.shops; s++) { trace(before, s, 0, 0, p.shown); const c = color(p, s); if (c >= 0) trace(ahead[c], s, p.shown + 2 * p.next, p.shown, p.next) }
    pen.lineWidth = 0.8; pen.strokeStyle = '#5d7183'; pen.stroke(before)
    pen.lineWidth = 1; ahead.forEach((path, c) => { pen.strokeStyle = COLORS[c]; pen.stroke(path) })
    numbers(p)
  }
  look(dots, w, h)
}

function numbers(p) {
  $('day').textContent = new Date(p.day * 864e5).toLocaleDateString('en', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' })
  if (rates.length > 3) { const a = rates[0], b = rates.at(-1); $('speed').textContent = (Math.round((b[1] - a[1]) / (b[0] - a[0]) * 10) * 100).toLocaleString('en') }
  $('error').textContent = (100 * p.error).toFixed(1) + '%'
  $('error-of').textContent = `average error, against ${(100 * p.lazy).toFixed(1)}% for “same as last week”`
  $('better').textContent = Math.round(100 * p.better / Math.max(1, p.graded)) + '%'
  $('inside').textContent = Math.round(100 * p.inside) + '%'
  $('made').textContent = `${p.made.toLocaleString('en')} forecasts since the server started. This day took ${(p.forecast / 1000).toFixed(0)} ms, and ${(p.grading / 1000).toFixed(1)} ms to grade.`
}

canvas.addEventListener('pointermove', e => { const b = canvas.getBoundingClientRect(); mouse = [e.clientX - b.left, e.clientY - b.top] })
canvas.addEventListener('pointerleave', () => { mouse = null })

function look(dots, w, h) {
  const s = mouse && grid ? Math.floor(mouse[1] / grid.high) * grid.columns + Math.floor(mouse[0] / grid.wide) : -1
  lens.hidden = !picture || s < 0 || s >= picture.shops
  if (lens.hidden) return
  const p = picture, W = 380, H = 210, total = p.shown + p.next, at = k => p.bytes.subarray(s * p.size + k, s * p.size + k + p.next)
  lens.style.left = Math.max(8, Math.min(w - W - 8, mouse[0] + (mouse[0] > w / 2 ? -W - 18 : 18))) + 'px'; lens.style.top = Math.max(8, Math.min(h - H - 8, mouse[1] - H / 2)) + 'px'
  if (lens.width !== W * dots) { lens.width = W * dots; lens.height = H * dots }
  glass.setTransform(dots, 0, 0, dots, 0, 0); glass.fillStyle = '#1a2734'; glass.fillRect(0, 0, W, H)
  const x = d => 14 + (W - 28) * d / (total - 1), y = v => H - 30 - (H - 74) * v / 254
  const path = (values, from) => { glass.beginPath(); let down = false; values.forEach((v, d) => { if (v === 255) { down = false; return } down ? glass.lineTo(x(from + d), y(v)) : glass.moveTo(x(from + d), y(v)); down = true }) }
  const low = at(p.shown + p.next), middle = at(p.shown + 2 * p.next), high = at(p.shown + 3 * p.next), c = color(p, s), hue = c < 0 ? '#93a5b5' : COLORS[c]
  glass.beginPath(); high.forEach((v, d) => glass.lineTo(x(p.shown + d), y(v))); for (let d = p.next - 1; d >= 0; d--) glass.lineTo(x(p.shown + d), y(low[d]))
  glass.globalAlpha = 0.22; glass.fillStyle = hue; glass.fill(); glass.globalAlpha = 1
  glass.lineJoin = 'round'; glass.lineWidth = 1.5; glass.strokeStyle = '#93a5b5'; path(p.bytes.subarray(s * p.size, s * p.size + p.shown), 0); glass.stroke()
  glass.lineWidth = 2; glass.strokeStyle = '#fff'; path(at(p.shown), p.shown); glass.stroke()
  glass.strokeStyle = hue; path(middle, p.shown); glass.stroke()
  const e = p.bytes[s * p.size + p.size - 2]
  glass.fillStyle = '#e8eef3'; glass.font = '600 14px system-ui'; glass.fillText(`Shop ${s + 1}`, 14, 24)
  glass.font = '13px system-ui'; glass.fillStyle = hue; glass.textAlign = 'right'; glass.fillText(e === 255 ? 'no sales to compare' : e === 254 ? 'off by 100% or more' : `off by ${Math.round(100 * e / 254)}%`, W - 14, 24)
  glass.textAlign = 'left'; glass.fillStyle = '#93a5b5'; glass.font = '12px system-ui'; glass.fillText('last four weeks', 14, H - 10); glass.fillText('forecast; white: the truth', x(p.shown), H - 10)
}
requestAnimationFrame(draw)
