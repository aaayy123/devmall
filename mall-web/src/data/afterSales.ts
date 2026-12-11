export const afterSaleReasons = {
  QUALITY: '商品质量',
  DELIVERY: '物流、少件或错发',
  OTHER: '其他',
} as const

export const afterSaleStatuses = {
  PENDING: '待审核',
  APPROVED: '审核通过',
  REJECTED: '未通过',
  WITHDRAWN: '已撤回',
  COMPLETED: '处理完成',
} as const

export type AfterSaleReason = keyof typeof afterSaleReasons
export type AfterSaleStatus = keyof typeof afterSaleStatuses

export interface AfterSaleItem {
  id: string
  orderId: string
  reason: AfterSaleReason
  description: string
  status: AfterSaleStatus
  reviewNote: string | null
  completionNote: string | null
  createdAt: number
  updatedAt: number
}

export interface AfterSaleDetail {
  item: AfterSaleItem
  timeline: { status: AfterSaleStatus; time: number }[]
}

export interface AfterSalePage {
  items: AfterSaleItem[]
  nextCursor: string | null
}

export function afterSaleEligible(orderStatus: number) {
  return [20, 30, 50].includes(orderStatus)
}
