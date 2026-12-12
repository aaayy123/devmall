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
export type RegistrationChannel = 'email' | 'phone'
interface Access { accessToken: string; account: AccountResponse }
type SessionRequest = InternalAxiosRequestConfig & { sessionGeneration?: number; retried?: boolean }
export const http = axios.create({ baseURL: '/api/v1', timeout: 12_000, withCredentials: true })
const sessionHttp = axios.create({
  baseURL: '/api/v1', timeout: 12_000, withCredentials: true, headers: { 'X-DevMall-Session': '1' },
})
let bearer = ''
let accountId: string | undefined
let sessionGeneration = 0
let listener: (account: AccountResponse | null) => void = () => {}
let pending: { generation: number; result: Promise<AccountResponse | null> } | undefined
export function watchAccount(handler: typeof listener) { listener = handler }
function apply(value: Access | null, newSession = false) {
  const nextId = value?.account.id
  if (newSession || accountId !== nextId) sessionGeneration++
  accountId = nextId
  bearer = value?.accessToken ?? ''
  listener(value?.account ?? null)
  return value?.account ?? null
}
function serializeSession<T>(work: () => Promise<T>): Promise<T> {
  return navigator.locks ? navigator.locks.request('devmall:session', work) : work()
}
export function refreshSession() {
  const generation = sessionGeneration
  if (pending?.generation === generation) return pending.result
  const result = serializeSession(async () => {
    if (generation !== sessionGeneration) return null
    try {
      const { data } = await sessionHttp.post<Access>('/auth/refresh')
      return generation === sessionGeneration ? apply(data) : null
    } catch (err: unknown) {
      if (generation !== sessionGeneration) return null
      if (axios.isAxiosError(err) && err.response?.status === 401) return apply(null)
      throw err
    }
  }).finally(() => { if (pending?.result === result) pending = undefined })
  pending = { generation, result }
  return result
}
export async function login(identifier: string, password: string) {
  const normalized = identifier.normalize('NFKC').trim()
  const field = normalized.includes('@') ? 'email' : /^(?:\+86)?1[3-9]\d{9}$/.test(normalized) ? 'phone' : 'username'
  return serializeSession(async () => {
    const { data } = await sessionHttp.post<Access>('/auth/login', { [field]: normalized, password })
    return apply(data, true)
  })
}
export async function register(nickname: string, channel: RegistrationChannel, identifier: string, password: string) {
  await sessionHttp.post('/auth/register', { nickname, [channel]: identifier, password })
}
export function resetSession() { apply(null, true) }
export async function logout() {
  await serializeSession(async () => {
    await sessionHttp.post('/auth/logout')
    resetSession()
  })
}

http.interceptors.request.use((config: SessionRequest) => {
  if (bearer) {
    config.sessionGeneration = sessionGeneration
    config.headers.set('Authorization', 'Bearer ' + bearer)
  }
  return config
}, undefined, { synchronous: true })
http.interceptors.response.use((response) => response, async (err: unknown) => {
  if (!axios.isAxiosError(err) || err.response?.status !== 401 || !bearer || !err.config) throw err
  const config = err.config as SessionRequest
  if (config.retried || config.sessionGeneration !== sessionGeneration) throw err
  config.retried = true
  const previous = config.headers.get('Authorization')
  if (previous === 'Bearer ' + bearer && !(await refreshSession())) throw err
  if (!bearer || config.sessionGeneration !== sessionGeneration) throw err
  return http(config)
})

const messages: Record<string, string> = {
  AUTH_REQUIRED: '登录已失效，请重新登录。',
  INVALID_CREDENTIALS: '账号或密码不正确。',
  INVALID_REGISTER_IDENTIFIER: '请填写有效的邮箱或中国大陆手机号。',
  INVALID_NICKNAME: '请输入 2–30 个字符的昵称。',
  INVALID_PASSWORD: '密码至少 12 位，包含字母和数字，且最多 72 个 UTF-8 字节。',
  INVALID_ROLE: '该角色不能通过用户管理分配。',
  PROTECTED_ROLE: '超级管理员的角色不能在此修改。',
  SELF_MODIFICATION: '不能修改自己的角色或封禁自己。',
  INVALID_INPUT: '请检查填写内容和数量。',
  INVALID_GUIDE: '请检查说明标题和正文，不能仅包含空格。',
  GUIDE_CHANGED: '说明已有更新，请重新载入并核对当前版本。',
  CHAT_ALREADY_ANSWERED: '最新消息已有客服回复，请刷新会话。',
  ORDER_REVIEW_INELIGIBLE: '完成收货后才能评价该订单中的规格。',
  ORDER_REVIEW_EXISTS: '该订单规格已有评价，请刷新查看。',
  ORDER_REVIEW_DECIDED: '该评价已审核，请刷新确认处理结果。',
  INVALID_REVIEW: '请填写 1 到 5 星评分和有效评价内容。',
  INVALID_ID: '请输入有效编号。',
  INVALID_REQUEST_META: '请求已过期或无效，请重试。',
  INVALID_DRAFT_CATEGORY: '请选择仍启用的二级分类。',
  INVALID_DRAFT_CLASSIFICATION: '分类或品牌已不可用，请刷新选项后重试。',
  DRAFT_REQUEST_CONFLICT: '本次提交和已接收的请求冲突，请先刷新商品列表确认。',
  INITIAL_STOCK_CONFLICT: '该规格已有初始库存，或本次请求和先前的提交冲突。请刷新并确认。',
  DRAFT_STOCK_REQUIRED: '请先为每个规格设置初始库存，再发布商品。',
  STOCK_RESTOCK_CONFLICT: '该补货请求已处理或与先前提交冲突，请刷新核对流水。',
  STOCK_NOT_INITIALIZED: '这个规格尚无库存记录，请核对商品库存。',
  STOCK_CAPACITY_LIMIT: '本次操作会超过库存上限，请减少数量。',
  STOCK_ADJUSTMENT_STALE: '可售量已变化，请核对刷新后的库存再提交盘点。',
  STOCK_AVAILABLE_LIMIT: '扣减数量超过当前可售量。',
  STOCK_ADJUSTMENT_CONFLICT: '本次盘点请求与原请求不一致，请核对流水。',
  INVALID_DRAFT_SKUS: '草稿规格或价格无效，请刷新并检查。',
  DRAFT_SKUS_CHANGED: '规格已变化，请刷新后重新确认。',
  CATALOG_EDIT_CONFLICT: '商品在其他地方已更新，请重新加载后再编辑。',
  CATALOG_SKU_LIMIT: '每个商品最多 30 个规格，请减少新增规格。',
  CATALOG_DUPLICATE_SPEC: '规格名称已存在，请改用其他名称。',
  CATALOG_SPEC_LOCKED: '已发布的规格名称无法修改。',
  INVALID_CATALOG_CATEGORY: '请选择启用的二级分类。',
  INVALID_CATALOG_BRAND: '请选择有效品牌，或清空品牌。',
  TAXONOMY_INVALID_PARENT: '请选择启用的一级分类。',
  TAXONOMY_CHANGED: '该记录已被更新，请返回列表重新打开。',
  TAXONOMY_DUPLICATE_NAME: '这个名称已存在，请查找原记录或换一个名称。',
  TAXONOMY_ROOT_READ_ONLY: '此处仅可编辑二级分类。',
  DUPLICATE_SKU: '同一个规格只能提交一次。',
  PRODUCT_NOT_DRAFT: '该商品不是待发布的草稿，请刷新。',
  PUBLISH_REQUEST_CONFLICT: '商品已由其他请求处理，请刷新后核对商品状态。',
  INVALID_PAGE: '分页或筛选参数无效。',
  CART_CHANGED: '购物车已有变化，请刷新购物车再确认。若上次提交超时，请先查看我的订单。',
  ORDER_EXPIRED: '订单已超时，请查看订单状态。',
  PAYMENT_SIMULATED_FAILURE: '本次模拟支付失败，未扣款。可在有效期内重试。',
  FORBIDDEN: '当前账号没有此操作权限。',
  NOT_FOUND: '记录不存在或已不可访问。',
  METHOD_NOT_ALLOWED: '当前接口不支持此操作，请刷新页面。',
  NOT_ACCEPTABLE: '无法按请求的格式返回结果，请刷新页面。',
  BODY_TOO_LARGE: '提交内容过大，请减少内容后重试。',
  UNSUPPORTED_MEDIA_TYPE: '提交格式不受支持，请检查后重试。',
  RATE_LIMITED: '操作太频繁，请稍后再试。',
  ASSISTANT_QUOTA: '今日购物助手次数已用完，北京时间早上 8 点恢复。',
  ASSISTANT_CONFLICT: '问题内容已变化，请刷新查看上次回答。',
  ASSISTANT_BUDGET: '请选择一条商品答复并填写有效预算，最多两位小数。',
  ASSISTANT_CHANGED: '对话已有更新，请刷新页面核对后再清空。',
  ASSISTANT_REMOVED: '这条问答已被清空，请重新提问。',
  INSUFFICIENT_STOCK: '库存不足，请调整数量再试。',
  PRODUCT_UNAVAILABLE: '商品已下架或暂不可售。',
  ORDER_NOT_PAYABLE: '订单已过期或不在待支付状态。',
  ORDER_NOT_CANCELLABLE: '订单当前不能取消。',
  ORDER_STATE_CHANGED: '订单状态已变化，请刷新重试。',
  SHIPMENT_CONFLICT: '订单已有发货记录，请刷新后查看物流信息。',
  AFTER_SALE_REQUEST_CONFLICT: '提交内容与原申请不一致，请刷新核对申请。',
  AFTER_SALE_ORDER_INELIGIBLE: '该订单当前无法申请售后。',
  AFTER_SALE_ALREADY_ACTIVE: '该订单已有待审核或已受理的申请，请查看处理记录。',
  AFTER_SALE_STATE_CHANGED: '申请状态已变化，请查看最新处理记录。',
  SINGLE_SHOP_REQUIRED: '请按店铺分别下单。',
  QUANTITY_LIMIT: '该商品最多可加入 99 件。',
  ADDRESS_LIMIT: '最多可保存 30 个地址。',
  PAYMENT_DISABLED: '当前环境未启用开发沙箱支付。',
  TRY_AGAIN: '服务暂不可用。请稍后重试或刷新确认结果。',
  INTERNAL_ERROR: '服务处理出现异常，请先刷新确认操作结果。',
}
export function errorText(err: unknown) {
  if (axios.isAxiosError(err)) {
    const code: unknown = err.response?.data?.code
    if (typeof code === 'string' && messages[code]) return messages[code]
    if (!err.response) return '商城服务暂未连接，请检查服务是否已启动。'
  }
  return '操作未完成，请刷新后重试。'
}
