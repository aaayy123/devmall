export const PICKING_LIMIT = 20

export interface PickingLine {
  skuId: string
  name: string
  spec: string
  quantity: number
}
export interface PickingPreview {
  checkedAt: number
  duplicates: number
  totalQuantity: number
  summary: (PickingLine & { orderCount: number })[]
  packs: { orderId: string; items: PickingLine[]; quantity: number }[]
  excluded: { orderId: string; reason: 'UNAVAILABLE' | 'STATUS_CHANGED' | 'INVALID_ITEMS' }[]
}

export function pickableIds(orders: readonly { id: string; status: number }[]) {
  return [...new Set(orders.filter(order => order.status === 20).map(order => order.id))]
}

export function fillPickingSelection(selected: string[], eligible: string[]) {
  const allowed = new Set(eligible)
  return [...new Set([...selected.filter(id => allowed.has(id)), ...eligible])].slice(0, PICKING_LIMIT)
}

// Do not export changed contents without a fresh confirmation, even if the grand total is unchanged.
export function canExportPicking(before: PickingPreview, latest: PickingPreview) {
  return !before.excluded.length && !latest.excluded.length && latest.packs.length > 0 &&
    latest.totalQuantity === before.totalQuantity && latest.duplicates === before.duplicates &&
    JSON.stringify(latest.packs) === JSON.stringify(before.packs) &&
    JSON.stringify(latest.summary) === JSON.stringify(before.summary)
}

export function checkedTime(timestamp: number) {
  return new Date(timestamp).toLocaleString('zh-CN', { hour12: false })
}

function lineLabel(line: PickingLine) {
  // Keep snapshot text on one line, including when pasting the list into a spreadsheet.
  const label = [line.name, line.spec].map(value => value.replace(/\s+/gu, ' ').trim()).join(' · ')
  return `□ SKU ${line.skuId}  ${label}  × ${line.quantity}`
}

export function pickingSections(preview: PickingPreview) {
  return [
    [`自营拣货单  ${checkedTime(preview.checkedAt)} 核对`,
      `${preview.packs.length} 笔订单 · ${preview.summary.length} 个规格 · ${preview.totalQuantity} 件`,
      '仅供拣货和分装，发货前请核对最新订单状态。'],
    ['按规格汇总', ...preview.summary.map(row => `${lineLabel(row)}  （${row.orderCount} 单）`)],
    ['按单分装'],
    ...preview.packs.map(pack => [
      `订单 ${pack.orderId}  共 ${pack.quantity} 件`,
      ...pack.items.map(lineLabel),
    ]),
  ]
}

export function pickingText(preview: PickingPreview) {
  return pickingSections(preview).map(section => section.join('\n')).join('\n\n')
}
