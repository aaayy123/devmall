import axios, { type InternalAxiosRequestConfig } from 'axios'

export interface AccountResponse {
  id: string
  username: string | null
  maskedEmail?: string | null
  maskedPhone?: string | null
  name: string
  role: 'CUSTOMER' | 'MERCHANT' | 'SUPER_ADMIN' | 'OPERATOR' | 'SUPPORT'
  registeredAt: number
  shopId?: string
  status: number
}
export type RegistrationChannel = 'email' | 'phone' | 'username'
export function isMobileIdentifier(value: string) { return /^(?:\+86)?1[3-9]\d{9}$/.test(value) }
interface Access { accessToken: string; account: AccountResponse }
export const http = axios.create({ baseURL: '/api/v1', timeout: 12_000, withCredentials: true })
const sessionHttp = axios.create({
  baseURL: '/api/v1', timeout: 12_000, withCredentials: true, headers: { 'X-DevMall-Session': '1' },
})
let bearer = ''
let listener: (account: AccountResponse | null) => void = () => {}
let pending: Promise<AccountResponse | null> | undefined
export function watchAccount(handler: typeof listener) { listener = handler }
function apply(value: Access | null) {
  bearer = value?.accessToken ?? ''
  listener(value?.account ?? null)
  return value?.account ?? null
}
function serializeSession<T>(work: () => Promise<T>): Promise<T> {
  return navigator.locks ? navigator.locks.request('devmall:session', work) : work()
}
export function refreshSession() {
  if (!pending) {
    pending = serializeSession(() => sessionHttp.post<Access>('/auth/refresh')).then(({data}) => apply(data)).catch((err) => {
      if (axios.isAxiosError(err) && err.response?.status === 401) return apply(null)
      throw err
    }).finally(() => { pending = undefined })
  }
  return pending
}
export async function login(identifier: string, password: string) {
  const normalized = identifier.normalize('NFKC').trim()
  const field = normalized.includes('@') ? 'email' : isMobileIdentifier(normalized) ? 'phone' : 'username'
  return apply((await sessionHttp.post<Access>('/auth/login', { [field]: normalized, password })).data)
}
export async function registrationChannels(signal: AbortSignal): Promise<RegistrationChannel[]> {
  const { data } = await sessionHttp.get<{ channels?: unknown }>('/auth/registration-options', { signal })
  if (!Array.isArray(data?.channels) || data.channels.length === 0 ||
      !data.channels.every((value): value is RegistrationChannel =>
        value === 'email' || value === 'phone' || value === 'username')) {
    throw new Error('Invalid registration options')
  }
  return [...new Set<RegistrationChannel>(data.channels)]
}
export async function register(nickname: string, channel: RegistrationChannel, identifier: string, password: string) {
  await sessionHttp.post('/auth/register', { nickname, [channel]: identifier, password })
}
export function resetSession() { apply(null) }
export async function logout() {
  await serializeSession(() => sessionHttp.post('/auth/logout'))
  apply(null)
}

http.interceptors.request.use((config) => {
  if (bearer) config.headers.set('Authorization', 'Bearer ' + bearer)
  return config
})
http.interceptors.response.use((response) => response, async (err: unknown) => {
  if (!axios.isAxiosError(err) || err.response?.status !== 401 || !bearer || !err.config) throw err
  const config = err.config as InternalAxiosRequestConfig & { retried?: boolean }
  if (config.retried) throw err
  config.retried = true
  const previous = config.headers.get('Authorization')
  if (previous === 'Bearer ' + bearer && !(await refreshSession())) throw err
  return http(config)
})

const messages: Record<string, string> = {
  AUTH_REQUIRED: '登录已失效，请重新登录。',
  INVALID_CREDENTIALS: '账号或密码不正确。',
  INVALID_REGISTER_IDENTIFIER: '请检查当前注册方式和账号格式。',
  CONTACT_REGISTRATION_DISABLED: '当前环境尚未开放邮箱或手机号注册，请使用用户名。',
  INVALID_NICKNAME: '请输入 2–30 个字符的昵称。',
  INVALID_PASSWORD: '密码至少 12 位，包含字母和数字，且最多 72 个 UTF-8 字节。',
  INVALID_ROLE: '该角色不能通过用户管理分配。',
  PROTECTED_ROLE: '超级管理员的角色不能在此修改。',
  SELF_MODIFICATION: '不能修改自己的角色或封禁自己。',
  INVALID_INPUT: '请检查填写内容和数量。',
  INVALID_REQUEST_META: '请求已过期或无效，请重试。',
  INVALID_PAGE: '分页或筛选参数无效。',
  CART_CHANGED: '购物车已有变化，请刷新购物车再确认。若上次提交超时，请先查看我的订单。',
  ORDER_EXPIRED: '订单已超时，请查看订单状态。',
  PAYMENT_SIMULATED_FAILURE: '本次模拟支付失败，未扣款。可在有效期内重试。',
  FORBIDDEN: '当前账号没有此操作权限。',
  NOT_FOUND: '记录不存在或已不可访问。',
  RATE_LIMITED: '操作太频繁，请稍后再试。',
  INSUFFICIENT_STOCK: '库存不足，请调整数量再试。',
  PRODUCT_UNAVAILABLE: '商品已下架或暂不可售。',
  ORDER_NOT_PAYABLE: '订单已过期或不在待支付状态。',
  ORDER_NOT_CANCELLABLE: '订单当前不能取消。',
  ORDER_STATE_CHANGED: '订单状态已变化，请刷新重试。',
  SINGLE_SHOP_REQUIRED: '请按店铺分别下单。',
  QUANTITY_LIMIT: '该商品最多可加入 99 件。',
  ADDRESS_LIMIT: '最多可保存 30 个地址。',
  PAYMENT_DISABLED: '当前环境未启用开发沙箱支付。',
  TRY_AGAIN: '服务暂不可用。请稍后重试或刷新确认结果。',
}
export function errorText(err: unknown) {
  if (axios.isAxiosError(err)) {
    const code: unknown = err.response?.data?.code
    if (typeof code === 'string' && messages[code]) return messages[code]
    if (!err.response) return '商城服务暂未连接，请检查服务是否已启动。'
  }
  return '操作未完成，请刷新后重试。'
}
