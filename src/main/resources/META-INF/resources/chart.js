const COLORS = { 'You': '#ffd23f', 'The room': '#ffd23f', 'Toto 2.0': '#b18cff', 'Timestral': '#ff8a4c', 'Chronos-2': '#46b8ff', 'TimesFM 2.5': '#4fd58b' }
export const calm = matchMedia('(prefers-reduced-motion: reduce)').matches
/** Anybody without a color of their own is a person, or the one that only repeats. */
export const colorOf = name => COLORS[name] ?? (name.startsWith('Same as') ? '#8496a6' : '#ff8fc7')
export const number = v => { const a = Math.abs(v); return v.toLocaleString('en', { maximumFractionDigits: a >= 100 ? 0 : a >= 10 ? 1 : 2 }) }
const ease = t => t < 0 ? 0 : t > 1 ? 1 : t * t * (3 - 2 * t)

/**
 * The past, a place to draw the future, and the truth when it comes.
 * on.draw: the hand moved. on.step(n): n steps of the truth are out. on.end: all of it. on.watch: nobody draws here.
 */
export function createChart(canvas, on = {}) {
  const pen = canvas.getContext('2d')
  let round = null, drawing = [], result = null, stage = 'wait' // wait, draw, locked, reveal, done
  let began = 0, shown = 0, range = [0, 1], wide = [0, 1], hand = null

  function place() {
    const w = canvas.clientWidth, h = canvas.clientHeight, dots = devicePixelRatio || 1
    if (canvas.width !== Math.round(w * dots) || canvas.height !== Math.round(h * dots)) { canvas.width = Math.round(w * dots); canvas.height = Math.round(h * dots) }
    pen.setTransform(dots, 0, 0, dots, 0, 0)
    const left = 58, right = w - 14
    const first = round && w < 600 ? round.history.length - Math.round(round.next * 1.25) : 0 // a phone has no room for all of it
    const seen = round ? round.history.length - 1 - first : 1
    const now = left + (right - left) * (round ? seen / (seen + round.next) : 0.7) // one scale for past and future
    return { w, h, first, left, right, now, top: 18, bottom: h - 28 }
  }

  const past = (p, i) => p.left + (p.now - p.left) * (i - p.first) / (round.history.length - 1 - p.first)
  const next = (p, i) => p.now + (p.right - p.now) * (i + 1) / round.next
  const up = (p, v) => p.bottom - (p.bottom - p.top) * (v - range[0]) / (range[1] - range[0])

  function line(points, color, width) {
    pen.beginPath(); points.forEach(([x, y], i) => i ? pen.lineTo(x, y) : pen.moveTo(x, y))
    pen.strokeStyle = color; pen.lineWidth = width; pen.lineJoin = pen.lineCap = 'round'; pen.stroke()
  }

  function ticks() {
    const raw = (range[1] - range[0]) / 5, size = 10 ** Math.floor(Math.log10(raw)), step = [1, 2, 5, 10].find(k => k * size >= raw) * size
    const all = []; for (let v = Math.ceil(range[0] / step) * step; v <= range[1]; v += step) all.push(Math.abs(v) < step / 1e6 ? 0 : v)
    return all
  }

  function draw(time) {
    requestAnimationFrame(draw)
    if (!canvas.clientWidth) return // on a page that is not shown
    const p = place(); pen.clearRect(0, 0, p.w, p.h)
    if (!round) return
    const t = stage === 'reveal' ? (time - began) / 1000 : stage === 'done' ? 99 : 0
    if (result) { const k = ease(t / 0.6); range = [0, 1].map(i => round.range[i] + (wide[i] - round.range[i]) * k) }

    pen.font = '12px system-ui'; pen.textBaseline = 'middle'
    for (const v of ticks()) { const y = up(p, v); line([[p.left, y], [p.right, y]], '#1c2936', 1); pen.fillStyle = '#93a5b5'; pen.textAlign = 'right'; pen.fillText(number(v), p.left - 8, y) }
    days(p)
    pen.fillStyle = '#ffffff08'; pen.fillRect(p.now, 0, p.right - p.now, p.bottom)
    line([[p.now, 0], [p.now, p.bottom]], '#3a4c5d', 1)

    const start = [p.now, up(p, round.history.at(-1))]
    if (result) {
      if (result.crowd?.length) { pen.globalAlpha = Math.max(0.07, 0.5 / Math.sqrt(result.crowd.length)) * ease(t / 0.6); for (const one of result.crowd) line([start, ...one.map((v, i) => [next(p, i), up(p, v)])], COLORS.You, 1.25); pen.globalAlpha = 1 }
      const reach = ease((t - 0.3) / 1.2) * round.next
      const until = values => [start, ...values.slice(0, Math.ceil(reach)).map((v, i) => [next(p, i), up(p, v)])]
      for (const player of result.players) if (player.low) {
        const high = until(player.high), low = until(player.low)
        pen.beginPath(); [...high, ...low.reverse()].forEach(([x, y], i) => i ? pen.lineTo(x, y) : pen.moveTo(x, y))
        pen.globalAlpha = 0.09; pen.fillStyle = colorOf(player.name); pen.fill(); pen.globalAlpha = 1
      }
      for (const player of result.players) if (player.name !== 'You') { const people = !player.low && !player.name.startsWith('Same'); pen.globalAlpha = player.low || people ? 0.95 : 0.55; line(until(player.line), colorOf(player.name), people ? 3 : 1.75); pen.globalAlpha = 1 }
    }
    line(round.history.map((v, i) => [past(p, i), up(p, v)]).slice(p.first), '#c9d5df', 1.75)
    const mine = drawing.map((v, i) => v == null ? null : [next(p, i), up(p, v)]).filter(Boolean)
    if (mine.length) line(drawing[0] == null ? mine : [start, ...mine], COLORS.You, 3)
    else if (stage === 'draw' && !on.watch) invite(p, start, time)

    if (result) {
      const seen = Math.max(0, Math.min(round.next, (t - 1.7) / 4 * round.next)), whole = Math.floor(seen)
      if (seen > 0) {
        const real = [start, ...result.truth.slice(0, whole).map((v, i) => [next(p, i), up(p, v)])]
        if (whole < round.next) { const a = real.at(-1), b = [next(p, whole), up(p, result.truth[whole])], f = seen - whole; real.push([a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f]) }
        line(real, '#0b1118', 7); line(real, '#ffffff', 3)
        const [x, y] = real.at(-1); pen.beginPath(); pen.arc(x, y, 5, 0, 7); pen.fillStyle = '#fff'; pen.fill()
      }
      if (whole !== shown && whole > 0) { shown = whole; on.step?.(whole) }
      if (stage === 'reveal' && seen >= round.next) { stage = 'done'; on.end?.() }
    }
  }

  function days(p) {
    const hourly = round.step === 'hour', begin = new Date(round.begins + 'Z'), total = round.history.length + round.next
    pen.textAlign = 'left'; pen.fillStyle = '#93a5b5'
    let free = -1
    for (let i = p.first; i < total; i++) {
      const at = new Date(+begin + i * (hourly ? 36e5 : 864e5))
      if (hourly ? at.getUTCHours() : at.getUTCDay() !== 1) continue
      const x = i < round.history.length ? past(p, i) : next(p, i - round.history.length)
      line([[x, p.bottom], [x, p.bottom + 5]], '#3a4c5d', 1)
      const label = at.toLocaleDateString('en', hourly ? { weekday: 'short', timeZone: 'UTC' } : { day: 'numeric', month: 'short', timeZone: 'UTC' })
      if (x > free && x < p.right - 34) { pen.fillText(label, x + 3, p.bottom + 14); free = x + pen.measureText(label).width + 16 }
    }
  }

  function invite(p, [x, y], time) {
    const beat = calm ? 0.5 : (Math.sin(time / 300) + 1) / 2
    pen.beginPath(); pen.arc(x, y, 7 + 5 * beat, 0, 7); pen.strokeStyle = COLORS.You; pen.lineWidth = 2; pen.stroke()
    pen.fillStyle = COLORS.You; pen.font = '600 16px system-ui'; pen.textAlign = 'center'; pen.fillText(p.w < 600 ? 'Draw here' : 'Draw what happens next', (p.now + p.right) / 2, p.top + 12)
  }

  function sketch(event) {
    const p = place(), box = canvas.getBoundingClientRect(), x = event.clientX - box.left, y = event.clientY - box.top
    const step = Math.max(-1, Math.min(round.next - 1, (x - p.now) / (p.right - p.now) * round.next - 1))
    let value = range[0] + (p.bottom - Math.max(p.top - 14, Math.min(p.bottom, y))) / (p.bottom - p.top) * (range[1] - range[0])
    if (round.positive) value = Math.max(0, value)
    const from = hand ?? { step, value }, low = Math.min(from.step, step), high = Math.max(from.step, step)
    for (let i = Math.max(0, Math.ceil(low - 0.5)); i <= Math.min(round.next - 1, Math.floor(high + 0.5)); i++) {
      const f = high === low ? 1 : Math.max(0, Math.min(1, (i - from.step) / (step - from.step)))
      drawing[i] = from.value + (value - from.value) * f
    }
    hand = { step, value }
    on.draw?.()
  }

  /** Fills what the hand jumped over, from the last value before to the first after. */
  function whole() {
    const points = [[-1, round.history.at(-1)]]; drawing.forEach((v, i) => v != null && points.push([i, v]))
    for (let k = 1; k < points.length; k++) for (let i = points[k - 1][0] + 1; i < points[k][0]; i++)
      drawing[i] = points[k - 1][1] + (points[k][1] - points[k - 1][1]) * (i - points[k - 1][0]) / (points[k][0] - points[k - 1][0])
  }

  if (!on.watch) {
    canvas.addEventListener('pointerdown', e => { if (stage !== 'draw') return; canvas.setPointerCapture(e.pointerId); hand = null; sketch(e) })
    canvas.addEventListener('pointermove', e => { if (stage === 'draw' && hand) (e.getCoalescedEvents?.() ?? [e]).concat(e).forEach(sketch) })
    for (const kind of ['pointerup', 'pointercancel']) canvas.addEventListener(kind, () => { if (hand && stage === 'draw') { hand = null; whole() } })
  }
  requestAnimationFrame(draw)

  return {
    deal(card) {
      const low = Math.min(...card.history), high = Math.max(...card.history), room = (high - low) * 0.25
      round = { ...card, range: [card.positive ? Math.max(0, low - room) : low - room, high + room] }
      range = [...round.range]; drawing = Array(card.next).fill(null); result = null; shown = 0; hand = null; stage = 'draw'
    },
    /** Ends the drawing. What is missing at the right goes on as it was. @return the line, or null if there is none */
    lock() {
      hand = null; stage = 'locked'
      const last = drawing.findLast(v => v != null)
      if (last == null) return null
      if (drawing.at(-1) == null) drawing[drawing.length - 1] = last
      whole()
      return drawing
    },
    reveal(answer) {
      const all = [...answer.truth, ...round.history, ...answer.players.flatMap(p => p.line)], low = Math.min(...all), high = Math.max(...all), room = (high - low) * 0.08
      wide = [Math.min(round.range[0], round.positive ? Math.max(0, low - room) : low - room), Math.max(round.range[1], high + room)]
      result = answer; shown = 0; began = performance.now(); stage = calm ? 'done' : 'reveal'
      if (calm) { on.step?.(round.next); on.end?.() }
    },
    get complete() { return drawing.length > 0 && drawing.at(-1) != null },
    get cropped() { return round != null && place().first > 0 },
  }
}

/** Everyone's average distance from the truth after some steps, best on top. */
export function board(list, result, steps, unit) {
  const scores = result.players.map(p => ({ p, off: steps ? p.line.slice(0, steps).reduce((s, v, i) => s + Math.abs(v - result.truth[i]), 0) / steps : 0 }))
  const worst = Math.max(...scores.map(s => s.off), 1e-9)
  scores.sort(steps ? (a, b) => a.off - b.off : (a, b) => a.p.name.localeCompare(b.p.name)) // the server's order would give the end away
  scores.forEach(({ p, off }, i) => {
    let row = [...list.children].find(r => r.player === p.name)
    if (!row) {
      row = document.createElement('li'); row.player = p.name; row.style.setProperty('--color', colorOf(p.name)); if (p.name === 'You' || p.name === 'The room') row.className = 'you'
      row.innerHTML = '<span class="place"></span><span class="name"></span><span><div class="bar"></div></span><span class="off"></span>'
      const name = row.querySelector('.name'); name.textContent = p.name
      if (p.maker) { const s = document.createElement('small'); s.textContent = p.millis ? `${p.maker}, ${p.millis.toFixed(0)} ms` : p.maker; name.append(s) }
      list.append(row)
    }
    row.style.transform = `translateY(${i * 33}px)`
    row.querySelector('.place').textContent = steps ? i + 1 : ''
    row.querySelector('.bar').style.width = steps ? 100 * off / worst + '%' : '0'
    row.querySelector('.off').textContent = steps ? `${number(off)} ${unit} off` : ''
  })
}

export async function ask(path, body, method = 'POST') {
  const answer = await fetch('/api/' + path, { method, headers: { 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  if (!answer.ok) throw Object.assign(new Error('The server said ' + answer.status), { status: answer.status })
  return answer.status === 204 ? null : answer.json()
}

/** Keeps a socket open, and opens it again when it breaks. @return a function that ends it */
export function listen(path, hear, lost) {
  let socket, over = false
  const open = () => {
    socket = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}${path}`)
    socket.onmessage = e => hear(JSON.parse(e.data))
    socket.onclose = () => { if (!over) { lost?.(); setTimeout(() => over || open(), 1000) } }
  }
  open()
  return () => { over = true; socket.close() }
}

/** Counts down to a moment, and tells it once. */
export function countdown(show, done) {
  let end = null
  setInterval(() => { if (end == null) return; const left = end - performance.now(); show(Math.max(0, Math.ceil(left / 1000))); if (left <= 0) { end = null; done?.() } }, 100)
  return { set(millis) { end = performance.now() + millis; show(Math.ceil(millis / 1000)) }, stop() { end = null } }
}
