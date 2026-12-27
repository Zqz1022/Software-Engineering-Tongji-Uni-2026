export const channelNames = { ALIPAY: '支付宝', WECHAT_PAY: '微信支付' }
export const paymentStates = { PENDING: '待支付', SUCCEEDED: '已支付', CLOSED: '已关闭' }
export const grantStates = { NOT_GRANTED: '未发放', GRANTED: '已发放' }

export function amount(fen: number) {
  const digits = String(fen).padStart(3, '0')
  return '¥' + digits.slice(0, -2) + '.' + digits.slice(-2)
}

const beijing = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  dateStyle: 'medium',
  timeStyle: 'medium',
  hour12: false,
})

export function beijingTime(value: string) {
  return beijing.format(new Date(value))
}
