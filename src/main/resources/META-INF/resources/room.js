// The big screen. It runs on the computer that runs the server; phones cannot reach it.
import { ask, board, countdown, createChart, listen, number } from './chart.js'

const $ = id => document.getElementById(id)
let state = null, seen = 0, result = null, stop = null, busy = false

const chart = createChart($('room-chart'), { watch: true, step: n => board($('room-board'), result, n, state.card.unit), end: finish })
const clock = countdown(left => { $('clock').textContent = left })

listen('/here', () => { }) // as long as a page holds this line, the server stays

const people = n => n === 1 ? '1 person' : `${n} people`

function hear(news) {
  const before = state; state = news
  const { phase, card } = news, playing = phase === 'DRAW' || phase === 'THINK'
  $('lobby').hidden = phase !== 'LOBBY'; $('room-stage').hidden = phase === 'LOBBY'
  $('corner').hidden = phase !== 'DRAW'; $('clock').hidden = phase !== 'DRAW'
  $('people').textContent = news.people ? `${people(news.people)} here` : 'Nobody here yet'
  $('names').replaceChildren(...news.names.toReversed().map(n => { const li = document.createElement('li'); li.textContent = n; return li }))
  if (phase === 'LOBBY') {
    $('room-title').textContent = 'Play together'; $('room-hint').textContent = 'Everybody draws the same future on their phone. Can the room beat the machines?'
    button('Start the first round', news.people > 0)
    return
  }
  if (news.number !== seen) { // also when the page opens in the middle of a round
    seen = news.number; result = null; chart.deal(card)
    $('room-board').replaceChildren(); $('best').replaceChildren(); $('room-verdict').textContent = ''; $('room-tally').textContent = ''
    $('room-title').textContent = card.title
    $('room-hint').textContent = `${card.step === 'hour' ? 'The last five days, hour by hour. What do the next two days look like?' : 'The last twelve weeks, day by day. What do the next four weeks look like?'} In ${card.unit}. The models see the same, without the title.`
  }
  if (phase === 'DRAW') {
    if (before?.phase !== 'DRAW' || before.number !== news.number || !news.left) clock.set(news.left)
    $('room-verdict').textContent = `${news.locked} of ${news.people} locked in`; button('Stop the clock', news.left > 0)
  } else clock.stop()
  if (phase === 'THINK') { $('room-verdict').textContent = ''; button('The models are drawing', false) }
  if (phase === 'REVEAL' && !result && !busy) open()
}

function button(text, can) { $('room-go').textContent = text; $('room-go').disabled = !can }

async function open() {
  busy = true
  try {
    const answer = await ask('room/result', undefined, 'GET')
    if (answer.number !== seen) return
    result = answer; $('room-verdict').textContent = ''; board($('room-board'), result, 0, state.card.unit)
    button('Here comes the truth', false); chart.reveal(result)
  } catch (e) { $('room-verdict').textContent = `No result. ${e.message}.`; button('Next round', true) } finally { busy = false }
}

function finish() {
  const order = result.players, at = order.findIndex(p => p.name === 'The room'), beaten = order.slice(at + 1).filter(p => p.low).length
  if (at < 0) $('room-verdict').textContent = `Nobody drew. ${order[0].name} was closest.`
  else {
    const all = Object.values(result.behind), most = Math.min(...all), hardest = Object.keys(result.behind).find(k => result.behind[k] === most)
    $('room-verdict').textContent = beaten === 4 ? 'The room beat all four models!' : beaten ? `The room beat ${beaten} of 4 models.` : 'The machines beat the room.'
    $('room-tally').textContent = `${result.behind[hardest]} of ${people(result.drawings)} beat ${hardest}.${result.totals.length ? ' Most models beaten so far: ' + result.totals.slice(0, 3).map(t => `${t.name} ${t.beaten}`).join(', ') + '.' : ''}`
    const rows = [['Closest people', ''], ...result.best.slice(0, 3).map(b => [b.name, `${number(b.error)} ${state.card.unit} off`])]
    $('best').replaceChildren(...rows.map((r, i) => { const div = document.createElement('div'); if (!i) div.className = 'head'; div.append(...r.map(t => { const s = document.createElement('span'); s.textContent = t; return s })); return div }))
  }
  button('Next round', true)
}

$('room-go').onclick = async () => {
  $('room-go').disabled = true
  try { await ask(state.phase === 'DRAW' ? 'room/close' : 'room/start') } catch (e) { $('room-verdict').textContent = e.message; $('room-go').disabled = false }
}

addEventListener('page', async e => {
  if (e.detail !== 'room') { stop?.(); stop = null; return }
  if (stop) return
  stop = listenHere()
  const where = await ask('room/address', undefined, 'GET')
  $('address').textContent = where.url.replace('http://', '')
  if (!where.open) { $('address').textContent = 'Only this computer can join. Start the demo with ./run.sh --audience to let phones in.'; $('qr').hidden = true; $('corner').querySelector('img').hidden = true }
})

const listenHere = () => listen('/room/stage', hear, () => { $('room-hint').textContent = 'Looking for the server' })
