/* Node 22+. Run from a host with private reachability to the desktop container. */
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { performance } from 'node:perf_hooks'

const [base, mappingFile] = process.argv.slice(2)
assert(base && mappingFile, 'Usage: node tests/smoke.mjs http://PRIVATE_IP:8080/guacamole/ USER_MAPPING')
const url = new URL(base)
const mapping = await readFile(mappingFile, 'utf8')
const password = mapping.match(/password="([\w-]+)"/)?.[1]
assert(password, 'Expected a generated user mapping')
const tokens = new URL('api/tokens', url)
const bad = await fetch(tokens, {
  method: 'POST',
  body: new URLSearchParams({ username: 'newman', password: 'invalid' }),
})
assert.equal(bad.status, 403)
const response = await fetch(tokens, {
  method: 'POST',
  body: new URLSearchParams({ username: 'newman', password }),
})
assert.equal(response.status, 200)
const { authToken, dataSource } = await response.json()
const tunnel = new URL('websocket-tunnel', url)
tunnel.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
tunnel.search = new URLSearchParams({
  token: authToken,
  GUAC_DATA_SOURCE: dataSource,
  GUAC_ID: 'Newman Edge Desktop',
  GUAC_TYPE: 'c',
  GUAC_WIDTH: '390',
  GUAC_HEIGHT: '844',
  GUAC_DPI: '96',
  GUAC_IMAGE: 'image/png',
})
const start = performance.now()
await new Promise((resolve, reject) => {
  const ws = new WebSocket(tunnel, 'guacamole')
  const deadline = setTimeout(() => {
    ws.close()
    reject(new Error('Timed out waiting for the guest framebuffer'))
  }, 15000)
  ws.addEventListener('message', ({ data }) => {
    if (data.includes('3.img,') || data.includes('3.png,')) {
      clearTimeout(deadline)
      ws.close()
      resolve()
    } else if (data.includes('5.error,')) {
      clearTimeout(deadline)
      ws.close()
      reject(new Error('Guacamole rejected the desktop connection'))
    }
  })
  ws.addEventListener('error', () => {
    clearTimeout(deadline)
    reject(new Error('WebSocket connection failed'))
  })
})
console.log(`Invalid credentials denied. Authenticated 390×844 session received a guest frame in ${Math.round(performance.now() - start)} ms.`)
process.exit(0)
