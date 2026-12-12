export const guideTopics = {
  RETURN: '退换与售后',
  SHIPPING: '发货与配送',
  INVOICE: '发票服务',
  PAYMENT: '支付方式',
  ARRIVAL: '到货提醒',
  REVIEW: '商品评价',
}
export const feedbackReasons: Record<string, string> = {
  MISMATCH: '答非所问',
  OUTDATED: '信息过时',
  NO_SOURCE: '缺少依据',
  OTHER: '其他',
}
export type Topic = keyof typeof guideTopics
export type Action = 'DRAFT' | 'PUBLISH' | 'WITHDRAW'
export interface Citation {
  topic: Topic
  version: number
  title: string
  updatedAt: number
  documentId: string
}
export interface Guide extends Citation { body: string }
export interface Revision {
  version: number
  title: string
  body: string
  action: Action
  updatedAt: number
  actorId: string
}
export interface Editor { topic: Topic, history: Revision[], published: Guide | null }
export interface Feedback { rating: number, reason: string | null, total: number }

export function feedbackSummary(rows: Feedback[]) {
  const helpful = rows.filter(row => row.rating === 1).reduce((sum, row) => sum + row.total, 0)
  const negative = rows.filter(row => row.rating === 2)
  const unresolved = negative.reduce((sum, row) => sum + row.total, 0)
  const total = helpful + unresolved
  const reasons = negative.map(row => ({
    label: feedbackReasons[row.reason ?? ''] ?? '未选择原因',
    count: row.total,
  })).sort((a, b) => b.count - a.count)
  return { total, helpful, unresolved, reasons, percent: total ? Math.round(helpful * 100 / total) : null }
}
