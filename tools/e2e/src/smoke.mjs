import { createRequire } from 'node:module'

import mc from 'minecraft-protocol'

const require = createRequire(import.meta.url)

const host = process.env.MC_HOST ?? '127.0.0.1'
const port = Number(process.env.MC_PORT ?? '25565')
const username = process.env.MC_USERNAME ?? 'E2E_Alice'
const version = process.env.MC_VERSION ?? '1.21.1'
const expectedStatus = process.env.MC_EXPECTED_STATUS ?? 'rejected'

if (!/^[A-Za-z0-9_]{3,16}$/.test(username)) {
  console.error('MC_USERNAME must be a valid Minecraft username (3-16 ASCII letters, digits, or underscores)')
  process.exit(2)
}

// Versions minecraft-protocol does not list yet, described by the listed version they are closest to.
// `inserted` holds the ids of packets that are new to the client, which push every later id up by one.
// Take both from the server jar: version.json, and packets.json from "net.minecraft.data.Main --reports".
const unlisted = {
  '26.1.2': { like: '26.1', protocol: 775, inserted: {} },
  '26.3': { like: '26.1', protocol: 777, inserted: { configuration: [10], play: [37, 83, 123] } }
}

function insertPacketIds(definition, ids) {
  const mapper = definition.toClient.types.packet[1][0].type[1]
  for (const id of ids) {
    mapper.mappings = Object.fromEntries(Object.entries(mapper.mappings).map(([key, name]) => {
      const shifted = Number(key) >= id ? Number(key) + 1 : Number(key)
      return [`0x${shifted.toString(16).padStart(2, '0')}`, name]
    }))
  }
}

for (const [state, ids] of Object.entries(unlisted[version]?.inserted ?? {})) {
  insertPacketIds(require('minecraft-data')(unlisted[version].like).protocol[state], ids)
}

const options = { host, port, username, version: unlisted[version]?.like ?? version, auth: 'offline' }
const client = mc.createClient(options)
if (unlisted[version]) options.protocolVersion = unlisted[version].protocol
let finished = false

const finish = (result) => {
  if (finished) return
  finished = true
  console.log(JSON.stringify(result))
  client.end()
  process.exit(result.status === expectedStatus ? 0 : 1)
}

client.on('ping', (packet) => {
  if (client.state === 'configuration') client.write('pong', { id: packet.id })
})
client.on('playerJoin', () => finish({ status: 'joined', username }))
client.on('disconnect', (packet) => {
  const reason = typeof packet.reason === 'string' ? packet.reason : JSON.stringify(packet.reason)
  const isWhitelistRejection = /not whitelisted|whitelist request|whitelisted/i.test(reason ?? '')
  finish({ status: isWhitelistRejection ? 'rejected' : 'unexpected_disconnect', username, reason, version })
})
client.on('error', (error) => finish({ status: 'error', message: error.message }))
setTimeout(() => finish({ status: 'timeout', username }), 15000)
