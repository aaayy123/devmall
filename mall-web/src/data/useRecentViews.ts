import { defineStore } from 'pinia'
import { http } from '@/api/http'
import { useDemoSession } from '@/stores/demoSession'
import { createRecentViews, type History } from './recentViews'

const endpoint = '/recent-views'
export const useRecentViews = defineStore('recentViews', () => {
  const session = useDemoSession()
  return createRecentViews(() => {
    const account = session.account
    if (!account) return 'guest'
    return account.role === 'customer' ? account.id : undefined
  }, async (action, signal) => {
    switch (action.kind) {
      case 'read': return (await http.get<History>(endpoint, { signal })).data
      case 'clear': return (await http.delete<History>(endpoint, { signal })).data
      case 'preference':
        return (await http.put<History>(endpoint + '/preference', { enabled: action.enabled }, { signal })).data
      default:
        return (await http.request<History>({
          url: endpoint + '/' + encodeURIComponent(action.productId) + '/skus/' + encodeURIComponent(action.skuId),
          method: action.kind === 'record' ? 'PUT' : 'DELETE', signal,
        })).data
    }
  }, () => sessionStorage)
})
