const layouts = [
  { data: 16, blocks: 1, ecc: 10, centers: [] },
  { data: 28, blocks: 1, ecc: 16, centers: [6, 18] },
  { data: 44, blocks: 1, ecc: 26, centers: [6, 22] },
  { data: 64, blocks: 2, ecc: 18, centers: [6, 26] },
  { data: 86, blocks: 2, ecc: 24, centers: [6, 30] },
  { data: 108, blocks: 4, ecc: 16, centers: [6, 34] },
  { data: 124, blocks: 4, ecc: 18, centers: [6, 22, 38] },
  { data: 154, blocks: 4, ecc: 22, centers: [6, 24, 42] },
  { data: 182, blocks: 5, ecc: 22, centers: [6, 26, 46] },
  { data: 216, blocks: 5, ecc: 26, centers: [6, 28, 50] },
]

function multiply(left: number, right: number) {
  let product = 0
  while (right) {
    if (right & 1) product ^= left
    left = (left << 1) ^ (left & 128 ? 0x11d : 0)
    right >>= 1
  }
  return product
}

function parity(data: number[], degree: number) {
  let generator = [1]
  let root = 1
  for (let power = 0; power < degree; power++) {
    generator = [...generator, 0].map(
      (value, index) => value ^ multiply(generator[index - 1] ?? 0, root),
    )
    root = multiply(root, 2)
  }
  const remainder = [...data, ...Array<number>(degree).fill(0)]
  for (let offset = 0; offset < data.length; offset++) {
    const factor = remainder[offset]
    generator.forEach((value, index) => (remainder[offset + index] ^= multiply(value, factor)))
  }
  return remainder.slice(data.length)
}

function codewords(bytes: Uint8Array, version: number) {
  const { data, blocks, ecc } = layouts[version - 1]
  const bits: number[] = []
  function append(value: number, width: number) {
    for (let shift = width - 1; shift >= 0; shift--) bits.push((value >> shift) & 1)
  }
  append(4, 4)
  append(bytes.length, version === 10 ? 16 : 8)
  bytes.forEach((byte) => append(byte, 8))
  append(0, 4)
  const payload: number[] = []
  for (let offset = 0; offset < bits.length; offset += 8)
    payload.push(bits.slice(offset, offset + 8).reduce((value, bit) => value * 2 + bit, 0))
  for (let pad = 0; payload.length < data; pad++) payload.push(pad % 2 ? 0x11 : 0xec)
  const groups = Array.from({ length: blocks }, (_, index) =>
    payload.splice(0, Math.floor(data / blocks) + Number(index >= blocks - (data % blocks))),
  )
  const stream: number[] = []
  for (const section of [groups, groups.map((group) => parity(group, ecc))]) {
    for (let index = 0; index < section[blocks - 1].length; index++) {
      for (const group of section) if (index < group.length) stream.push(group[index])
    }
  }
  return stream
}

function bch(value: number, degree: number, polynomial: number) {
  let remainder = value << degree
  for (let shift = 31 - Math.clz32(value); shift >= 0; shift--) {
    if (remainder & (1 << (shift + degree))) remainder ^= polynomial << shift
  }
  return (value << degree) | remainder
}

function format(matrix: boolean[][], mask: number) {
  const size = matrix.length
  const info = bch(mask, 10, 0x537) ^ 0x5412
  for (let bit = 0; bit < 15; bit++) {
    const dark = Boolean(info & (1 << bit))
    if (bit < 8) matrix[bit < 6 ? bit : bit + 1][8] = dark
    else matrix[8][bit === 8 ? 7 : 14 - bit] = dark
    if (bit < 8) matrix[8][size - 1 - bit] = dark
    else matrix[size - 15 + bit][8] = dark
  }
  matrix[size - 8][8] = true
}

function patterns(version: number) {
  const size = 17 + 4 * version
  const matrix = Array.from({ length: size }, () => new Array<boolean>(size))
  for (let index = 0; index < size; index++) matrix[6][index] = matrix[index][6] = index % 2 === 0
  function target(row: number, col: number, radius: number) {
    for (let vertical = -radius; vertical <= radius; vertical++) {
      for (let horizontal = -radius; horizontal <= radius; horizontal++) {
        const line = matrix[row + vertical]
        const column = col + horizontal
        if (!line || column < 0 || column >= size) continue
        const distance = Math.max(Math.abs(vertical), Math.abs(horizontal))
        line[column] = radius === 4 ? distance !== 2 && distance !== 4 : distance !== 1
      }
    }
  }
  target(3, 3, 4)
  target(size - 4, 3, 4)
  target(3, size - 4, 4)
  const centers = layouts[version - 1].centers
  for (const row of centers)
    for (const col of centers) {
      if ((row === 6 && (col === 6 || col === size - 7)) || (col === 6 && row === size - 7))
        continue
      target(row, col, 2)
    }
  format(matrix, 0)
  if (version >= 7) {
    const info = bch(version, 12, 0x1f25)
    for (let bit = 0; bit < 18; bit++) {
      const row = Math.floor(bit / 3),
        col = size - 11 + (bit % 3)
      matrix[row][col] = matrix[col][row] = Boolean(info & (1 << bit))
    }
  }
  return matrix
}

const masks: ((row: number, col: number) => number)[] = [
  (row, col) => (row + col) % 2,
  (row) => row % 2,
  (_, col) => col % 3,
  (row, col) => (row + col) % 3,
  (row, col) => (Math.floor(row / 2) + Math.floor(col / 3)) % 2,
  (row, col) => ((row * col) % 2) + ((row * col) % 3),
  (row, col) => (((row * col) % 2) + ((row * col) % 3)) % 2,
  (row, col) => (((row + col) % 2) + ((row * col) % 3)) % 2,
]

function penalty(matrix: boolean[][]) {
  const size = matrix.length
  let score = 0,
    dark = 0
  function lineScore(line: boolean[]) {
    let run = 0,
      windowBits = 0
    line.forEach((value, index) => {
      run = value === line[index - 1] ? run + 1 : 1
      if (run >= 5) score += run === 5 ? 3 : 1
      windowBits = ((windowBits << 1) | Number(value)) & 0x7ff
      if (index >= 10 && (windowBits === 0x05d || windowBits === 0x5d0)) score += 40
    })
  }
  matrix.forEach((line, row) => {
    lineScore(line)
    lineScore(matrix.map((other) => other[row]))
    line.forEach((value, col) => {
      if (value) dark++
      if (
        row &&
        col &&
        value === line[col - 1] &&
        value === matrix[row - 1][col] &&
        value === matrix[row - 1][col - 1]
      )
        score += 3
    })
  })
  return score + 10 * Math.floor(Math.abs(20 * dark - 10 * size * size) / (size * size))
}

export function encodeQrMatrix(text: string): boolean[][] {
  const bytes = new TextEncoder().encode(text)
  if (!bytes.length) throw new Error('QR input must not be empty')
  const version =
    layouts.findIndex(({ data }, index) => bytes.length + (index === 9 ? 3 : 2) <= data) + 1
  if (!version) throw new Error('QR input exceeds 213 UTF-8 bytes')
  const stream = codewords(bytes, version)
  const base = patterns(version)
  const size = base.length
  let best = base,
    lowest = Infinity
  masks.forEach((mask, index) => {
    const matrix = base.map((line) => line.slice())
    format(matrix, index)
    let bit = 0,
      upward = true
    for (let right = size - 1; right > 0; right -= 2) {
      if (right === 6) right--
      for (let step = 0; step < size; step++) {
        const row = upward ? size - 1 - step : step
        for (const col of [right, right - 1]) {
          if (matrix[row][col] !== undefined) continue
          const value = ((stream[bit >> 3] ?? 0) >> (7 - (bit % 8))) & 1
          matrix[row][col] = Boolean(value) !== (mask(row, col) === 0)
          bit++
        }
      }
      upward = !upward
    }
    const score = penalty(matrix)
    if (score < lowest) {
      best = matrix
      lowest = score
    }
  })
  return best
}
