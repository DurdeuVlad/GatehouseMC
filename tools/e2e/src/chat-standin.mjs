// Local stand-ins for the parts of Discord and Telegram that Gatehouse uses, for tests on a machine
// that has no bot. They are not the real services. What they accept and answer follows
//   Discord:  https://github.com/discord/discord-api-spec (every request body is checked against it)
//             https://github.com/discord/discord-api-docs (gateway, interactions, rate limits, error codes)
//   Telegram: https://core.telegram.org/bots/api and the source of the official server,
//             https://github.com/tdlib/telegram-bot-api (argument parsing, error texts, retry_after)
import fs from 'node:fs'
import https from 'node:https'
import zlib from 'node:zlib'

import Ajv2020 from 'ajv/dist/2020.js'
import { WebSocketServer } from 'ws'

const DISCORD_EPOCH = 1420070400000n
let snowflakes = 0n
export const snowflake = () => String(((BigInt(Date.now()) - DISCORD_EPOCH) << 22n) | (snowflakes++ & 0x3fffffn))
const now = () => new Date().toISOString()
const VIEW_CHANNEL = 1n << 10n
const SEND_MESSAGES = 1n << 11n
const EMBED_LINKS = 1n << 14n
const READ_HISTORY = 1n << 16n

function readBody(request) {
  return new Promise((resolve, reject) => {
    const chunks = []
    request.on('data', (chunk) => chunks.push(chunk))
    request.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')))
    request.on('error', reject)
  })
}

/** Counts requests in a time window, like the limits both services document. */
class Window {
  constructor(limit, milliseconds) { Object.assign(this, { limit, milliseconds, start: 0, used: 0 }) }
  take() {
    const time = Date.now()
    if (time - this.start >= this.milliseconds) Object.assign(this, { start: time, used: 0 })
    this.used++
    const resetAfter = (this.start + this.milliseconds - time) / 1000
    return { limit: this.limit, remaining: Math.max(0, this.limit - this.used), resetAfter, exceeded: this.used > this.limit }
  }
}

export class DiscordStandin {
  constructor(token, openApiFile) {
    this.token = token
    this.bot = { id: snowflake(), username: 'gatehouse_test', discriminator: '0', global_name: null, avatar: null, bot: true }
    this.guildId = snowflake()
    this.channel = { id: snowflake(), name: 'whitelist', type: 0 }
    this.otherChannel = { id: snowflake(), name: 'general', type: 0 }
    this.permissions = VIEW_CHANNEL | SEND_MESSAGES | READ_HISTORY
    this.messages = new Map()
    this.interactions = new Map()
    this.privateChannels = new Map()
    this.commands = []
    this.problems = []
    this.requests = []
    this.sessions = new Map()
    this.sockets = new Set()
    this.identifies = 0
    this.resumes = 0
    this.fault = null
    this.windows = new Map()
    this.sendLimit = 5
    const api = JSON.parse(fs.readFileSync(openApiFile, 'utf8'))
    this.ajv = new Ajv2020({ strict: false, allErrors: false, validateFormats: false })
    this.ajv.addSchema({ $id: 'discord', components: api.components })
  }

  user(name) { return { id: snowflake(), username: name.toLowerCase(), discriminator: '0', global_name: name, avatar: null } }

  valid(schema, body, where) {
    const validate = this.ajv.getSchema(`discord#/components/schemas/${schema}`)
    if (validate(body)) return true
    this.problems.push(`${where}: ${this.ajv.errorsText(validate.errors)}`)
    return false
  }

  // ---- REST ----
  async handle(request, response) {
    const text = await readBody(request)
    const path = decodeURIComponent(request.url.split('?')[0].replace(/^\/api\/v\d+/, ''))
    const body = text ? JSON.parse(text) : undefined
    const entry = { at: Date.now(), method: request.method, path, body }
    this.requests.push(entry)
    const send = (status, value, headers = {}) => {
      entry.status = status
      const content = value === undefined ? '' : JSON.stringify(value)
      response.writeHead(status, { 'content-type': 'application/json', ...headers })
      response.end(content)
    }
    if (this.fault?.kind === 'hang') return
    if (this.fault?.kind === 'error') return send(this.fault.status, { message: `${this.fault.status}: Internal Server Error`, code: 0 })
    if (this.fault?.kind === 'slow') await new Promise((resolve) => setTimeout(resolve, this.fault.milliseconds))
    if (!/^DiscordBot \(\S+, \S+\)/.test(request.headers['user-agent'] ?? '')) this.problems.push(`${path}: user agent ${request.headers['user-agent']}`)
    // Interaction callbacks and webhooks carry their own token in the path.
    if (!/^\/(interactions|webhooks)\//.test(path) && request.headers.authorization !== `Bot ${this.token}`) {
      return send(401, { message: '401: Unauthorized', code: 0 })
    }
    const parts = path.split('/').slice(1)
    const bucket = `${request.method} ${parts[0]} ${parts[1]} ${parts[2] ?? ''}`
    if (!this.windows.has(bucket)) this.windows.set(bucket, new Window(this.sendLimit, 5000))
    const rate = this.windows.get(bucket).take()
    const limits = {
      'x-ratelimit-limit': rate.limit, 'x-ratelimit-remaining': rate.remaining,
      'x-ratelimit-reset': (Date.now() / 1000 + rate.resetAfter).toFixed(3), 'x-ratelimit-reset-after': rate.resetAfter.toFixed(3),
      'x-ratelimit-bucket': Buffer.from(`${request.method}${parts[0]}${parts[2] ?? ''}`).toString('hex').slice(0, 32)
    }
    if (rate.exceeded || this.fault?.kind === 'limit') {
      const wait = this.fault?.kind === 'limit' ? this.fault.seconds : rate.resetAfter
      return send(429, { message: 'You are being rate limited.', retry_after: wait, global: false },
        { ...limits, 'x-ratelimit-remaining': 0, 'x-ratelimit-reset-after': wait.toFixed(3), 'retry-after': Math.ceil(wait), 'x-ratelimit-scope': 'user' })
    }
    const [status, value] = this.route(request.method, parts, body)
    send(status, value, limits)
  }

  route(method, parts, body) {
    const route = `${method} /${parts.join('/')}`
    if (route === 'GET /gateway/bot') {
      return [200, { url: 'wss://gateway.discord.gg', shards: 1, session_start_limit: { total: 1000, remaining: 999, reset_after: 14400000, max_concurrency: 1 } }]
    }
    if (route === 'GET /users/@me') return [200, this.bot]
    if (route === 'POST /users/@me/channels') {
      const id = snowflake()
      this.privateChannels.set(id, body.recipient_id)
      return [200, { id, type: 1, recipients: [{ id: body.recipient_id, username: 'someone', discriminator: '0', global_name: null, avatar: null }] }]
    }
    if (parts[0] === 'applications' && parts[2] === 'commands' && method === 'PUT') {
      // JDA, the library in use by most Java bots, writes these numbers as strings of digits, and Discord takes them.
      const valid = body.every((command) => this.valid('ApplicationCommandUpdateRequest',
        { ...command, contexts: command.contexts?.map(Number), integration_types: command.integration_types?.map(Number),
          default_member_permissions: command.default_member_permissions == null ? null : Number(command.default_member_permissions) }, route))
      const names = JSON.stringify(body).matchAll(/"name":"([^"]*)"/g)
      for (const [, name] of names) if (!/^[-_\p{Ll}\p{N}]{1,32}$/u.test(name)) this.problems.push(`command name ${name}`)
      if (!valid) return this.invalidForm()
      this.commands = body.map((command) => ({ ...command, id: snowflake(), application_id: this.bot.id, version: snowflake(), type: 1, default_member_permissions: null }))
      return [200, this.commands]
    }
    if (parts[0] === 'channels') return this.channelRoute(method, parts, body, route)
    if (parts[0] === 'interactions' && parts[3] === 'callback') return this.interactionCallback(parts, body, route)
    if (parts[0] === 'webhooks') return this.webhookRoute(method, parts, body, route)
    this.problems.push(`unexpected request ${route}`)
    return [404, { message: '404: Not Found', code: 0 }]
  }

  invalidForm() { return [400, { message: 'Invalid Form Body', code: 50035, errors: {} }] }

  channelRoute(method, parts, body, route) {
    const known = [this.channel, this.otherChannel].find((channel) => channel.id === parts[1])
    if (!known && !this.privateChannels.has(parts[1])) return [404, { message: 'Unknown Channel', code: 10003 }]
    if (known && !(this.permissions & VIEW_CHANNEL)) return [403, { message: 'Missing Access', code: 50001 }]
    if (parts.length === 2 && method === 'GET') return [200, this.channelObject(known)]
    if (parts[2] !== 'messages') return [404, { message: '404: Not Found', code: 0 }]
    if (parts.length === 3 && method === 'POST') {
      if (known && !(this.permissions & SEND_MESSAGES)) return [403, { message: 'Missing Permissions', code: 50013 }]
      if (!this.valid('MessageCreateRequest', body, route) || !this.fits(body)) return this.invalidForm()
      if (body.message_reference && !(this.permissions & READ_HISTORY)) return this.invalidForm()
      if (body.message_reference && !this.messages.has(body.message_reference.message_id) && body.message_reference.fail_if_not_exists !== false) {
        return this.invalidForm()
      }
      return [200, this.store(parts[1], body)]
    }
    const message = this.messages.get(parts[3])
    if (!message || message.channel_id !== parts[1]) return [404, { message: 'Unknown Message', code: 10008 }]
    if (method === 'GET') return [200, message]
    if (method === 'PATCH') {
      if (!this.valid('MessageEditRequestPartial', body, route) || !this.fits(body)) return this.invalidForm()
      return [200, this.change(message, body)]
    }
    return [405, { message: '405: Method Not Allowed', code: 0 }]
  }

  /** The documentation gives messages 2000 characters. The specification itself is laxer. */
  fits(body) {
    if ((body.content ?? '').length > 2000) { this.problems.push(`message of ${body.content.length} characters`); return false }
    const ids = [...JSON.stringify(body.components ?? []).matchAll(/"custom_id":"([^"]*)"/g)].map((match) => match[1])
    if (new Set(ids).size !== ids.length) { this.problems.push('two buttons with one custom_id'); return false }
    return true
  }

  store(channelId, body, flags = 0) {
    const message = {
      id: snowflake(), channel_id: channelId, author: this.bot, content: body.content ?? '', timestamp: now(), edited_timestamp: null,
      tts: false, mention_everyone: false, mentions: [], mention_roles: [], attachments: [], embeds: body.embeds ?? [], pinned: false,
      type: body.message_reference ? 19 : 0, components: this.numbered(body.components ?? []), flags,
      ...(body.message_reference ? { message_reference: { type: 0, channel_id: channelId, guild_id: this.guildId, message_id: body.message_reference.message_id } } : {})
    }
    message.referenced_message = null
    this.messages.set(message.id, message)
    return message
  }

  numbered(components) {
    let id = 0
    const walk = (list) => list.map((component) => ({ ...component, id: ++id, ...(component.components ? { components: walk(component.components) } : {}) }))
    return walk(components)
  }

  change(message, body) {
    for (const key of ['content', 'embeds']) if (body[key] !== undefined) message[key] = body[key] ?? (key === 'content' ? '' : [])
    if (body.components !== undefined) message.components = this.numbered(body.components ?? [])
    message.edited_timestamp = now()
    return message
  }

  interactionCallback(parts, body, route) {
    const interaction = this.interactions.get(parts[1])
    if (!interaction || interaction.token !== parts[2] || (!interaction.acknowledged && Date.now() - interaction.at > 3000)) {
      this.problems.push(`${route}: unknown or expired interaction`)
      return [404, { message: 'Unknown interaction', code: 10062 }]
    }
    if (interaction.acknowledged) {
      this.problems.push('interaction answered twice')
      return [400, { message: 'Interaction has already been acknowledged.', code: 40060 }]
    }
    if (body.data && (!this.fits(body.data) || !this.valid('MessageCreateRequest', body.data, route))) return this.invalidForm()
    interaction.acknowledged = Date.now()
    interaction.callback = body.type
    // 4: a message, 5: "thinking", 6: the message with the button stays, 7: the message is replaced.
    if (body.type === 4) interaction.answers.push(this.reply(interaction, body.data, body.data.flags ?? 0))
    if (body.type === 5) { interaction.original = this.reply(interaction, { content: '' }, body.data?.flags ?? 0); interaction.answers.push(interaction.original) }
    if (body.type === 6 || body.type === 7) interaction.original = this.messages.get(interaction.message.id) ?? interaction.message
    if (body.type === 7) { this.change(interaction.original, body.data); interaction.edited = Date.now() }
    return [204, undefined]
  }

  reply(interaction, body, flags) {
    const message = this.store(interaction.channelId, body, flags)
    // Only the person who pressed sees a message with flag 64.
    if (flags & 64) this.messages.delete(message.id)
    return message
  }

  webhookRoute(method, parts, body, route) {
    const interaction = [...this.interactions.values()].find((candidate) => candidate.token === parts[2])
    if (!interaction || !interaction.acknowledged || parts[1] !== this.bot.id) {
      this.problems.push(`${route}: unknown webhook`)
      return [404, { message: 'Unknown Webhook', code: 10015 }]
    }
    if (!this.fits(body)) return this.invalidForm()
    if (method === 'PATCH' && parts[4] === '@original') {
      if (!this.valid('MessageEditRequestPartial', body, route)) return this.invalidForm()
      if (!interaction.original) return [404, { message: 'Unknown Message', code: 10008 }]
      interaction.edited = Date.now()
      return [200, this.change(interaction.original, body)]
    }
    if (method === 'POST' && parts.length === 3) {
      if (!body.content && !body.embeds?.length) { this.problems.push('empty message'); return [400, { message: 'Cannot send an empty message', code: 50006 }] }
      const message = this.reply(interaction, body, body.flags ?? 0)
      interaction.answers.push(message)
      return [200, message]
    }
    return [404, { message: '404: Not Found', code: 0 }]
  }

  channelObject(channel) {
    return { ...channel, guild_id: this.guildId, position: 0, permission_overwrites: [], parent_id: null, topic: null, nsfw: false, rate_limit_per_user: 0, last_message_id: null, flags: 0 }
  }

  guildObject() {
    return {
      id: this.guildId, name: 'Test server', icon: null, splash: null, discovery_splash: null, owner_id: '100000000000000001', afk_channel_id: null, afk_timeout: 300,
      verification_level: 0, default_message_notifications: 0, explicit_content_filter: 0, mfa_level: 0, application_id: null, system_channel_id: null,
      system_channel_flags: 0, rules_channel_id: null, vanity_url_code: null, description: null, banner: null, premium_tier: 0, premium_subscription_count: 0,
      preferred_locale: 'en-US', public_updates_channel_id: null, nsfw_level: 0, premium_progress_bar_enabled: false, safety_alerts_channel_id: null,
      features: [], emojis: [], stickers: [], joined_at: now(), large: false, member_count: 3, voice_states: [], threads: [], presences: [], stage_instances: [],
      guild_scheduled_events: [], soundboard_sounds: [],
      roles: [{ id: this.guildId, name: '@everyone', color: 0, colors: { primary_color: 0, secondary_color: null, tertiary_color: null }, hoist: false, position: 0, permissions: String(this.permissions), managed: false, mentionable: false, flags: 0 }],
      channels: [this.channelObject(this.channel), this.channelObject(this.otherChannel)],
      members: [this.member(this.bot)]
    }
  }

  member(user) {
    return { user, nick: null, avatar: null, banner: null, roles: [], joined_at: now(), premium_since: null, deaf: false, mute: false, flags: 0, pending: false, permissions: '0', communication_disabled_until: null }
  }

  // ---- Gateway ----
  connect(socket, url) {
    const query = new URL(url, 'wss://gateway.discord.gg').searchParams
    if (query.get('encoding') !== 'json' || !query.get('v')) this.problems.push(`gateway address ${url}`)
    if (this.fault?.kind === 'hang') return
    const deflate = query.get('compress') === 'zlib-stream' ? zlib.createDeflate() : null
    if (deflate) deflate.on('data', (chunk) => socket.readyState === 1 && socket.send(chunk))
    let session = null
    const raw = (packet) => {
      const text = JSON.stringify(packet)
      if (deflate) { deflate.write(text); deflate.flush(zlib.constants.Z_SYNC_FLUSH) } else socket.send(text)
    }
    const client = { socket, raw, dispatch: (event, data) => {
      const packet = { op: 0, t: event, s: ++session.sequence, d: data }
      session.sent.push(packet)
      raw(packet)
    } }
    this.sockets.add(client)
    socket.on('close', () => this.sockets.delete(client))
    raw({ op: 10, s: null, t: null, d: { heartbeat_interval: 41250 } })
    socket.on('message', (data) => {
      const packet = JSON.parse(data)
      if (packet.op === 1) return raw({ op: 11, s: null, t: null, d: null })
      if (packet.op === 2) {
        this.identifies++
        if (packet.d.token !== this.token) return socket.close(4004, 'Authentication failed.')
        const problems = ['properties', 'intents'].filter((key) => packet.d[key] === undefined)
        if (problems.length) this.problems.push(`identify without ${problems}`)
        this.intents = packet.d.intents
        session = { id: `session${this.identifies}`, sequence: 0, sent: [] }
        this.sessions.set(session.id, session)
        client.dispatch('READY', { v: 10, user: this.bot, guilds: [{ id: this.guildId, unavailable: true }], session_id: session.id, resume_gateway_url: 'wss://gateway-test-1.discord.gg', shard: [0, 1], session_type: 'normal', application: { id: this.bot.id, flags: 0 }, private_channels: [], relationships: [], presences: [] })
        // Without the GUILDS intent Discord sends no GUILD_CREATE.
        if (packet.d.intents & 1) client.dispatch('GUILD_CREATE', this.guildObject())
        client.ready = true
      } else if (packet.op === 6) {
        this.resumes++
        session = this.sessions.get(packet.d.session_id)
        if (!session || packet.d.token !== this.token) return raw({ op: 9, d: false, s: null, t: null })
        session.sent.filter((sent) => sent.s > packet.d.seq).forEach(raw)
        client.dispatch('RESUMED', {})
        client.ready = true
      }
    })
  }

  online() { return [...this.sockets].some((client) => client.ready) }
  dispatch(event, data) {
    const client = [...this.sockets].find((candidate) => candidate.ready)
    if (!client) throw new Error('no bot is connected to the gateway')
    client.dispatch(event, data)
  }
  askToReconnect() { for (const client of this.sockets) { client.ready = false; client.raw({ op: 7, d: null, s: null, t: null }) } }
  forgetSessions() { this.sessions.clear(); for (const client of this.sockets) client.socket.terminate() }
  setPermissions(permissions) {
    this.permissions = permissions
    this.dispatch('GUILD_ROLE_UPDATE', { guild_id: this.guildId, role: this.guildObject().roles[0] })
  }

  // ---- What people do in Discord ----
  async interact(user, channel, type, data, message) {
    const id = snowflake()
    const token = `interaction-${id}`
    const interaction = { id, token, at: Date.now(), channelId: channel.id, message, answers: [] }
    this.interactions.set(id, interaction)
    this.dispatch('INTERACTION_CREATE', {
      id, application_id: this.bot.id, type, data, token, version: 1, guild_id: this.guildId, guild: { id: this.guildId, features: [], locale: 'en-US' },
      channel_id: channel.id, channel: this.channelObject(channel), member: { ...this.member(user), permissions: String(this.permissions) },
      app_permissions: String(this.permissions), locale: 'en-US', guild_locale: 'en-US', entitlements: [], context: 0,
      authorizing_integration_owners: { 0: this.guildId }, attachment_size_limit: 10485760,
      ...(message ? { message: structuredClone(message) } : {})
    })
    return interaction
  }

  /** Presses the button with this label, or a custom_id from an older version of the message. */
  press(user, message, labelOrId) {
    const buttons = message.components.flatMap((row) => row.components)
    const customId = buttons.find((button) => button.label === labelOrId)?.custom_id ?? labelOrId
    return this.interact(user, this.channel, 3, { component_type: 2, custom_id: customId, id: 2 }, message)
  }

  slash(user, channel, words, options = {}) {
    let level = Object.entries(options).map(([name, value]) => ({ name, value, type: Number.isInteger(value) ? 4 : 3 }))
    words.slice().reverse().forEach((name, index) => { level = [{ name, type: index === 1 ? 2 : 1, options: level }] })
    const command = this.commands.find((candidate) => candidate.name === 'gatehouse')
    return this.interact(user, channel, 2, { id: command.id, name: 'gatehouse', type: 1, guild_id: undefined, options: level })
  }

  inChannel() { return [...this.messages.values()].filter((message) => message.channel_id === this.channel.id) }
}

export class TelegramStandin {
  constructor(token) {
    this.token = token
    this.bot = { id: 7000000001, is_bot: true, first_name: 'Gatehouse Test', username: 'gatehouse_test_bot', can_join_groups: true, can_read_all_group_messages: false, supports_inline_queries: false }
    this.messages = new Map()
    this.updates = []
    this.nextUpdate = 5000
    this.nextMessage = 100
    this.queries = new Map()
    this.waiting = null
    this.problems = []
    this.requests = []
    this.fault = null
    this.blocked = false
    this.bannedUntil = 0
    this.window = new Window(20, 60000)
    this.limited = false
  }

  person(name) { const id = 800000000 + this.nextMessage++; return { id, is_bot: false, first_name: name, username: name.toLowerCase(), language_code: 'en' } }
  privateChat(user) { return { id: user.id, first_name: user.first_name, username: user.username, type: 'private' } }

  async handle(request, response) {
    const text = await readBody(request)
    const match = /^\/bot([^/]+)\/(\w+)$/.exec(request.url)
    const entry = { at: Date.now(), method: match?.[2], body: text ? JSON.parse(text) : {} }
    this.requests.push(entry)
    const send = (status, value, headers = {}) => {
      entry.status = status
      response.writeHead(status, { 'content-type': 'application/json', ...headers })
      response.end(JSON.stringify(value))
    }
    const fail = (status, description, parameters) => send(status, { ok: false, error_code: status, description, ...(parameters ? { parameters } : {}) },
      parameters?.retry_after ? { 'retry-after': parameters.retry_after } : {})
    if (this.fault?.kind === 'hang') return
    if (this.fault?.kind === 'error') return fail(this.fault.status, 'Internal Server Error')
    if (this.fault?.kind === 'slow' && entry.method !== 'getUpdates') await new Promise((resolve) => setTimeout(resolve, this.fault.milliseconds))
    if (!match) return fail(404, 'Not Found')
    if (match[1] !== this.token) return fail(401, 'Unauthorized')
    // The official server turns every JSON value into text first, so a number may arrive as a string.
    const args = Object.fromEntries(Object.entries(entry.body).map(([key, value]) => [key, typeof value === 'object' ? JSON.stringify(value) : String(value)]))
    if (entry.method === 'getUpdates') return this.getUpdates(args, send, fail, response)
    if (entry.method === 'getMe') return send(200, { ok: true, result: this.bot })
    if (entry.method === 'setMyCommands') {
      for (const { command, description } of JSON.parse(args.commands)) {
        if (!/^[a-z0-9_]{1,32}$/.test(command) || !description || description.length > 256) this.problems.push(`command ${command}`)
      }
      return send(200, { ok: true, result: true })
    }
    if (entry.method === 'answerCallbackQuery') {
      const query = this.queries.get(args.callback_query_id)
      if (!query || query.answered) return fail(400, 'Bad Request: query is too old and response timeout expired or query ID is invalid')
      if ((args.text ?? '').length > 200) { this.problems.push('callback answer over 200 characters'); return fail(400, 'Bad Request: MESSAGE_TOO_LONG') }
      query.answered = Date.now()
      query.text = args.text ?? ''
      return send(200, { ok: true, result: true })
    }
    if (entry.method === 'sendMessage' || entry.method === 'editMessageText') {
      if (this.blocked) return fail(403, 'Forbidden: bot was blocked by the user')
      if (Date.now() < this.bannedUntil) {
        // A message that was already on its way when the first refusal arrived could not know.
        entry.early = Date.now() - this.bannedSince > 1000
        return this.tooMany(fail)
      }
      if (this.limited && this.window.take().exceeded) {
        this.bannedUntil = this.window.start + this.window.milliseconds
        this.bannedSince = Date.now()
        return this.tooMany(fail)
      }
      return this.writeMessage(entry.method, args, send, fail)
    }
    this.problems.push(`unexpected method ${entry.method}`)
    return fail(404, 'Not Found: method not found')
  }

  tooMany(fail) {
    const wait = Math.max(1, Math.ceil((this.bannedUntil - Date.now()) / 1000))
    return fail(429, `Too Many Requests: retry after ${wait}`, { retry_after: wait })
  }

  writeMessage(method, args, send, fail) {
    const chat = [...this.messages.values(), ...this.chats()].map((known) => known.chat ?? known).find((known) => String(known.id) === args.chat_id)
    if (!chat) return fail(400, 'Bad Request: chat not found')
    if (!args.text) { this.problems.push('empty text'); return fail(400, 'Bad Request: message text is empty') }
    if (args.text.length > 4096) { this.problems.push(`text of ${args.text.length} characters`); return fail(400, 'Bad Request: message is too long') }
    const markup = args.reply_markup ? JSON.parse(args.reply_markup) : undefined
    for (const button of (markup?.inline_keyboard ?? []).flat()) {
      if (!button.text || Buffer.byteLength(button.callback_data) < 1 || Buffer.byteLength(button.callback_data) > 64) {
        this.problems.push(`button ${JSON.stringify(button)}`)
        return fail(400, 'Bad Request: BUTTON_DATA_INVALID')
      }
    }
    const keyboard = markup?.inline_keyboard?.flat().length ? { reply_markup: markup } : {}
    if (method === 'sendMessage') {
      const message = { message_id: this.nextMessage++, from: this.bot, chat, date: Math.floor(Date.now() / 1000), text: args.text, ...keyboard }
      this.messages.set(String(message.message_id), message)
      return send(200, { ok: true, result: message })
    }
    const message = this.messages.get(args.message_id)
    if (!message || String(message.chat.id) !== args.chat_id) return fail(400, 'Bad Request: message to edit not found')
    if (message.text === args.text && JSON.stringify(message.reply_markup ?? null) === JSON.stringify(keyboard.reply_markup ?? null)) {
      return fail(400, 'Bad Request: message is not modified: specified new message content and reply markup are exactly the same as a current content and reply markup of the message')
    }
    message.text = args.text
    delete message.reply_markup
    Object.assign(message, keyboard, { edit_date: Math.floor(Date.now() / 1000) })
    return send(200, { ok: true, result: message })
  }

  chats() { return this.knownChats ?? [] }

  getUpdates(args, send, fail, response) {
    if (this.waiting) this.waiting.fail(409, 'Conflict: terminated by other getUpdates request; make sure that only one bot instance is running')
    const offset = Number(args.offset ?? 0)
    if (offset > 0) this.updates = this.updates.filter((update) => update.update_id >= offset)
    const finish = () => {
      if (this.waiting !== waiting) return
      clearTimeout(waiting.timer)
      this.waiting = null
      send(200, { ok: true, result: this.updates.slice(0, 100) })
    }
    const waiting = { finish, fail: (...error) => { clearTimeout(waiting.timer); this.waiting = null; fail(...error) } }
    this.waiting = waiting
    response.on('close', () => { if (this.waiting === waiting) { clearTimeout(waiting.timer); this.waiting = null } })
    if (this.updates.length) return finish()
    waiting.timer = setTimeout(finish, Math.min(50, Number(args.timeout ?? 0)) * 1000)
  }

  push(update) {
    this.updates.push({ update_id: this.nextUpdate++, ...update })
    this.waiting?.finish()
  }

  /** The connection of the waiting getUpdates dies without a sign, as behind a router that forgot it. */
  loseWaitingPoll() {
    if (!this.waiting) return false
    clearTimeout(this.waiting.timer)
    this.waiting = null
    return true
  }

  // ---- What people do in Telegram ----
  say(user, chat, text) {
    this.knownChats = [...this.chats().filter((known) => known.id !== chat.id), chat]
    const message = { message_id: this.nextMessage++, from: user, chat, date: Math.floor(Date.now() / 1000), text }
    if (text.startsWith('/')) message.entities = [{ offset: 0, length: text.split(' ')[0].length, type: 'bot_command' }]
    this.push({ message })
  }

  /** Presses the button that contains this label, or a callback_data from an older version of the message. */
  press(user, message, labelOrData) {
    const button = (message.reply_markup?.inline_keyboard ?? []).flat().find((candidate) => candidate.text.includes(labelOrData))
    const id = String(4000000000000000 + this.nextUpdate)
    const query = { id, at: Date.now(), answered: 0 }
    this.queries.set(id, query)
    this.push({ callback_query: { id, from: user, message: structuredClone(message), chat_instance: '1', data: button?.callback_data ?? labelOrData } })
    return query
  }

  in(chat) { return [...this.messages.values()].filter((message) => message.chat.id === chat.id) }
}

/** Answers as discord.com, gateway.discord.gg and api.telegram.org on one port, told apart by the host name. */
export class ChatServer {
  constructor({ discord, telegram, key, cert, port = 443, address = '127.0.0.1' }) {
    Object.assign(this, { discord, telegram, port, address })
    this.options = { key: fs.readFileSync(key), cert: fs.readFileSync(cert) }
  }

  async start() {
    this.connections = new Set()
    this.server = https.createServer(this.options, (request, response) => {
      const service = request.headers.host?.startsWith('api.telegram.org') ? this.telegram : this.discord
      service.handle(request, response).catch((error) => { service.problems.push(String(error?.stack ?? error)); response.destroy() })
    })
    this.server.on('connection', (socket) => { this.connections.add(socket); socket.on('close', () => this.connections.delete(socket)) })
    this.gateway = new WebSocketServer({ server: this.server, perMessageDeflate: false })
    this.gateway.on('connection', (socket, request) => this.discord.connect(socket, request.url))
    await new Promise((resolve, reject) => { this.server.once('error', reject); this.server.listen(this.port, this.address, resolve) })
  }

  /** From here on both services are gone: open connections break and new ones are refused. */
  async stop() {
    for (const socket of this.connections) socket.destroy()
    this.discord.sockets.clear()
    this.telegram.waiting = null
    await new Promise((resolve) => this.server.close(resolve))
  }
}

export const DiscordPermissions = { VIEW_CHANNEL, SEND_MESSAGES, EMBED_LINKS, READ_HISTORY }
