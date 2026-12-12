export interface LowStockItem {
  productId: string
  name: string
  skuId: string
  spec: string
  availableQty: number
  reservedQty: number
  waitingCount: number
}

export function restockEstimate(item: LowStockItem, target: number, releasePercent: number) {
  // A SKU can hold up to 9 quadrillion units. Round down per SKU before adding released units.
  const released = Number(BigInt(item.reservedQty) * BigInt(releasePercent) / 100n)
  const currentGap = Math.max(0, target - item.availableQty)
  return {
    released,
    quantity: Math.max(0, currentGap - released),
    minimum: Math.max(0, currentGap - item.reservedQty),
    maximum: currentGap,
  }
}
