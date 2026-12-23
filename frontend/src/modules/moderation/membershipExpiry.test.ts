import { expect, test } from 'vitest'
import { beijingInput, expiryInstant } from './membershipExpiry'

test('Beijing input is independent of host timezone and preserves milliseconds', () => {
  expect(beijingInput('2028-02-01T00:30:00.123Z')).toBe('2028-02-01T08:30:00.123')
  expect(expiryInstant('2028-02-01T08:30:00.123')).toBe('2028-02-01T00:30:00.123Z')
  expect(expiryInstant('2028-02-01T08:30')).toBe('2028-02-01T00:30:00.000Z')
  expect(expiryInstant('2028-02-01T08:30:12')).toBe('2028-02-01T00:30:12.000Z')
  expect(expiryInstant('2028-02-01T08:30:12.1')).toBe('2028-02-01T00:30:12.100Z')
  expect(expiryInstant('2028-02-29T08:30')).not.toBeNull()
})

test('invalid dates and submillisecond or timezone-bearing input cannot be submitted', () => {
  for (const value of [
    '',
    '2027-02-29T08:30',
    '2028-02-30T08:30',
    '2028-13-01T08:30',
    '1969-01-01T08:30',
    '2028-02-01T08:30Z',
    '2028-02-01T08:30:00.1234',
  ]) {
    expect(expiryInstant(value), value).toBeNull()
  }
})
