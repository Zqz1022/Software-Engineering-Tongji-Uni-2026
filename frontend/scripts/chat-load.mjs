import { chromium } from '@playwright/test'
import { readFile, writeFile, mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'
import { performance } from 'node:perf_hooks'
import { randomUUID } from 'node:crypto'
import os from 'node:os'

const baseURL = process.env.CHAT_LOAD_URL ?? 'http://127.0.0.1:5173'
const seconds = Number(process.env.CHAT_LOAD_SECONDS ?? 300)
if (!Number.isInteger(seconds) || seconds < 1) throw new Error('Invalid duration')
const users = JSON.parse(
  await readFile(
    process.env.CHAT_LOAD_SESSIONS ?? '../backend/target/chat-load-sessions.json',
    'utf8',
  ),
)
if (users.length !== 20 || new Set(users.map((u) => u.id)).size !== 20)
  throw new Error('Requires 20 distinct authenticated fixture users')
const run = randomUUID()
const root = resolve(process.env.CHAT_LOAD_OUTPUT ?? '../docs/development/evidence/chat-load')
await mkdir(root, { recursive: true })
const browser = await chromium.launch({
  channel: process.env.PLAYWRIGHT_CHANNEL,
  headless: true,
  args: [
    '--disable-background-timer-throttling',
    '--disable-renderer-backgrounding',
    '--disable-backgrounding-occluded-windows',
  ],
})
const clients = [],
  rows = [],
  displays = new Map()
const wait = (ms) => new Promise((done) => setTimeout(done, Math.max(0, ms)))
let summary
try {
  for (let index = 0; index < users.length; index++) {
    const context = await browser.newContext({ baseURL, viewport: { width: 1100, height: 900 } })
    await context.addCookies([
      {
        name: 'SESSION',
        value: users[index].cookie,
        url: baseURL,
        httpOnly: true,
        sameSite: 'Lax',
      },
    ])
    const page = await context.newPage()
    await page.exposeBinding('chatLoadDisplayed', (_source, key) => {
      const row = rows.find((r) => r.clientRequestId === key)
      if (!row || row.receiver !== index) return
      if (!displays.has(key)) displays.set(key, performance.now())
    })
    clients.push({ context, page, id: users[index].id })
  }
  for (let i = 0; i < 20; i++) {
    const client = clients[i],
      peer = clients[i ^ 1]
    const csrf = await (await client.context.request.get('/api/v1/auth/csrf')).json()
    client.csrf = csrf
    const response = await client.context.request.post('/api/v1/chat/conversations', {
      data: { targetUserId: peer.id },
      headers: { [csrf.headerName]: csrf.token },
    })
    if (!response.ok()) throw new Error('Conversation fixture failed ' + response.status())
    client.conversation = (await response.json()).id
    await client.page.goto(`/chat/${client.conversation}`)
    await client.page.getByRole('status').filter({ hasText: '已连接' }).waitFor({ timeout: 30000 })
    await client.page.evaluate(() => {
      const seen = new Set()
      const scan = () => {
        for (const element of document.querySelectorAll('article[data-request-id]')) {
          const key = element.getAttribute('data-request-id')
          if (seen.has(key)) continue
          seen.add(key)
          requestAnimationFrame(() =>
            requestAnimationFrame(() => {
              const rect = element.getBoundingClientRect(),
                log = document.querySelector('[role=log]').getBoundingClientRect()
              if (rect.width && rect.height && rect.bottom > log.top && rect.top < log.bottom)
                window.chatLoadDisplayed(key)
            }),
          )
        }
      }
      new MutationObserver(scan).observe(document.querySelector('[role=log]'), {
        childList: true,
        subtree: true,
      })
    })
  }
  const started = performance.now(),
    sending = []
  for (let i = 0; i < seconds * 5; i++) {
    await wait(started + i * 200 - performance.now())
    const sender = i % 20,
      client = clients[sender]
    const row = {
      index: i,
      sender,
      receiver: sender ^ 1,
      clientRequestId: randomUUID(),
      startedMs: performance.now() - started,
      attempts: 0,
      httpStatus: null,
      error: null,
      latencyMs: null,
    }
    rows.push(row)
    const begin = performance.now()
    row.controllerStart = begin
    sending.push(
      (async () => {
        try {
          row.attempts++
          const response = await client.context.request.post(
            `/api/v1/chat/conversations/${client.conversation}/messages`,
            {
              data: { clientRequestId: row.clientRequestId, body: `US20 ${run} ${i}` },
              headers: { [client.csrf.headerName]: client.csrf.token },
              timeout: 10000,
            },
          )
          row.httpStatus = response.status()
          if (!response.ok()) row.error = `HTTP ${response.status()}`
        } catch (error) {
          // Playwright call logs can include CSRF/session headers; reports need
          // the failure category, never a serialized authenticated request.
          row.error = error instanceof Error ? error.name : 'REQUEST_FAILED'
        }
      })(),
    )
    if ((i + 1) % 100 === 0) console.log(`Sent ${i + 1}/${seconds * 5}`)
  }
  await wait(started + seconds * 1000 - performance.now())
  await Promise.all(sending)
  await wait(2000)
  for (const row of rows) {
    if (displays.has(row.clientRequestId))
      row.latencyMs = displays.get(row.clientRequestId) - row.controllerStart
    delete row.controllerStart
  }
  const keys = new Set(rows.map((r) => r.clientRequestId)),
    saved = [],
    visibleDuplicates = []
  for (let i = 0; i < 20; i += 2) {
    const client = clients[i]
    let after = 0,
      through
    for (;;) {
      const q = new URLSearchParams({ afterSequence: String(after), limit: '100' })
      if (through !== undefined) q.set('throughSequence', String(through))
      const response = await client.context.request.get(
        `/api/v1/chat/conversations/${client.conversation}/messages?${q}`,
      )
      if (!response.ok()) throw new Error('History reconciliation failed ' + response.status())
      const page = await response.json()
      through ??= page.highWatermark
      saved.push(...page.items.filter((m) => keys.has(m.clientRequestId)))
      if (!page.hasMore) break
      after = page.nextAfterSequence
    }
  }
  for (let i = 0; i < 20; i++) {
    const visible = await clients[i].page
      .locator('article[data-request-id]')
      .evaluateAll((nodes) => nodes.map((n) => n.getAttribute('data-request-id')))
    for (const key of new Set(visible))
      if (keys.has(key) && visible.filter((v) => v === key).length > 1) visibleDuplicates.push(key)
  }
  const samples = rows.map((r) => r.latencyMs ?? Infinity).sort((a, b) => a - b)
  const p95 = samples[Math.ceil(samples.length * 0.95) - 1]
  const duplicates = saved.length - new Set(saved.map((m) => m.clientRequestId)).size
  const missing = rows.length - new Set(saved.map((m) => m.clientRequestId)).size
  const failures = rows.filter((r) => r.error || r.latencyMs === null).length
  summary = {
    run,
    date: new Date().toISOString(),
    durationSeconds: seconds,
    ratePerSecond: 5,
    users: 20,
    messages: rows.length,
    receiverDisplaySamples: displays.size,
    p95Ms: Number.isFinite(p95) ? p95 : null,
    failures,
    saved: saved.length,
    missing,
    duplicates,
    visibleDuplicates: visibleDuplicates.length,
    passed:
      seconds === 300 &&
      rows.length === 1500 &&
      failures === 0 &&
      missing === 0 &&
      duplicates === 0 &&
      visibleDuplicates.length === 0 &&
      p95 <= 1000,
    environment: {
      os: os.platform() + ' ' + os.release(),
      cpu: os.cpus()[0]?.model,
      logicalCpus: os.cpus().length,
      totalRamGiB: Math.round(os.totalmem() / 1024 ** 3),
      node: process.version,
      browser: browser.version(),
      network: 'single host loopback; frontend Vite -> backend -> Docker MySQL 8.4.8',
      measurement:
        'controller monotonic clock before HTTP request to receiver DOM insertion + two animation frames + visible message bounds; all attempts retained',
    },
  }
  await clients[1].page.screenshot({ path: resolve(root, 'receiver.png'), fullPage: true })
} finally {
  await writeFile(resolve(root, 'samples.json'), JSON.stringify(rows, null, 2) + '\n')
  if (summary)
    await writeFile(resolve(root, 'summary.json'), JSON.stringify(summary, null, 2) + '\n')
  await browser.close()
}
console.log(JSON.stringify(summary, null, 2))
if (!summary?.passed) process.exitCode = 1
