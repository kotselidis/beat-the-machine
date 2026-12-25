import { ask, board, createChart } from './chart.js'

const $ = id => document.getElementById(id)
const wins = { rounds: 0, you: 0, models: 0 }
let round = null, result = null, stage = 'wait' // wait, draw, think, done

const chart = createChart($('chart'), { draw: ready, step: n => board($('board'), result, n, round.unit), end: finish })

function ready() {
  $('go').disabled = !chart.complete; $('go').textContent = chart.complete ? 'Lock it in' : 'Draw to the right edge'
}

function hint() {
  if (!round) return
  const hourly = round.step === 'hour'
  $('hint').textContent = chart.cropped ? `What do the next ${hourly ? 'two days' : 'four weeks'} look like? In ${round.unit}. The models see ${hourly ? 'five days' : 'twelve weeks'}, but not the title.`
    : `${hourly ? 'The last five days, hour by hour. What do the next two days look like?' : 'The last twelve weeks, day by day. What do the next four weeks look like?'} In ${round.unit}. The models see exactly what you see, without the title.`
}
addEventListener('resize', hint)

async function deal() {
  stage = 'wait'; $('go').disabled = true
  try {
    round = await ask('round'); result = null
    chart.deal(round); stage = 'draw'
    $('title').textContent = round.title; hint()
    $('verdict').textContent = ''; $('board').replaceChildren(); ready()
  } catch (e) { $('verdict').textContent = `No new round. ${e.message}.`; $('go').textContent = 'Try again'; $('go').disabled = false; stage = 'done' }
}

async function lock() {
  stage = 'think'; $('go').disabled = true; $('go').textContent = 'The models are drawing'
  try {
    result = await ask('round/' + round.id, { line: chart.lock() })
    board($('board'), result, 0, round.unit); $('go').textContent = 'Here comes the truth'
    chart.reveal(result)
  } catch (e) { $('verdict').textContent = `That did not work. ${e.message}.`; $('go').textContent = 'New round'; $('go').disabled = false; stage = 'done' }
}

function finish() {
  stage = 'done'
  const order = result.players, me = order.findIndex(p => p.name === 'You'), beaten = order.slice(me + 1).filter(p => p.low).length
  wins.rounds++; if (me === 0) wins.you++; wins.models += beaten
  $('verdict').textContent = me === 0 ? 'You beat all the machines!' : beaten ? `You beat ${beaten} of 4 models. ${order[0].name} was closest.` : `${order[0].name} was closest. No model beaten this time.`
  $('tally').textContent = `${wins.rounds} ${wins.rounds === 1 ? 'round' : 'rounds'}, ${wins.you} won, ${wins.models} models beaten`
  $('go').textContent = 'Next round'; $('go').disabled = false
}

$('go').addEventListener('click', () => stage === 'draw' ? lock() : stage === 'done' && deal())

const PAGES = { '': 'game', '#room': 'room', '#shops': 'wall' }
function show() {
  const page = PAGES[location.hash] ?? 'game'
  for (const one of Object.values(PAGES)) { $(one).hidden = one !== page; $('to-' + one).setAttribute('aria-pressed', one === page) }
  dispatchEvent(new CustomEvent('page', { detail: page }))
}
for (const [hash, page] of Object.entries(PAGES)) $('to-' + page).onclick = () => { history.pushState(null, '', hash || location.pathname); show() }
addEventListener('popstate', show)

async function wake() {
  for (;;) {
    try {
      const s = await (await fetch('/api/status')).json()
      if (s.ready) break
      $('title').textContent = s.problem ? 'The models did not start' : 'Waking the models'; $('hint').textContent = s.problem || s.doing
    } catch { $('hint').textContent = 'Waiting for the server' }
    await new Promise(r => setTimeout(r, 300))
  }
  show(); deal()
}
wake()
