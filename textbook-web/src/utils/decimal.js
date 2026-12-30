const DECIMAL_PATTERN = /^([+-]?)(\d+)(?:\.(\d+))?$/

export function toCents(value) {
  if (value == null) return null
  let raw
  if (typeof value === 'number') {
    if (!Number.isFinite(value)) return null
    raw = String(value)
  } else if (typeof value === 'string') {
    raw = value.trim()
  } else {
    return null
  }
  const match = DECIMAL_PATTERN.exec(raw)
  if (!match) return null
  const [, sign, integerPart, fractionPart = ''] = match
  const centsDigits = (fractionPart + '00').slice(0, 2)
  let cents = BigInt(integerPart) * 100n + BigInt(centsDigits)
  if (fractionPart.length > 2 && fractionPart.charCodeAt(2) >= 53) cents += 1n
  return sign === '-' ? -cents : cents
}

export function formatCents(cents, { fallback = '—' } = {}) {
  if (cents == null) return fallback
  let value
  try {
    value = typeof cents === 'bigint' ? cents : BigInt(cents)
  } catch {
    return fallback
  }
  const negative = value < 0n
  const absolute = negative ? -value : value
  return `${negative ? '-' : ''}${absolute / 100n}.${(absolute % 100n).toString().padStart(2, '0')}`
}

export function formatYuan(value, { fallback = '—' } = {}) {
  const cents = toCents(value)
  if (cents == null) return fallback
  const negative = cents < 0n
  return `${negative ? '-' : ''}¥${formatCents(negative ? -cents : cents)}`
}
