const beijingOffset = 8 * 60 * 60 * 1000

export function beijingInput(value: string | null) {
  return value ? new Date(Date.parse(value) + beijingOffset).toISOString().slice(0, -1) : ''
}

export function expiryInstant(input: string): string | null {
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2}(?:\.\d{1,3})?)?$/.test(input)) return null
  const date = new Date(input + '+08:00')
  if (!Number.isFinite(date.getTime()) || date.getTime() < 0) return null
  // Reject normalized invalid dates, including 30 February.
  const seconds = input.length === 16 ? input + ':00' : input
  const expected = seconds.includes('.') ? seconds.padEnd(23, '0') : seconds + '.000'
  return beijingInput(date.toISOString()) === expected ? date.toISOString() : null
}

export function formatExpiry(value: string | null | undefined) {
  return value
    ? new Date(value).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false })
    : '未设置'
}
