export interface ArrivalState {
  subscribed: boolean
  available: boolean
}

export interface WaitingSubscription {
  id: string
  productId: string
  skuId: string
  name: string
  spec: string
}

export interface WaitingPage {
  items: WaitingSubscription[]
  nextCursor: string | null
}

export function arrivalPath(product: string, sku: string) {
  return '/products/' + encodeURIComponent(product) + '/skus/' + encodeURIComponent(sku) + '/arrival'
}
