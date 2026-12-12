export const reviewStatuses = {
  PENDING: '待审核',
  APPROVED: '审核通过',
  REJECTED: '未通过',
} as const

export type ReviewStatus = keyof typeof reviewStatuses

export interface PublishedReview {
  id: string
  skuId: string
  spec: string
  rating: number
  content: string
  createdAt: number
}

export interface OrderReview extends PublishedReview {
  orderId: string
  productId: string
  name: string
  status: ReviewStatus
  note: string | null
  reviewedAt: number | null
}

export interface ReviewPage<T> {
  items: T[]
  nextCursor: string | null
}

export interface PublicReviews extends ReviewPage<PublishedReview> {
  total: number
  average: number
  counts: number[]
}

export const reviewDate = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium' })
