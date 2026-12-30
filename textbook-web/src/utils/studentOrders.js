import { formatYuan } from './decimal.js'
import { describeLoadFailure } from './loadErrors.js'

export function hasSeat(offer, bookType, existingType) {
  if (!offer || ![1, 2].includes(bookType)) return false
  return existingType === bookType || (bookType === 1 ? offer.newRemain : offer.oldRemain) > 0
}

// 后端 LocalDateTime 采用校区时间。带时区的日期按原时区解析。
export function beforeCutoff(deadline, now) {
  if (!deadline) return false
  const iso = deadline.replace(' ', 'T')
  return now < Date.parse(/Z$|[+-]\d{2}:\d{2}$/.test(iso) ? iso : iso + '+08:00')
}

export function canAct(row, now, stale) {
  return !stale && orderRowPresentation(row).showActions && beforeCutoff(row.deadline, now)
}

export function quoteDisplay(row) {
  return {
    newPrice: formatYuan(row?.newPrice),
    oldPrice: formatYuan(row?.oldPrice),
    amountDue: formatYuan(row?.amountDue)
  }
}

function pendingBase(state, message) {
  switch (state) {
    case 'AVAILABLE':
      return {
        state,
        badgeLabel: '可选',
        badgeType: 'primary',
        canChoose: true,
        notice: message ? { type: 'info', title: '选书提示', message } : null,
        rowTip: '',
        emptyText: '当前没有需要选择的教材'
      }
    case 'ALL_CHOSEN':
      return {
        state,
        badgeLabel: '已全部选完',
        badgeType: 'success',
        canChoose: false,
        notice: {
          type: 'success',
          title: '已全部选完',
          message: message || '当前待选教材已全部完成选书。'
        },
        rowTip: '已全部选完',
        emptyText: '当前待选教材已全部选完'
      }
    case 'NO_BOOKS':
      return {
        state,
        badgeLabel: '暂无待选教材',
        badgeType: 'info',
        canChoose: false,
        notice: { type: 'info', title: '暂无待选教材', message: message || '当前没有需要选择的教材。' },
        rowTip: '暂无教材',
        emptyText: '当前没有需要选择的教材'
      }
    case 'READ_ONLY_EXPIRED':
      return {
        state,
        badgeLabel: '已截止 · 只读',
        badgeType: 'warning',
        canChoose: false,
        notice: {
          type: 'warning',
          title: '选书已截止，仅供查看',
          message: message || '本批次选书已截止，以下内容仅供查看，不能再选书或改选。'
        },
        rowTip: '已截止 · 只读',
        emptyText: '本批次选书已截止，暂无待选记录'
      }
    default:
      return {
        state: 'UNKNOWN',
        badgeLabel: '仅供查看',
        badgeType: 'info',
        canChoose: false,
        notice: message
          ? { type: 'info', title: '选书状态未知', message }
          : { type: 'warning', title: '选书状态未知', message: '未获取到有效的选书状态，暂不可选书，请刷新页面后重试。' },
        rowTip: '仅供查看',
        emptyText: '暂无待选教材'
      }
  }
}

export function describePendingView({ state = null, message = '', error = null, hasCache = false } = {}) {
  const base = pendingBase(state, typeof message === 'string' ? message.trim() : '')
  const failed = error != null
  const alert = failed ? describeLoadFailure(error, { subject: '待选教材', hasCache }) : null
  const canChoose = !failed && hasCache && base.canChoose
  return {
    state: base.state,
    badgeLabel: base.badgeLabel,
    badgeType: base.badgeType,
    canChoose,
    readOnly: !canChoose,
    stale: failed && hasCache,
    alert,
    notice: failed && !hasCache ? null : base.notice,
    rowTip: base.rowTip,
    emptyText: failed
      ? hasCache
        ? '上次成功加载时暂无待选教材'
        : '待选教材加载失败，请点击重试'
      : base.emptyText
  }
}

export function orderRowPresentation(row) {
  const paid = row?.payStatus === 1
  const received = row?.receiveStatus === 1
  const serverActionable = row?.actionable === true
  if (received) {
    return {
      kind: 'COMPLETED',
      label: '已完成',
      tagType: 'success',
      showActions: false,
      showWaiting: false,
      showCompleted: true,
      readOnly: false,
      serverActionable
    }
  }
  if (paid) {
    return {
      kind: 'AWAITING_RECEIVE',
      label: '等待教务发放',
      tagType: 'warning',
      showActions: false,
      showWaiting: true,
      showCompleted: false,
      readOnly: false,
      serverActionable
    }
  }
  if (serverActionable) {
    return {
      kind: 'ACTIONABLE',
      label: '待缴费',
      tagType: 'danger',
      showActions: true,
      showWaiting: false,
      showCompleted: false,
      readOnly: false,
      serverActionable
    }
  }
  return {
    kind: 'READ_ONLY',
    label: '已过期 · 只读',
    tagType: 'info',
    showActions: false,
    showWaiting: false,
    showCompleted: false,
    readOnly: true,
    serverActionable
  }
}
