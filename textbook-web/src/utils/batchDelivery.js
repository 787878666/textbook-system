import { classifyLoadError, errorText } from './loadErrors.js'

export function describeBatchDeliverySuccess(res) {
  const raw = res?.success
  const count = typeof raw === 'number' ? raw : typeof raw === 'string' && raw.trim() !== '' ? Number(raw) : NaN
  const fail = Number(res?.fail ?? 0)
  const validCount = Number.isInteger(count) && count >= 0
  if (validCount && !(Number.isFinite(fail) && fail > 0)) {
    return {
      type: 'success',
      title: '批量发放成功',
      message: count === 0
        ? '本次成功发放 0 本，没有需要发放的记录。'
        : `本次成功发放 ${count} 本，整批发放完成。`,
      successCount: count
    }
  }
  return {
    type: 'error',
    title: '批量发放结果异常，请核对明细',
    message: '服务端返回的整批发放结果不完整，页面不会将其视为发放成功。请核对刷新后的明细，确认实际发放情况后再操作。'
  }
}

export function describeBatchDeliveryFailure(error) {
  if (classifyLoadError(error) === 'NETWORK') {
    return {
      type: 'error',
      title: '批量发放失败，结果未确认',
      message: '网络异常或服务未响应，无法确认本批次是否已发放，不能视为成功。请刷新明细核对后再决定是否重试。'
    }
  }
  const serverMessage = errorText(error)
  return {
    type: 'error',
    title: '批量发放失败：整批已回滚，成功 0 本',
    message: serverMessage
      ? `${serverMessage} 请核对刷新后的明细后再决定是否重试；本次按整批失败处理，成功数量为 0。`
      : '服务端已拒绝本次批量发放：整批已回滚，成功 0 本。请核对刷新后的明细后再决定是否重试。'
  }
}
