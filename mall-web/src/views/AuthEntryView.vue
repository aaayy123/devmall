<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import StoreIcon from '@/components/storefront/StoreIcon.vue'
import { errorText, isMobileIdentifier, registrationChannels, type RegistrationChannel } from '@/api/http'
import { ElRadioButton, ElRadioGroup } from 'element-plus'
import 'element-plus/es/components/radio-button/style/css'
import 'element-plus/es/components/radio-group/style/css'
import { findProduct, lookupProduct } from '@/data/storefront'
import { useDemoCommerce } from '@/stores/demoCommerce'
import { demoRoleHome, useDemoSession, type DemoAccount } from '@/stores/demoSession'

const props=defineProps<{ mode: 'login' | 'register' }>()
const isRegister=computed(()=>props.mode==='register')
const alternate=computed(()=>isRegister.value?'login':'register')
const entering=ref(false)
const credentials=reactive({ name:'', username:'', email:'', phone:'', password:'', confirm:'' })
const registrationChannel=ref<RegistrationChannel>('email')
const channels=ref<RegistrationChannel[]>([])
const fetchingChannels=ref(false)
const channelError=ref(false)
const channelLabels={ email:'邮箱注册', phone:'手机号注册', username:'用户名注册' } as const
let optionsRequest: AbortController | undefined
async function loadRegistrationChannels() {
  optionsRequest?.abort()
  const request=new AbortController()
  optionsRequest=request
  channels.value=[]
  fetchingChannels.value=true
  channelError.value=false
  try {
    const result=await registrationChannels(request.signal)
    if(request.signal.aborted) return
    const first=result[0]
    if(!first) throw new Error('Missing registration options')
    registrationChannel.value=first
    channels.value=result
  } catch {
    if(!request.signal.aborted) channelError.value=true
  } finally {
    if(!request.signal.aborted) fetchingChannels.value=false
  }
}
onBeforeUnmount(()=>optionsRequest?.abort())
const formError=ref('')
const showSamples=import.meta.env.DEV
watch(isRegister,(open)=>{
  credentials.password=''
  credentials.confirm=''
  formError.value=''
  if(open) void loadRegistrationChannels()
  else optionsRequest?.abort()
},{immediate:true})
watch(registrationChannel,()=>{ formError.value='' })
const fields=computed(()=>[
  ...(isRegister.value?[{id:'name' as const,label:'昵称',type:'text',hint:'请输入昵称',auto:'nickname'}]:[]),
  ...(isRegister.value
    ? registrationChannel.value==='email'
      ? [{id:'email' as const,label:'邮箱',type:'text',inputmode:'email' as const,hint:'如 name@example.com',auto:'email'}]
      : registrationChannel.value==='phone'
        ? [{id:'phone' as const,label:'手机号',type:'tel',inputmode:'tel' as const,hint:'如 13800138000 或 +8613800138000',auto:'tel'}]
        : [{id:'username' as const,label:'用户名',type:'text',hint:'3–64 位字母、数字、点、下划线或短横线',auto:'username'}]
    : [{id:'username' as const,label:'用户名 / 邮箱 / 手机号',type:'text',hint:'请输入登录账号',auto:'username'}]),
  {id:'password' as const,label:'密码',type:'password',hint:'请输入密码',auto:isRegister.value?'new-password':'current-password'},
  ...(isRegister.value?[{id:'confirm' as const,label:'确认密码',type:'password',hint:'请再次输入密码',auto:'new-password'}]:[]),
])
const route=useRoute()
const router=useRouter()
const commerce=useDemoCommerce()
const session=useDemoSession()
const gatedMessage=computed(()=>route.query.action ? '当前操作需要登录，请使用有对应权限的账号。' : '')
async function continueAfterLogin(account: DemoAccount) {
  if (account.role==='customer' && route.query.action === 'add-cart') {
    const id=route.query.product
    const sku=typeof route.query.sku==='string'?route.query.sku:undefined
    let product=findProduct(id)
    if (typeof id==='string' && (!product || (sku && product.skuId!==sku))) {
      try{ product=await lookupProduct(id,sku) }catch(e:unknown){ commerce.error=errorText(e); product=undefined }
    }
    if (product) await commerce.addToCart(product)
    await router.replace({name:'cart'})
    return
  }
  const path=route.query.redirect
  if (typeof path==='string' && /^\/(?!\/)/.test(path) && !path.includes('\\')) {
    const next=router.resolve(path)
    if (typeof next.name==='string' && next.meta.role===account.role) {
      await router.replace({name:next.name, params:next.params, query:next.query, hash:next.hash})
      return
    }
  }
  await router.replace({name:demoRoleHome[account.role]})
}
async function submit() {
  if(entering.value || (isRegister.value && !channels.value.includes(registrationChannel.value))) return
  formError.value=''
  if(isRegister.value) {
    const value=credentials[registrationChannel.value].normalize('NFKC').trim()
    const valid=registrationChannel.value==='email'
      ? /^[a-z0-9_+%-]+(?:\.[a-z0-9_+%-]+)*@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)*\.(?:[a-z]{2,63}|xn--[a-z0-9-]{2,59})$/i.test(value)
        && value.indexOf('@') <= 64 && value.length <= 254
      : registrationChannel.value==='phone'
        ? isMobileIdentifier(value)
        : /^[a-z0-9][a-z0-9_.-]{2,63}$/i.test(value) && !isMobileIdentifier(value)
    if(!valid) {
      formError.value=registrationChannel.value==='email'?'请输入有效的邮箱。'
        : registrationChannel.value==='phone'?'请输入有效的中国大陆手机号。'
        : '请输入 3–64 位有效用户名，不要使用手机号。'
      return
    }
    if(credentials.confirm!==credentials.password) {
      formError.value='两次密码不一致。'
      return
    }
  }
  entering.value=true
  try {
    if(isRegister.value) {
      const identifier=credentials[registrationChannel.value].normalize('NFKC').trim()
      await session.registerCustomer(credentials.name, registrationChannel.value, identifier, credentials.password)
      credentials.username=identifier
      credentials.email=''
      credentials.phone=''
      await router.replace({name:'login', query:{...route.query, registered:'1'}})
    } else {
      const account=await session.signIn(credentials.username, credentials.password)
      if(account) await continueAfterLogin(account)
    }
  } catch(e: unknown) { formError.value=errorText(e) }
  finally { credentials.password=''; credentials.confirm=''; entering.value=false }
}
</script>

<template>
  <main class="auth-screen">
    <RouterLink :to="{ name: 'home' }" class="auth-home">
      <StoreIcon name="bag" />
      返回商城
    </RouterLink>

    <div class="auth-frame">
      <header class="auth-brand">
        <span class="auth-logo"><StoreIcon name="bag" /></span>
        <strong>DevMall</strong>
        <p>发现日常好物，逛你喜欢的店铺</p>
      </header>

      <section class="auth-card" aria-labelledby="auth-title">
        <header class="auth-card-heading">
          <h1 id="auth-title">{{ isRegister ? '创建账号' : '欢迎回来' }}</h1>
          <p>
            {{ isRegister ? '注册 DevMall，开始你的购物体验' : '登录 DevMall，继续你的购物体验' }}
          </p>
        </header>

        <p v-if="gatedMessage" class="auth-context">{{ gatedMessage }}</p>
        <p v-if="!isRegister && route.query.registered === '1'" class="auth-context" role="status">
          已受理注册，请用刚填写的账号登录。
        </p>

        <p v-if="route.query.passwordChanged==='1'" class="auth-context" role="status">密码已更新，请重新登录。</p>
        <p v-if="isRegister && fetchingChannels" class="auth-context" role="status">正在读取注册方式…</p>
        <div v-if="isRegister && channelError" class="auth-context" role="alert">
          注册方式暂时不可用。<button class="auth-option-retry" type="button" @click="loadRegistrationChannels">重试</button>
        </div>
        <ElRadioGroup v-if="isRegister && channels.length > 1" v-model="registrationChannel" aria-label="注册方式"
          class="auth-methods" :disabled="entering">
          <ElRadioButton v-for="channel in channels" :key="channel" :value="channel">{{ channelLabels[channel] }}</ElRadioButton>
        </ElRadioGroup>
        <form v-if="!isRegister || channels.length" @submit.prevent="submit">
          <fieldset class="auth-fields" :disabled="entering" aria-describedby="auth-demo-note">
            <legend class="sr-only">账号信息</legend>
            <div v-for="field in fields" :key="field.id" class="auth-field">
              <label :for="`auth-${field.id}`">{{ field.label }}</label>
              <div class="auth-input">
                <svg
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.6"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  aria-hidden="true"
                >
                  <path
                    v-if="field.id === 'name'"
                    d="M15 8a3 3 0 1 1-6 0 3 3 0 0 1 6 0z M5 20v-1a7 7 0 0 1 14 0v1"
                  />
                  <path v-else-if="field.id === 'username' || field.id === 'email' || field.id === 'phone'" d="M4 6h16v12H4z M4 7l8 6 8-6" />
                  <path v-else d="M6 10h12v10H6z M9 10V7a3 3 0 0 1 6 0v3 M12 14v2" />
                </svg>
                <input
                  :id="`auth-${field.id}`"
                  v-model="credentials[field.id]"
                  :type="field.type"
                  required
                  :maxlength="field.id === 'name' ? 30 : field.id === 'phone' ? 32 : 254"
                  :inputmode="field.inputmode"
                  :placeholder="field.hint"
                  :autocomplete="field.auto"
                />
              </div>
            </div>
          </fieldset>

          <p id="auth-demo-note" class="auth-note">
            {{
              isRegister
                ? (registrationChannel === 'username'
                    ? '当前仅开放用户名注册。注册默认为顾客；密码至少 12 位，须包含字母与数字。'
                    : '注册默认为顾客。邮箱或手机号仅作登录账号，本页不发送验证码。密码至少 12 位，须包含字母与数字。')
                : '登录后按账号角色进入相应平台。'
            }}
          </p>
          <p v-if="formError" class="auth-error" role="alert">{{ formError }}</p>
          <button type="submit" class="auth-primary" :disabled="entering">
            {{ isRegister ? '注册顾客' : '登录' }}
          </button>
        </form>

        <details v-if="showSamples && !isRegister" class="auth-accounts">
          <summary>本地开发账号</summary>
          <p>顾客 <code>dev-buyer</code> · 运营 <code>dev-operator</code> · 客服 <code>dev-support</code> · 管理员 <code>dev-admin</code></p>
          <p>各账号使用数据库文档中的开发口令。</p>
        </details>
      </section>

      <footer class="auth-footer">
        <p>
          {{ isRegister ? '已有账号？' : '还没有账号？' }}
          <RouterLink :to="{ name: alternate, query: route.query }">
            {{ isRegister ? '返回登录' : '立即注册' }}
          </RouterLink>
        </p>
        <small>DevMall · 桌面商城</small>
      </footer>
    </div>
  </main>
</template>

<style scoped lang="less">
.auth-screen {
  --auth-ink: #162923;
  --auth-muted: #48625b;
  --auth-accent: #0f766e;
  --auth-accent-hover: #115e59;
  --auth-line: #d7e8e2;
  position: relative;
  display: grid;
  min-height: 100dvh;
  place-items: center;
  padding: 62px 20px 32px;
  background:
    linear-gradient(#0f766e0e 1px, transparent 1px) center / 64px 64px,
    linear-gradient(90deg, #0f766e0e 1px, transparent 1px) center / 64px 64px,
    radial-gradient(ellipse at 93% 4%, #b4f2e880, transparent 42%),
    radial-gradient(ellipse at 6% 96%, #a1e9d87a, transparent 44%),
    linear-gradient(135deg, #f5faf8, #f5f9fc);
  color: var(--auth-ink);
}

.auth-home {
  position: absolute;
  top: 23px;
  left: clamp(18px, 4vw, 56px);
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 7px 10px;
  border: 1px solid var(--auth-line);
  border-radius: 8px;
  background: #ffffffa8;
  color: var(--auth-muted);
  font-size: 14px;
  font-weight: 650;

  &:hover {
    color: var(--auth-accent);
    background: #fff;
  }
}

.auth-home svg {
  width: 17px;
  height: 17px;
}
.auth-frame {
  width: min(100%, 448px);
}
.auth-brand {
  margin-bottom: 25px;
  text-align: center;
}
.auth-logo {
  display: inline-grid;
  width: 62px;
  height: 62px;
  margin-bottom: 12px;
  place-items: center;
  border-radius: 17px;
  background: linear-gradient(135deg, #0f766e, #0d9488);
  color: #fff;
  box-shadow: 0 9px 22px #0f766e39;
}
.auth-logo svg {
  width: 33px;
  height: 33px;
}
.auth-brand strong {
  display: block;
  color: var(--auth-accent);
  font-size: 31px;
  font-weight: 800;
  letter-spacing: -0.045em;
  line-height: 1.15;
}
.auth-brand p,
.auth-card-heading p {
  margin: 8px 0 0;
  color: var(--auth-muted);
  font-size: 14px;
}

.auth-card {
  padding: clamp(20px, 4vw, 31px);
  border: 1px solid #ffffffdf;
  border-radius: 17px;
  background: #ffffffdf;
  box-shadow:
    0 0 0 1px #0f766e0e,
    0 20px 48px #1b5b4b18;
  backdrop-filter: blur(14px);
}
.auth-card-heading {
  margin-bottom: 21px;
  text-align: center;
}
.auth-card-heading h1 {
  margin: 0;
  font-size: 24px;
  font-weight: 780;
  letter-spacing: -0.024em;
}
.auth-context {
  margin: -5px 0 16px;
  padding: 8px 10px;
  border: 1px solid var(--auth-line);
  border-radius: 8px;
  background: #edf8f5;
  color: var(--auth-accent-hover);
  font-size: 13px;
  line-height: 1.55;
}
.auth-option-retry { margin-left: 0.5rem; text-decoration: underline; color: inherit; }
.auth-methods {
  display: flex;
  margin-bottom: 16px;
  --el-color-primary: var(--auth-accent);
}
.auth-methods :deep(.el-radio-button) { flex: 1; }
.auth-methods :deep(.el-radio-button__inner) { width: 100%; }
.auth-fields {
  display: grid;
  gap: 13px;
  min-width: 0;
  margin: 0;
  padding: 0;
  border: 0;
}
.auth-field label {
  display: block;
  margin-bottom: 6px;
  color: var(--auth-ink);
  font-size: 14px;
  font-weight: 670;
}
.auth-input {
  position: relative;
}
.auth-input svg {
  position: absolute;
  top: 12px;
  left: 12px;
  width: 18px;
  height: 18px;
  color: #52736a;
}
.auth-input input {
  width: 100%;
  height: 42px;
  padding: 0 12px 0 39px;
  border: 1px solid var(--auth-line);
  border-radius: 8px;
  background: #f7fbfa;
  color: var(--auth-muted);
  font: inherit;
  font-size: 14px;
  opacity: 1;
}
.auth-input input::placeholder {
  color: #58736b;
}
.auth-note {
  margin: 13px 0 15px;
  color: var(--auth-muted);
  font-size: 12px;
  line-height: 1.5;
}
.auth-primary {
  width: 100%;
  min-height: 42px;
  padding: 7px 10px;
  border-radius: 8px;
  background: var(--auth-accent);
  color: #fff;
  font-size: 14px;
  font-weight: 700;
}
.auth-primary:hover {
  background: var(--auth-accent-hover);
}
.auth-primary:disabled {
  cursor: default;
  opacity: 0.68;
}
.auth-screen :is(a, button):focus-visible {
  outline-color: var(--auth-accent);
}

.auth-footer {
  margin-top: 21px;
  color: var(--auth-muted);
  text-align: center;
}
.auth-footer p {
  margin: 0 0 13px;
  font-size: 14px;
}
.auth-footer a {
  color: var(--auth-accent);
  font-weight: 690;
}
.auth-footer a:hover {
  text-decoration: underline;
}
.auth-footer small {
  color: var(--auth-muted);
  font-size: 12px;
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
}
.auth-error {
  margin: 0 0 12px;
  color: #b4232a;
  font-size: 13px;
}
.auth-accounts {
  margin-top: 12px;
  padding: 8px 10px;
  border: 1px solid var(--auth-line);
  border-radius: 8px;
  color: var(--auth-muted);
  font-size: 13px;
  overflow-wrap: anywhere;
}
.auth-accounts summary {
  color: var(--auth-accent);
  font-weight: 650;
  cursor: pointer;
}
.auth-accounts ul {
  display: grid;
  gap: 4px;
  margin: 8px 0 0;
  padding-left: 17px;
}
.auth-accounts p {
  margin: 7px 0 0;
}
.auth-quick {
  width: 100%;
  min-height: 38px;
  margin-top: 10px;
  border: 1px solid var(--auth-line);
  border-radius: 8px;
  background: #fff;
  color: var(--auth-accent);
  font-size: 14px;
  font-weight: 650;
}
.auth-quick:hover {
  background: #edf8f5;
}
.auth-input input:focus-visible {
  outline-color: var(--auth-accent);
}
</style>
