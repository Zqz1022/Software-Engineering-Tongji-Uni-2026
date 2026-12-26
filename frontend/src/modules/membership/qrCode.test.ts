import { expect, it } from 'vitest'
import { encodeQrMatrix } from './qrCode'

it.each([14, 26, 42, 62, 84, 106, 122, 152, 180, 213])(
  'encodes %i bytes with complete finder patterns',
  (length) => {
    const text = 'weixin://wxpay/bizpayurl?pr='.slice(0, length).padEnd(length, 'x')
    const matrix = encodeQrMatrix(text)
    const size = matrix.length
    expect(size).toBe(21 + 4 * [14, 26, 42, 62, 84, 106, 122, 152, 180, 213].indexOf(length))
    expect(matrix).toEqual(encodeQrMatrix(text))
    for (const line of matrix) {
      expect(line).toHaveLength(size)
      expect([...line].every((value) => typeof value === 'boolean')).toBe(true)
    }
    for (const [row, col] of [
      [0, 0],
      [0, size - 7],
      [size - 7, 0],
    ]) {
      expect(
        matrix.slice(row, row + 7).map((line) =>
          line
            .slice(col, col + 7)
            .map(Number)
            .join(''),
        ),
      ).toEqual(['1111111', '1000001', '1011101', '1011101', '1011101', '1000001', '1111111'])
    }
    expect(matrix[size - 8][8]).toBe(true)
  },
)
it('counts UTF-8 bytes rather than characters', () => {
  expect(() => encodeQrMatrix('')).toThrow(/empty/)
  expect(() => encodeQrMatrix('x'.repeat(214))).toThrow(/213/)
  expect(encodeQrMatrix('微'.repeat(71))).toHaveLength(57)
  expect(() => encodeQrMatrix('微'.repeat(72))).toThrow(/213/)
})
