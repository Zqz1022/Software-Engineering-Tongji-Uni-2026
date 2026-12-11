import { describe, expect, it } from 'vitest'
import { Timeline, type Message } from './timeline'

const message = (sequence: number): Message => ({
  id: sequence,
  conversationId: 1,
  sequence,
  senderId: 2,
  clientRequestId: `00000000-0000-4000-8000-${String(sequence).padStart(12, '0')}`,
  body: `消息 ${sequence}`,
  createdAt: '2026-12-11T10:00:00Z',
})
describe('私聊连续历史与去重', () => {
  it('乱序第7条不越过缺失第6条，补齐后按序显示', () => {
    const state = new Timeline()
    state.seed({
      items: [message(4), message(5)],
      highWatermark: 5,
      hasMore: true,
      nextBeforeSequence: 4,
      nextAfterSequence: null,
    })
    state.merge([message(7), message(5)])
    expect(state.contiguous).toBe(5)
    expect(state.displayed().map((m) => m.sequence)).toEqual([4, 5])
    state.merge([message(6), message(7)])
    expect(state.contiguous).toBe(7)
    expect(state.displayed().map((m) => m.sequence)).toEqual([4, 5, 6, 7])
  })
  it('HTTP、重复推送和历史合并只保留同一消息一次，旧历史不回退恢复游标', () => {
    const state = new Timeline()
    state.seed({
      items: [message(51), message(52)],
      highWatermark: 52,
      hasMore: true,
      nextBeforeSequence: 51,
      nextAfterSequence: null,
    })
    state.merge([message(52), message(53), message(1)])
    expect(state.contiguous).toBe(53)
    expect(state.messages.map((m) => m.sequence)).toEqual([1, 51, 52, 53])
  })
  it('空会话从第1条开始连续接收', () => {
    const state = new Timeline()
    state.seed({
      items: [],
      highWatermark: 0,
      hasMore: false,
      nextBeforeSequence: null,
      nextAfterSequence: null,
    })
    state.merge([message(1)])
    expect(state.contiguous).toBe(1)
  })
})
