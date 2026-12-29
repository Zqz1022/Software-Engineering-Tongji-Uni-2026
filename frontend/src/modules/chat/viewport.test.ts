import { afterEach, expect, it, vi } from 'vitest'
import { captureAnchor, nearBottom, restoreAnchor, visibleSequence } from './viewport'

function rect(top: number, bottom: number) {
  return {
    top,
    bottom,
    left: 0,
    right: 300,
    width: 300,
    height: bottom - top,
    x: 0,
    y: top,
    toJSON() {},
  }
}
function logAt(top = 100, height = 300) {
  const log = document.createElement('div')
  Object.defineProperty(log, 'clientHeight', { value: height })
  Object.defineProperty(log, 'scrollHeight', { value: 1000, configurable: true })
  vi.spyOn(log, 'getBoundingClientRect').mockReturnValue(rect(top, top + height))
  return log
}
function row(log: HTMLElement, sequence: number, top: number, bottom: number) {
  const item = document.createElement('article')
  item.dataset.messageId = String(sequence)
  item.dataset.sequence = String(sequence)
  vi.spyOn(item, 'getBoundingClientRect').mockReturnValue(rect(top, bottom))
  log.append(item)
  return item
}
afterEach(() => vi.restoreAllMocks())
it('reads only rows whose bottom has actually entered the scroll viewport', () => {
  const log = logAt()
  row(log, 1, 40, 90)
  row(log, 2, 90, 150)
  row(log, 3, 150, 250)
  row(log, 4, 350, 450)
  expect(visibleSequence(log)).toBe(3)
})
it('does not count zero layout or content below the browser window as visible', () => {
  const hidden = logAt(100, 0)
  row(hidden, 1, 100, 150)
  expect(visibleSequence(hidden)).toBeUndefined()
  const log = logAt(700)
  row(log, 2, 750, 850)
  expect(visibleSequence(log)).toBeUndefined()
})
it('keeps the same visible message at the same offset after history is prepended', () => {
  const log = logAt()
  log.scrollTop = 200
  const first = row(log, 10, 80, 150)
  const anchor = captureAnchor(log)
  vi.mocked(first.getBoundingClientRect).mockReturnValue(rect(380, 450))
  restoreAnchor(log, anchor)
  expect(log.scrollTop).toBe(500)
})
it('follows the bottom only within the small scroll tolerance', () => {
  const log = logAt()
  log.scrollTop = 600
  expect(nearBottom(log)).toBe(false)
  log.scrollTop = 680
  expect(nearBottom(log)).toBe(true)
})
