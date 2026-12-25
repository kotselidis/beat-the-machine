import { ask, calm, countdown, createChart, listen, number } from './chart.js'

const $ = id => document.getElementById(id)
const SHOW = calm ? 0 : 6200 // milliseconds that the big screen takes; no phone should give it away
const letters = () => Array.from(crypto.getRandomValues(new Uint8Array(16)), b => b.toString(16).padStart(2, '0')).join('') // randomUUID needs https
const keep = { get: k => { try { return localStorage.getItem(k) } catch { return null } }, set: (k, v) => { try { localStorage.setItem(k, v) } catch { /* private mode */ } } }

const id = keep.get('beat-id') ?? letters(); keep.set('beat-id', id)
let me = '', state = null, seen = 0, sent = 0, told = 0, begun = false, lost = false

const wait = ms => new Promise(r => setTimeout(r, ms))
/** When the clock stops, all phones call at once, and the computer may not pick up at the first ring. */
async function sure(path, body) {
  for (let more = 5; ; more--) {
    try { return await ask(path, body) } catch (e) { if (e.status || !more) throw e; await wait(50 + Math.random() * 200) }
  }
}

const chart = createChart($('chart'), { draw: ready })
const clock = countdown(left => { $('clock').textContent = left }, () => lock(true))

function ready() { $('go').disabled = !chart.complete; $('go').textContent = chart.complete ? 'Lock it in' : 'Draw to the right edge' }

$('name').value = keep.get('beat-name') ?? ''
$('form').onsubmit = async e => {
  e.preventDefault(); $('trouble').textContent = ''
  try {
    me = (await sure('room/join', { id, name: $('name').value })).name
    keep.set('beat-name', me); $('enter').hidden = true; $('play').hidden = false
    if (!begun) { begun = true; listen('/room/guest/' + id, hear, () => { lost = true; $('said').textContent = 'Connection lost. Trying again.' }) }
  } catch (problem) { $('trouble').textContent = problem.status === 503 ? 'The room is full.' : 'That did not work. Try again.' }
}

async function hear(news) {
  if (lost) { // perhaps the server started again, and knows nobody
    lost = false; await sure('room/join', { id, name: me }).catch(() => {})
    if (news.number < seen) seen = sent = told = 0
    if (sent !== news.number) $('said').textContent = ''
  }
  const back = state === null; state = news
  const { phase, card } = news, drawing = phase === 'DRAW'
  $('clock').hidden = !drawing || sent === news.number; $('stage').hidden = !card
  if (!drawing) clock.stop()
  if (phase === 'LOBBY') { $('title').textContent = `Hello, ${me}`; $('hint').textContent = ''; $('said').textContent = 'You are in. The first round starts on the big screen.'; $('go').hidden = true; return }
  if (news.number !== seen) {
    seen = news.number; chart.deal(card); if (drawing) clock.set(news.left); else chart.lock()
    $('title').textContent = card.title
    $('hint').textContent = `What do the next ${card.step === 'hour' ? 'two days' : 'four weeks'} look like?`
    $('said').textContent = drawing ? '' : 'Wait for the next round.'; $('go').hidden = !drawing; ready()
  }
  if (drawing && !news.left && sent !== seen) lock(true) // the clock was stopped
  if (phase === 'REVEAL' && told !== seen) {
    told = seen; $('go').hidden = true
    if (sent === seen) $('said').textContent = 'Look at the big screen'
    const number = seen
    setTimeout(() => tell(number), back ? 0 : SHOW)
  }
}

async function lock(together = false) {
  if (sent === seen || state?.phase === 'REVEAL') return
  const line = chart.lock(); $('go').hidden = true; $('clock').hidden = true
  if (!line) { $('said').textContent = 'Too late for this one. The next round comes soon.'; return }
  sent = seen; $('said').textContent = 'Locked in. Look at the big screen.'
  if (together) await wait(Math.random() * 500)
  try { await sure('room/line', { id, number: seen, line }) } catch { $('said').textContent = 'Your drawing came too late.' }
}
$('go').onclick = () => lock()

async function tell(round) {
  try {
    const mine = await ask('room/me/' + id, undefined, 'GET')
    if (round !== seen || mine.number !== seen) return
    if (!mine.place) { $('said').textContent = 'Wait for the next round.'; return }
    const n = mine.beaten.length
    $('said').textContent = `${n === 4 ? 'You beat all four models!' : n ? `You beat ${mine.beaten.join(' and ')}.` : 'No model beaten this time.'} Place ${mine.place} of ${mine.drawings}, ${number(mine.error)} ${state.card.unit} off. Models beaten so far: ${mine.total}.`
  } catch { if (round === seen) $('said').textContent = 'Wait for the next round.' }
}
