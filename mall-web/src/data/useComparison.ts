import { defineStore } from 'pinia'
import { useDemoSession } from '@/stores/demoSession'
import { createComparison } from './comparison'

export const useComparison = defineStore('comparison', () => {
  const session = useDemoSession()
  return createComparison(() => session.account?.id)
})
