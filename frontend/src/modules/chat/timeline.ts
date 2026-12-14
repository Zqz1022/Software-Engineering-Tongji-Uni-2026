import type { components } from '../../api/schema'

export type Message = components['schemas']['Message']
export type Conversation = components['schemas']['Conversation']

/** A loaded newest window has an intentional floor; older unloaded history is not a gap. */
export class Timeline {
  messages: Message[] = []
  contiguous = 0
  before: number | null = null
  initialized = false

  seed(window: components['schemas']['MessageWindow']) {
    this.messages = []
    this.contiguous = window.items.length ? window.items[0]!.sequence - 1 : window.highWatermark
    this.before = window.nextBeforeSequence
    this.initialized = true
    this.merge(window.items)
  }

  merge(incoming: Message[]) {
    const unique = new Map(this.messages.map((m) => [m.id, m]))
    for (const m of incoming) unique.set(m.id, m)
    this.messages = [...unique.values()].sort((a, b) => a.sequence - b.sequence)
    const sequences = new Set(this.messages.map((m) => m.sequence))
    while (sequences.has(this.contiguous + 1)) this.contiguous++
  }

  displayed() {
    return this.messages.filter((m) => m.sequence <= this.contiguous)
  }
}
