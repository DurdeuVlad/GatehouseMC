// Plays the whole Discord and Telegram workflow on a real dedicated server against local stand-ins.
// This proves that Gatehouse follows the documented interfaces. It does not prove anything about the real services.
import { spawn, spawnSync } from 'node:child_process'
import { createRequire } from 'node:module'
import fs from 'node:fs'
import net from 'node:net'
import os from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

import initSqlJs from 'sql.js'

import { ChatServer, DiscordPermissions, DiscordStandin, TelegramStandin } from './chat-standin.mjs'

const require = createRequire(import.meta.url)
const here = path.dirname(fileURLToPath(import.meta.url))
const repository = path.resolve(here, '..', '..', '..')
const host = '127.0.0.1'
const port = Number(process.env.MC_PORT ?? 25565)
const rconPort = Number(process.env.RCON_PORT ?? 25575)
const rconPassword = process.env.RCON_PASSWORD ?? 'test'
const version = process.env.M9_MINECRAFT_VERSION ?? '1.21.1'
const loader = process.env.M9_LOADER ?? 'unknown'
const serverDirectory = path.resolve(repository, process.env.M9_SERVER_DIR)
const command = JSON.parse(process.env.M9_SERVER_COMMAND_JSON)
const only = process.env.CHAT_ONLY?.split(',')
const evidencePath = path.resolve(repository, process.env.EVIDENCE_FILE ?? path.join('build', 'e2e', 'artifacts', loader, 'chat-gate.json'))
const apiFile = process.env.DISCORD_OPENAPI_FILE
const configPath = path.join(serverDirectory, 'config', 'gatehousemc', 'config.json')
const databasePath = path.join(serverDirectory, 'config', 'gatehousemc', 'requests.sqlite')
// Another loopback address lets several runs share one machine.
const standInAddress = process.env.STANDIN_ADDRESS || '127.0.0.1'
const work = fs.mkdtempSync(path.join(os.tmpdir(), 'chat-gate-'))
const checks = []

const sleep = (milliseconds) => new Promise((resolve) => setTimeout(resolve, milliseconds))
function check(name, passed, details) {
  checks.push({ name, passed: Boolean(passed), ...(passed ? {} : { details }) })
  console.log(`${passed ? 'ok  ' : 'FAIL'} ${name}${passed ? '' : ` ${JSON.stringify(details)?.slice(0, 1500)}`}`)
}
async function until(probe, timeout = 15000) {
  const end = Date.now() + timeout
  for (;;) {
    const value = await probe()
    if (value || Date.now() > end) return value
    await sleep(100)
  }
}

// ---- Minecraft ----
function rcon(text, settle = 700) {
  const packet = (id, type, payload) => {
    const body = Buffer.from(payload)
    const data = Buffer.alloc(body.length + 14)
    data.writeInt32LE(body.length + 10, 0); data.writeInt32LE(id, 4); data.writeInt32LE(type, 8); body.copy(data, 12)
    return data
  }
  return new Promise((resolve, reject) => {
    const socket = net.createConnection({ host, port: rconPort })
    let buffer = Buffer.alloc(0); let ready = false; let timer; const answers = []
    const finish = () => { clearTimeout(timer); socket.destroy(); resolve(answers.filter(Boolean).join('\n')) }
    socket.on('connect', () => socket.write(packet(0, 3, rconPassword)))
    socket.on('error', reject)
    socket.on('close', finish)
    socket.on('data', (chunk) => {
      buffer = Buffer.concat([buffer, chunk])
      while (buffer.length >= 4 && buffer.length >= buffer.readInt32LE(0) + 4) {
        const length = buffer.readInt32LE(0)
        const payload = buffer.subarray(12, length + 2).toString('utf8')
        buffer = buffer.subarray(length + 4)
        if (!ready) { ready = true; socket.write(packet(1, 2, text)); timer = setTimeout(finish, 6000); continue }
        answers.push(payload)
        clearTimeout(timer)
        timer = setTimeout(finish, settle)
      }
    })
  })
}

let child
async function startServer(environment = {}) {
  const log = fs.openSync(path.join(serverDirectory, 'server.log'), 'a')
  child = spawn(command[0], command.slice(1), {
    cwd: serverDirectory, detached: true, stdio: ['ignore', log, log],
    env: { ...process.env, ...javaOptions, GATE_DISCORD_TOKEN: discord.token, GATE_TELEGRAM_TOKEN: telegram.token, ...environment }
  })
  fs.closeSync(log)
  const up = await until(() => rcon('gatehouse status').then((status) => /Gatehouse/.test(status), () => false), 120000)
  if (!up) throw new Error('the server did not start')
}
async function stopServer() {
  const process_ = child
  await rcon('stop').catch(() => {})
  const started = Date.now()
  if (process_) await until(() => process_.exitCode !== null || process_.signalCode !== null, 60000)
  else await until(() => rcon('list').then(() => false, () => true), 60000)
  await sleep(500)
  return Date.now() - started
}

// One after the other: when many refused players join in the same instant, Minecraft itself can freeze.
function join(name) {
  return new Promise((resolve) => {
    const client = spawn(process.execPath, [path.join(here, 'smoke.mjs')], {
      env: { ...process.env, MC_HOST: host, MC_PORT: String(port), MC_VERSION: version, MC_USERNAME: name }, stdio: ['ignore', 'pipe', 'ignore']
    })
    let output = ''
    client.stdout.on('data', (chunk) => { output += chunk })
    client.on('close', () => { try { resolve(JSON.parse(output.trim().split('\n').at(-1))) } catch { resolve({ status: 'no result', output }) } })
  })
}
const whitelisted = (name) => { try { return JSON.parse(fs.readFileSync(path.join(serverDirectory, 'whitelist.json'))).some((entry) => entry.name === name) } catch { return false } }
const config = () => JSON.parse(fs.readFileSync(configPath, 'utf8'))
function writeConfig(change) { const value = config(); change(value); fs.writeFileSync(configPath, JSON.stringify(value, null, 2)) }
/** The database is in WAL mode, so read a copy that includes the sidecar. Only after a stop. */
async function rows(sql) {
  const SQL = await initSqlJs({ locateFile: (file) => path.join(path.dirname(require.resolve('sql.js')), file) })
  const database = new SQL.Database(fs.readFileSync(databasePath))
  const result = database.exec(sql)[0]
  database.close()
  return (result?.values ?? []).map((row) => Object.fromEntries(result.columns.map((column, index) => [column, row[index]])))
}

// ---- Chats ----
const discord = new DiscordStandin(`${Buffer.from('100000000000000099').toString('base64')}.stand.${'x'.repeat(27)}`, apiFile)
const telegram = new TelegramStandin(`7000000001:${'A'.repeat(35)}`)
const owner = discord.user('Owner')
const helper = discord.user('Helper')
const stranger = discord.user('Stranger')
const boss = telegram.person('Boss')
const nobody = telegram.person('Nobody')
const bossChat = telegram.privateChat(boss)

const card = (name) => discord.inChannel().find((message) => message.content.includes(name) && message.type === 0)
const followUps = (name) => discord.inChannel().filter((message) => message.type === 19 && message.content.includes(name))
const tcard = (name) => telegram.in(bossChat).find((message) => message.from.is_bot && message.text.includes(name) && !message.text.startsWith('Gatehouse'))
const labels = (message) => message.components.flatMap((row) => row.components).map((button) => button.label)
const tlabels = (message) => (message.reply_markup?.inline_keyboard ?? []).flat().map((button) => button.text)
const customId = (message, label) => message.components.flatMap((row) => row.components).find((button) => button.label === label)?.custom_id
const both = (name, timeout) => until(() => card(name) && tcard(name), timeout)
const settled = (interaction) => until(() => interaction.acknowledged && (interaction.edited || interaction.answers.some((message) => message.content !== '')))
const said = (interaction) => interaction.answers.map((message) => message.content).join('\n')
async function pressBoth(user, name, label) {
  await settled(await discord.press(user, card(name), label))
  return discord.press(user, card(name), 'Confirm')
}
const healthy = () => until(() => discord.online() && telegram.waiting && rcon('gatehouse status').then((status) => /Discord: working/.test(status) && /Telegram: working/.test(status), () => false), 40000)

/** A new setting reconnects both chats a moment after the command has answered. */
async function set(name, value) {
  const connections = discord.identifies
  if (/is already/.test(await rcon(`gatehouse config set ${name} ${value}`))) return
  await until(() => discord.identifies > connections)
  await healthy()
}
/** The note under a card can arrive after the card itself has changed. */
const replied = async (interaction) => { await settled(interaction); await until(() => said(interaction) !== '') }

const scenarios = {
  async pairing() {
    const status = await rcon('gatehouse status')
    check('status says that the setup is not finished', /Discord: setup is not finished/.test(status) && /Telegram: setup is not finished/.test(status), status)
    const text = await rcon('gatehouse setup discord')
    const code = /enter the code (\S+)/.exec(text)?.[1]
    const invite = /https:\/\/discord\.com\/oauth2\/authorize\S*/.exec(text)?.[0] ?? ''
    const permissions = BigInt(new URL(invite || 'https://x').searchParams.get('permissions') ?? 0)
    check('the invite link asks for the documented scopes and rights', /scope=[^&]*bot/.test(invite) && /applications\.commands/.test(invite)
      && permissions === (DiscordPermissions.VIEW_CHANNEL | DiscordPermissions.SEND_MESSAGES | DiscordPermissions.READ_HISTORY), text)
    check('the slash command is registered', discord.commands.some((candidate) => candidate.name === 'gatehouse'), discord.commands)
    const wrong = await discord.slash(stranger, discord.channel, ['setup', 'bind'], { code: 'WRONG-CODE' })
    await replied(wrong)
    check('a wrong code connects nobody', /not valid/.test(said(wrong)) && config().discord.channelId === '', said(wrong))
    const early = await discord.slash(stranger, discord.channel, ['requests'])
    await replied(early)
    check('a stranger gets no answer with data', !/waiting/i.test(said(early)) && said(early) !== '', said(early))
    const bind = await discord.slash(owner, discord.channel, ['setup', 'bind'], { code })
    await settled(bind)
    check('the code connects the channel', await until(() => config().discord.channelId === discord.channel.id && config().discord.guildId === discord.guildId), said(bind))
    check('the answer reaches the person before the reconnect', /^Done/.test(said(bind)), said(bind))
    await until(() => discord.identifies >= 2 && discord.online(), 30000)
    const again = await discord.slash(stranger, discord.otherChannel, ['setup', 'bind'], { code })
    await replied(again)
    check('the code works once', /not valid/.test(said(again)) && config().discord.channelId === discord.channel.id, said(again))

    const link = /https:\/\/t\.me\/(\S+)\?start=(\S+)/.exec(await rcon('gatehouse setup telegram'))
    check('the Telegram link names the bot, with a start value Telegram accepts', link?.[1] === telegram.bot.username && /^[\w-]{1,64}$/.test(link?.[2]), link)
    telegram.say(nobody, telegram.privateChat(nobody), '/start')
    telegram.say(nobody, telegram.privateChat(nobody), '/start nonsense')
    await sleep(1500)
    telegram.say(boss, bossChat, `/start ${link[2]}`)
    check('the link connects the Telegram chat', await until(() => config().telegram.chatId === String(boss.id)), config().telegram)
    await healthy()
    writeConfig((value) => { value.routing.mode = 'FANOUT'; value.discord.principals.push({ kind: 'USER', id: helper.id, access: 'DECIDE' }) })
    const connections = discord.identifies
    const reload = await rcon('gatehouse reload')
    await until(() => discord.identifies > connections)
    check('both chats are connected after a reload', discord.identifies > connections && await healthy(), [reload, await rcon('gatehouse status')])
  },

  async approve() {
    const refused = await join('Alice')
    check('a new player is refused', refused.status === 'rejected', refused)
    check('the request reaches both chats', await both('Alice'), { discord: discord.inChannel(), telegram: telegram.in(bossChat) })
    check('the request has three buttons', labels(card('Alice')).join() === 'Approve,Deny,Block' && tlabels(tcard('Alice')).length === 3, card('Alice'))
    const first = structuredClone(card('Alice'))
    const outsider = await discord.press(stranger, card('Alice'), 'Approve')
    await replied(outsider)
    check('a stranger cannot press', outsider.answers.length === 1 && labels(card('Alice')).includes('Approve'), said(outsider))
    await settled(await discord.press(owner, card('Alice'), 'Approve'))
    check('the first press asks again', labels(card('Alice')).join() === 'Confirm,Cancel' && !whitelisted('Alice'), card('Alice'))
    const other = await discord.press(helper, card('Alice'), 'Confirm')
    await replied(other)
    check('someone else cannot confirm', said(other) !== '' && !whitelisted('Alice'), said(other))
    const confirm = structuredClone(card('Alice'))
    const presses = await Promise.all([1, 2, 3].map(() => discord.press(owner, confirm, 'Confirm')))
    await Promise.all(presses.map(settled))
    check('the confirmed player is on the whitelist', await until(() => whitelisted('Alice')))
    check('the approved player joins', (await join('Alice')).status === 'joined')
    check('the request shows the decision', await until(() => /Approved/i.test(card('Alice')?.content) && labels(card('Alice')).length === 0), card('Alice'))
    check('three fast presses count once', await until(() => followUps('Alice').length === 1) && (await sleep(1500), followUps('Alice').length === 1), followUps('Alice'))
    check('the other chat shows the decision too', await until(() => /Approved/i.test(tcard('Alice')?.text)), tcard('Alice'))
    const late = await discord.press(helper, first, 'Deny')
    await replied(late)
    check('a button from an old view changes nothing', whitelisted('Alice') && said(late) !== '', said(late))
    const undo = telegram.press(boss, tcard('Alice'), 'Undo')
    await until(() => undo.answered)
    const ask = telegram.press(boss, tcard('Alice'), 'Confirm')
    check('Telegram can take the approval back', await until(() => !whitelisted('Alice') && ask.answered), tcard('Alice'))
    check('Discord shows the open request again', await until(() => labels(card('Alice')).includes('Approve')), card('Alice'))
  },

  async refuse() {
    for (const name of ['Bob', 'Carol', 'Dan']) await join(name)
    for (const name of ['Bob', 'Carol', 'Dan']) check(`${name} waits in both chats`, await both(name), name)
    const outsider = telegram.press(nobody, tcard('Bob'), 'Approve')
    check('a stranger cannot press in Telegram', await until(() => outsider.answered) && outsider.text !== '' && tlabels(tcard('Bob')).length === 3, outsider)
    const deny = telegram.press(boss, tcard('Bob'), 'Deny')
    await until(() => deny.answered)
    const cancel = telegram.press(boss, tcard('Bob'), 'Cancel')
    check('Cancel brings the request back', await until(() => cancel.answered && tlabels(tcard('Bob')).length === 3), tcard('Bob'))
    await until(() => telegram.press(boss, tcard('Bob'), 'Deny').answered || tlabels(tcard('Bob')).some((label) => label.includes('Confirm')))
    telegram.press(boss, tcard('Bob'), 'Confirm')
    check('Telegram denies', await until(() => /Denied/i.test(tcard('Bob')?.text)), tcard('Bob'))
    check('Discord shows the denial', await until(() => /Denied/i.test(card('Bob')?.content)), card('Bob'))
    await settled(await pressBoth(helper, 'Carol', 'Block'))
    check('Discord blocks', await until(() => /Blocked/i.test(card('Carol')?.content)), card('Carol'))
    // Two people, two chats, opposite decisions in the same moment.
    await settled(await discord.press(owner, card('Dan'), 'Approve'))
    await until(() => telegram.press(boss, tcard('Dan'), 'Deny').answered || tlabels(tcard('Dan')).some((label) => label.includes('Confirm')))
    telegram.press(boss, tcard('Dan'), 'Confirm')
    const race = await discord.press(owner, card('Dan'), 'Confirm')
    await replied(race)
    const verdict = await until(() => /Approved|Denied/i.exec(card('Dan')?.content)?.[0])
    check('of two opposite decisions one counts, and both chats agree', verdict && await until(() => new RegExp(verdict, 'i').test(tcard('Dan')?.text))
      && whitelisted('Dan') === /approved/i.test(verdict), { discord: card('Dan'), telegram: tcard('Dan') })
    for (const data of ['', 'wr:', 'wr:a:not-a-uuid', 'wr:k:0:0', 'x'.repeat(64)]) {
      const strange = telegram.press(boss, tcard('Bob'), data)
      if (!await until(() => strange.answered, 4000)) check(`a strange button value is answered: ${data}`, false, data)
    }
    const strange = await discord.press(owner, card('Bob'), 'wr:a:not-a-uuid')
    await replied(strange)
    check('strange button values are answered', said(strange) !== '', said(strange))
  },

  async commands() {
    const list = await discord.slash(owner, discord.channel, ['requests'], { status: 'all' })
    await settled(list); await until(() => /Bob/.test(said(list)))
    check('/gatehouse requests answers in Discord, only for the person who asked', /Bob/.test(said(list)) && list.answers[0].flags === 64, said(list))
    telegram.say(boss, bossChat, `/gatehouse@${telegram.bot.username} status`)
    check('/gatehouse status answers in Telegram', await until(() => telegram.in(bossChat).some((message) => /Discord: working/.test(message.text))), telegram.in(bossChat).at(-1))
    const before = telegram.nextMessage
    telegram.say(nobody, telegram.privateChat(nobody), '/gatehouse requests')
    await sleep(1500)
    check('Telegram ignores strangers', telegram.nextMessage === before + 1)
    for (const words of [['help'], ['status'], ['provider', 'status'], ['setup', 'status']]) {
      const answer = await discord.slash(owner, discord.channel, words)
      await settled(answer); await until(() => said(answer) !== '')
      check(`/gatehouse ${words.join(' ')} answers in Discord`, said(answer) !== '', said(answer))
    }
  },

  async restart() {
    await join('Erin')
    await both('Erin')
    await settled(await discord.press(owner, card('Erin'), 'Approve'))
    const stop = await stopServer()
    check('the server stops at once', stop < 20000, stop)
    await startServer()
    check('both chats connect again after a restart', await healthy(), await rcon('gatehouse status'))
    const old = await discord.press(owner, card('Erin'), 'Confirm')
    await replied(old)
    check('a question from before the restart is asked again', !whitelisted('Erin') && labels(card('Erin')).includes('Approve') && said(old) !== '', { card: card('Erin'), said: said(old) })
    await settled(await pressBoth(owner, 'Erin', 'Approve'))
    check('buttons from before the restart work', await until(() => whitelisted('Erin')), card('Erin'))
  },

  async outage() {
    const resumes = discord.resumes
    discord.askToReconnect()
    check('Discord asks to reconnect and Gatehouse resumes', await until(() => discord.resumes > resumes && discord.online(), 30000), discord.resumes)
    for (const client of discord.sockets) client.socket.terminate()
    check('a dropped Discord connection comes back', await until(() => discord.online(), 30000))
    const identifies = discord.identifies
    discord.forgetSessions()
    check('a forgotten Discord session starts anew', await until(() => discord.identifies > identifies && discord.online(), 40000), discord.identifies)
    await healthy()
    await chats.stop()
    const refused = await join('Frank')
    check('players are still refused politely while both chats are down', refused.status === 'rejected' && /queued|request/i.test(refused.reason), refused)
    await sleep(6000)
    const status = await rcon('gatehouse status')
    check('status names the outage', !/Telegram: working/.test(status), status)
    await rcon('gatehouse approve Alice')
    check('staff can decide in the game during the outage', await until(() => whitelisted('Alice')))
    await chats.start()
    check('the request arrives when the chats are back', await both('Frank', 90000), { discord: Boolean(card('Frank')), telegram: Boolean(tcard('Frank')) })
    check('decisions from the outage arrive too', await until(() => /Approved/i.test(card('Alice').content) && /Approved/i.test(tcard('Alice').text), 90000), [card('Alice'), tcard('Alice')])
    check('both chats are healthy again', await healthy(), await rcon('gatehouse status'))
    discord.fault = { kind: 'error', status: 503 }; telegram.fault = { kind: 'error', status: 502 }
    await join('Grace')
    await sleep(4000)
    discord.fault = null; telegram.fault = null
    check('the request arrives after server errors', await both('Grace', 60000), { discord: Boolean(card('Grace')), telegram: Boolean(tcard('Grace')) })
  },

  async silence() {
    await healthy()
    await until(() => telegram.waiting)
    check('the waiting Telegram request is cut off without a sign', telegram.loseWaitingPoll())
    const started = Date.now()
    check('Gatehouse notices and asks Telegram again', await until(() => telegram.waiting, 75000), `${Date.now() - started} ms`)
    telegram.fault = { kind: 'hang' }
    await join('Heidi')
    await sleep(3000)
    telegram.fault = null
    check('a request that Telegram never answered is sent again', await until(() => tcard('Heidi'), 75000), telegram.requests.slice(-5))
    discord.fault = { kind: 'slow', milliseconds: 1500 }; telegram.fault = { kind: 'slow', milliseconds: 1500 }
    await join('Ivan')
    await both('Ivan', 30000)
    await sleep(4000)
    discord.fault = null; telegram.fault = null
    const count = (list, text) => list.filter((message) => text(message)?.includes('Ivan')).length
    check('slow answers do not cause doubles', count(discord.inChannel(), (message) => message.content) === 1 && count(telegram.in(bossChat), (message) => message.text) === 1)
  },

  async limits() {
    // Gatehouse limits floods of new requests itself. This is about the limits of the chats.
    await set('requests.newRequestBurst', '100')
    telegram.limited = true
    telegram.window.used = 12; telegram.window.start = Date.now() - 35000
    const names = Array.from({ length: 12 }, (_, index) => `Crowd${index + 10}`)
    const before = telegram.requests.length
    const dbefore = discord.requests.length
    for (const name of names) await join(name)
    check('a crowd arrives completely in both chats', await until(() => names.every((name) => card(name) && tcard(name)), 90000), names.filter((name) => !card(name) || !tcard(name)))
    await sleep(2000)
    const twice = names.filter((name) => discord.inChannel().filter((message) => message.content.includes(name)).length !== 1
      || telegram.in(bossChat).filter((message) => message.text.includes(name)).length !== 1)
    check('nobody arrives twice', twice.length === 0, twice)
    const limited = telegram.requests.slice(before).filter((request) => request.status === 429)
    const early = telegram.requests.slice(before).filter((request) => request.early)
    check('Telegram limited the crowd', limited.length > 0)
    check('Gatehouse waits as long as Telegram asks', early.length === 0, `${early.length} requests before the time was over`)
    const refusals = discord.requests.slice(dbefore).filter((request) => request.status === 429).length
    check('Gatehouse stays inside the limits Discord announces', refusals === 0, refusals)
    telegram.limited = false
    discord.fault = { kind: 'limit', seconds: 2 }
    const press = discord.press(owner, card('Crowd11'), 'Block')
    await sleep(1000)
    discord.fault = null
    await settled(await press)
    check('a press during a Discord limit is still answered', (await press).acknowledged && (await press).answers.length + Number((await press).edited > 0) > 0, card('Crowd11'))
    const many = Array.from({ length: 8 }, () => telegram.press(boss, tcard('Crowd10'), 'Deny'))
    check('eight fast presses are all answered', await until(() => many.every((query) => query.answered)), many)
    check('fast presses are told to slow down', many.some((query) => /rate limited|retry/i.test(query.text)), many.map((query) => query.text))
  },

  async long() {
    await set('minecraft.requestsPerPage', '25')
    await set('requests.newRequestBurst', '100')
    await healthy()
    const names = Array.from({ length: 14 }, (_, index) => `LongPlayerName${index + 10}`)
    for (const name of names) await join(name)
    await until(() => names.every((name) => card(name)), 60000)
    const list = await discord.slash(owner, discord.channel, ['requests'], { status: 'all' })
    await settled(list); await until(() => said(list) !== '')
    check('a full page of requests fits into a Discord message', /LongPlayerName/.test(said(list)), said(list))
    telegram.say(boss, bossChat, '/gatehouse requests all')
    check('a full page of requests fits into a Telegram message', await until(() => telegram.in(bossChat).filter((message) => /LongPlayerName/.test(message.text)).some((message) => message.text.length > 400)), telegram.in(bossChat).at(-1))
    const reason = 'long '.repeat(500).trim()
    await rcon(`gatehouse deny LongPlayerName10 ${reason.slice(0, 1200)}`)
    check('a very long reason does not lose the decision', await until(() => /Denied/i.test(card('LongPlayerName10')?.content) && /Denied/i.test(tcard('LongPlayerName10')?.text), 20000), [card('LongPlayerName10'), tcard('LongPlayerName10')])
    const underscore = '_x_Steve_x_'
    await join(underscore)
    const shown = await until(() => discord.inChannel().find((message) => message.content.replaceAll('\\', '').includes(underscore)))
    check('a name with underscores is escaped for Discord and plain in Telegram', shown?.content.includes('\\_x\\_Steve') && Boolean(await until(() => tcard(underscore))), shown)
  },

  async trouble() {
    await join('Judy')
    await both('Judy')
    discord.messages.delete(card('Judy').id)
    telegram.messages.delete(String(tcard('Judy').message_id))
    await rcon('gatehouse approve Judy')
    await until(() => whitelisted('Judy'))
    await sleep(3000)
    check('deleted messages are not a problem', await healthy(), await rcon('gatehouse status'))
    discord.setPermissions(DiscordPermissions.VIEW_CHANNEL)
    telegram.blocked = true
    await join('Kim')
    await sleep(4000)
    const status = await rcon('gatehouse status')
    check('status explains missing rights in Discord', /permission/i.test(status), status)
    check('status explains a blocked Telegram bot', /blocked by the user/i.test(status), status)
    discord.setPermissions(DiscordPermissions.VIEW_CHANNEL | DiscordPermissions.SEND_MESSAGES | DiscordPermissions.READ_HISTORY)
    telegram.blocked = false
    check('the request arrives when the rights are back', await both('Kim', 60000), { discord: Boolean(card('Kim')), telegram: Boolean(tcard('Kim')) })
    await set('discord.coloredCards', 'true')
    await healthy()
    await join('Lena')
    const colored = await until(() => discord.inChannel().find((message) => JSON.stringify(message.embeds).includes('Lena')))
    check('colored cards are valid messages', Boolean(colored), discord.requests.slice(-3))
  },

  async token() {
    await stopServer()
    await startServer({ GATE_DISCORD_TOKEN: 'wrong.token.value', GATE_TELEGRAM_TOKEN: '7000000001:wrong' })
    await sleep(4000)
    const status = await rcon('gatehouse status')
    check('status explains refused tokens', /Discord.*(token)/i.test(status) && /Telegram.*(Unauthorized|token)/i.test(status), status)
    check('a refused token is never shown', !/wrong\.token|:wrong/.test(status + fs.readFileSync(path.join(serverDirectory, 'server.log'), 'utf8')), status)
    const before = discord.requests.filter((request) => request.status === 401).length
    await sleep(5000)
    check('Gatehouse does not hammer Discord with a refused token', discord.requests.filter((request) => request.status === 401).length - before <= 1)
  }
}

const javaOptions = {}
let chats
function prepareMachine() {
  const names = ['discord.com', 'gateway.discord.gg', 'gateway-test-1.discord.gg', 'api.telegram.org']
  const run = (program, ...parameters) => {
    const result = spawnSync(program, parameters, { encoding: 'utf8' })
    if (result.status !== 0) throw new Error(`${program}: ${result.stderr || result.stdout || result.error}`)
  }
  const file = (name) => path.join(work, name)
  run('openssl', 'req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '2', '-keyout', file('key.pem'), '-out', file('cert.pem'),
    '-subj', '/CN=Gatehouse stand-in', '-addext', `subjectAltName=${names.map((name) => `DNS:${name}`).join()}`)
  run('keytool', '-importcert', '-noprompt', '-alias', 'standin', '-file', file('cert.pem'), '-keystore', file('trust.p12'), '-storetype', 'PKCS12', '-storepass', 'standin')
  // Only this server's Java sees these names. The machine itself keeps its own.
  fs.writeFileSync(file('hosts'), [...names.map((name) => `${standInAddress} ${name}`), '127.0.0.1 localhost', `127.0.0.1 ${os.hostname()}`, ''].join('\n'))
  javaOptions.JAVA_TOOL_OPTIONS = `-Djdk.net.hosts.file=${file('hosts')} -Djavax.net.ssl.trustStore=${file('trust.p12')} -Djavax.net.ssl.trustStorePassword=standin`
  chats = new ChatServer({ discord, telegram, key: file('key.pem'), cert: file('cert.pem'), address: standInAddress })
}

let failure
try {
  prepareMachine()
  await chats.start()
  await stopServer()
  writeConfig((value) => {
    Object.assign(value.discord, { enabled: true, token: '${GATE_DISCORD_TOKEN}' })
    Object.assign(value.telegram, { enabled: true, token: '${GATE_TELEGRAM_TOKEN}' })
  })
  await startServer()
  await until(() => discord.commands.length && telegram.waiting, 40000)
  await sleep(500)
  // Scenarios use these players from the first two. One scenario alone has to bring them itself.
  const bring = only ? ['Alice', 'Bob'] : []
  for (const [name, play] of Object.entries(scenarios)) {
    if (only && name !== 'pairing' && !only.includes(name)) continue
    console.log(`---- ${name}`)
    await play()
    if (name === 'pairing' && !only?.includes('approve')) for (const player of bring) { await join(player); await both(player) }
  }
  await stopServer()
  const stuck = await rows("SELECT event_type, state, attempts, last_error FROM integration_outbox WHERE state <> 'COMPLETE'")
  check('nothing is left unsent at the end', stuck.length === 0, stuck)
  check('Gatehouse never broke a documented rule of Discord', discord.problems.length === 0, [...new Set(discord.problems)])
  check('Gatehouse never broke a documented rule of Telegram', telegram.problems.length === 0, [...new Set(telegram.problems)])
} catch (error) {
  failure = String(error?.stack ?? error)
  console.error(failure)
  try { console.error(fs.readFileSync(path.join(serverDirectory, 'server.log'), 'utf8').split('\n').slice(-40).join('\n')) } catch { /* no log yet */ }
  console.error('refused so far:', [...new Set([...discord.problems, ...telegram.problems])])
} finally {
  if (child && child.exitCode === null) try { process.kill(-child.pid) } catch { /* already gone */ }
}
const passed = !failure && checks.every((entry) => entry.passed)
fs.mkdirSync(path.dirname(evidencePath), { recursive: true })
fs.writeFileSync(evidencePath, `${JSON.stringify({ passed, loader, minecraftVersion: version, standIns: true, failure, checks }, null, 2)}\n`)
console.log(JSON.stringify({ passed, checks: checks.length, failed: checks.filter((entry) => !entry.passed).map((entry) => entry.name) }))
process.exit(passed ? 0 : 1)
