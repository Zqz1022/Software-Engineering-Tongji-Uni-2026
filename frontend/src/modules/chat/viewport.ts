export function nearBottom(log: HTMLElement) {
  return log.scrollHeight - log.clientHeight - log.scrollTop <= 48
}

function bounds(log: HTMLElement) {
  const top = log.getBoundingClientRect().top + log.clientTop
  return { top: Math.max(0, top), bottom: Math.min(window.innerHeight, top + log.clientHeight) }
}

export function visibleSequence(log: HTMLElement) {
  if (!log.clientHeight) return undefined
  const view = bounds(log)
  let sequence: number | undefined
  for (const row of log.querySelectorAll<HTMLElement>('[data-message-id]')) {
    const rect = row.getBoundingClientRect()
    const value = Number(row.dataset.sequence)
    // A row must have reached its visible bottom, not merely exist in the DOM.
    if (
      rect.height > 0 &&
      rect.bottom > view.top &&
      rect.bottom <= view.bottom + 1 &&
      Number.isSafeInteger(value)
    )
      sequence = Math.max(sequence ?? 0, value)
  }
  return sequence
}

export function captureAnchor(log: HTMLElement) {
  const view = bounds(log)
  const row = [...log.querySelectorAll<HTMLElement>('[data-message-id]')].find((item) => {
    const rect = item.getBoundingClientRect()
    return rect.bottom > view.top && rect.top < view.bottom
  })
  return {
    id: row?.dataset.messageId,
    top: row?.getBoundingClientRect().top,
    scrollTop: log.scrollTop,
    height: log.scrollHeight,
  }
}

export function restoreAnchor(log: HTMLElement, anchor: ReturnType<typeof captureAnchor>) {
  const row = [...log.querySelectorAll<HTMLElement>('[data-message-id]')].find(
    (item) => item.dataset.messageId === anchor.id,
  )
  log.scrollTop =
    row && anchor.top !== undefined
      ? log.scrollTop + row.getBoundingClientRect().top - anchor.top
      : anchor.scrollTop + log.scrollHeight - anchor.height
}
