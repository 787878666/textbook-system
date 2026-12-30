const NETWORK_CODES = new Set([
  'ERR_NETWORK',
  'ECONNABORTED',
  'ETIMEDOUT',
  'ECONNREFUSED',
  'ECONNRESET',
  'ENOTFOUND'
])

const NETWORK_MESSAGE = /network|timeout|timed out|failed to fetch|econnaborted|econnrefused|enotfound/i

export function errorText(error) {
  const candidates = [
    error?.response?.data?.msg,
    error?.response?.data?.message,
    error?.msg,
    error?.message
  ]
  for (const candidate of candidates) {
    if (typeof candidate === 'string' && candidate.trim()) return candidate.trim()
  }
  return ''
}

export function classifyLoadError(error) {
  const message = errorText(error)
  if (message.includes('未绑定班级')) return 'UNBOUND_CLASS'
  const code = typeof error?.code === 'string' ? error.code.toUpperCase() : ''
  if (NETWORK_CODES.has(code) || (!error?.response && NETWORK_MESSAGE.test(message))) return 'NETWORK'
  return 'UNKNOWN'
}

const ERROR_COPY = {
  UNBOUND_CLASS: {
    label: '尚未绑定班级',
    detail: '当前账号尚未绑定班级，请联系教务完成班级绑定后重试。'
  },
  NETWORK: {
    label: '网络异常',
    detail: '网络连接失败或服务无响应，请检查网络后重试。'
  },
  UNKNOWN: {
    label: '服务异常',
    detail: '加载数据时发生错误，请稍后重试。'
  }
}

export function describeLoadFailure(error, { subject = '数据', hasCache = false } = {}) {
  const kind = classifyLoadError(error)
  const copy = ERROR_COPY[kind]
  const detail = errorText(error) || copy.detail
  return {
    kind,
    type: hasCache ? 'warning' : 'error',
    title: hasCache ? `${subject}刷新失败：${copy.label}` : `${subject}加载失败：${copy.label}`,
    message: hasCache
      ? `当前显示上次成功加载的结果。${detail} 请点击重试。`
      : `${detail} 请稍后重试，或点击重试按钮再次加载。`,
    detail,
    subject,
    hasCache,
    retryable: true
  }
}
