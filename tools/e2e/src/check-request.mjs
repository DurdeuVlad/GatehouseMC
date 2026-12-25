// Asserts that a stopped server has exactly one pending request for a player, with this many attempts.
import fs from 'node:fs'
import path from 'node:path'
import initSqlJs from 'sql.js'

const [serverDirectory, username, attempts] = process.argv.slice(2)
const configDirectory = path.join(serverDirectory, 'config')
const databases = fs.readdirSync(configDirectory, { recursive: true }).filter((name) => name.endsWith('.sqlite'))
const expected = path.join('gatehousemc', 'requests.sqlite')
if (databases.length !== 1 || databases[0] !== expected) {
  throw new Error(`expected only ${expected}, found: ${databases.join(', ') || 'no database'}`)
}
if (fs.existsSync(path.join(configDirectory, `${expected}-wal`))
  && fs.statSync(path.join(configDirectory, `${expected}-wal`)).size > 0) {
  throw new Error('the server did not shut down cleanly: the write-ahead log is not empty')
}
const SQL = await initSqlJs()
const database = new SQL.Database(fs.readFileSync(path.join(configDirectory, expected)))
const rows = database.exec('SELECT requested_name, status, attempt_count FROM whitelist_requests')[0]?.values ?? []
console.log(JSON.stringify(rows))
if (JSON.stringify(rows) !== JSON.stringify([[username, 'PENDING', Number(attempts)]])) {
  throw new Error(`expected one pending request for ${username} with ${attempts} attempt(s)`)
}
