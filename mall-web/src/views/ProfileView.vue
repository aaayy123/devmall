<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import dayjs from 'dayjs'
import { useRouter } from 'vue-router'
import {
  ElAlert, ElButton, ElDescriptions, ElDescriptionsItem, ElForm, ElFormItem,
  ElInput, ElTag, type FormInstance, type FormRules,
} from 'element-plus'
import 'element-plus/es/components/alert/style/css'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/descriptions/style/css'
import 'element-plus/es/components/descriptions-item/style/css'
import 'element-plus/es/components/form/style/css'
import 'element-plus/es/components/form-item/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/tag/style/css'

import { errorText, http, resetSession } from '@/api/http'
import { shopName } from '@/data/storefront'
import { useDemoSession, type DemoRole } from '@/stores/demoSession'

defineProps<{ embedded?: boolean; storefront?: boolean; backTo?: 'operations-home' | 'support-home' }>()
const session = useDemoSession()
const router = useRouter()
const roleTone = { customer: 'success', merchant: 'info', admin: 'danger', operator: 'warning', support: 'primary' } as const satisfies Record<DemoRole, string>
const profile = reactive({ nickname: '' })
const profileForm = ref<FormInstance>()
const saving = ref(false)
const result = ref<{ type: 'success' | 'error'; text: string }>()

const profileRules: FormRules<typeof profile> = {
  nickname: [{
    validator: (_rule, value: string, done) => {
      const trimmed = value.trim().normalize('NFC')
      const size = Array.from(trimmed).length
      done(size < 2 || size > 30 || /\p{Cc}/u.test(trimmed) ? new Error('请输入 2–30 个字符的昵称') : undefined)
    },
    trigger: 'blur',
  }],
}
watch(() => session.account?.id, () => {
  profile.nickname = session.account?.name ?? ''
  result.value = undefined
  profileForm.value?.clearValidate()
}, { immediate: true })

async function save() {
  if (saving.value || !profileForm.value) return
  result.value = undefined
  if (!(await profileForm.value.validate().catch(() => false))) return
  saving.value = true
  try {
    await session.saveNickname(profile.nickname.trim())
    profile.nickname = session.account?.name ?? ''
    result.value = { type: 'success', text: '个人信息已保存。' }
  } catch (e: unknown) {
    result.value = { type: 'error', text: errorText(e) }
  } finally { saving.value = false }
}

const changing = ref(false)
const changingBusy = ref(false)
const passwordForm = ref<FormInstance>()
const password = reactive({ currentPassword: '', newPassword: '', confirmPassword: '' })
const changeError = ref('')
const passwordRules: FormRules<typeof password> = {
  currentPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [{
    validator: (_rule, value: string, done) => {
      const valid = value.length >= 12 && new TextEncoder().encode(value).length <= 72
        && /\p{L}/u.test(value) && /\p{Nd}/u.test(value) && !/\p{Cc}/u.test(value)
      done(valid ? undefined : new Error('至少 12 位，含字母和数字，最多 72 个 UTF-8 字节'))
    },
    trigger: 'blur',
  }],
  confirmPassword: [{
    validator: (_rule, value: string, done) => {
      done(value !== '' && value === password.newPassword ? undefined : new Error('两次输入的新密码不一致'))
    },
    trigger: 'blur',
  }],
}
function togglePassword() {
  changing.value = !changing.value
  changeError.value = ''
  Object.assign(password, { currentPassword: '', newPassword: '', confirmPassword: '' })
}
async function changePassword() {
  if (changingBusy.value || !passwordForm.value) return
  changeError.value = ''
  if (!(await passwordForm.value.validate().catch(() => false))) return
  changingBusy.value = true
  try {
    await http.post('/account/password', {
      currentPassword: password.currentPassword, newPassword: password.newPassword,
    }, { headers: { 'X-DevMall-Session': '1' } })
    resetSession()
    await router.replace({ name: 'login', query: { passwordChanged: '1' } })
  } catch (e: unknown) { changeError.value = errorText(e) }
  finally {
    changingBusy.value = false
    Object.assign(password, { currentPassword: '', newPassword: '', confirmPassword: '' })
  }
}
</script>

<template>
  <section v-if="session.account" class="profile-page"
    :class="{ 'store-container commerce-page': storefront, 'profile-standalone': backTo }">
    <header v-if="!embedded" class="commerce-heading">
      <div>
        <h1>个人信息</h1>
        <p>修改昵称、查看注册信息，或更新当前账号的密码。</p>
      </div>
      <RouterLink v-if="backTo" :to="{ name: backTo }" class="demo-link">返回工作台</RouterLink>
    </header>

    <div class="commerce-panel profile-panel">
      <div class="profile-identity">
        <span class="profile-avatar" aria-hidden="true">{{ Array.from(session.account.name)[0] }}</span>
        <div>
          <strong>{{ session.account.name }}</strong>
          <ElTag :type="roleTone[session.account.role]" effect="light" size="small">{{ session.account.label }}</ElTag>
        </div>
      </div>

      <ElForm ref="profileForm" :model="profile" :rules="profileRules" label-position="top" @submit.prevent="save">
        <ElFormItem label="昵称" prop="nickname">
          <ElInput id="profile-nickname" v-model="profile.nickname" autocomplete="nickname"
            maxlength="60" placeholder="请输入昵称" :disabled="saving" />
        </ElFormItem>
        <ElButton type="primary" native-type="submit" :loading="saving">保存个人信息</ElButton>
      </ElForm>

      <ElAlert v-if="result" :type="result.type" :title="result.text" :closable="false" show-icon />

      <ElDescriptions :column="2" border size="small">
        <ElDescriptionsItem v-if="session.account.username" label="登录用户名">{{ session.account.username }}</ElDescriptionsItem>
        <ElDescriptionsItem label="注册邮箱">{{ session.account.maskedEmail ?? '未填写' }}</ElDescriptionsItem>
        <ElDescriptionsItem label="注册手机号">{{ session.account.maskedPhone ?? '未填写' }}</ElDescriptionsItem>
        <ElDescriptionsItem label="账号角色">{{ session.account.label }}</ElDescriptionsItem>
        <ElDescriptionsItem label="注册时间">{{ dayjs(session.account.registeredAt).format('YYYY-MM-DD HH:mm') }}</ElDescriptionsItem>
        <ElDescriptionsItem v-if="session.account.shopId" label="绑定店铺">{{ shopName(session.account.shopId) }}</ElDescriptionsItem>
      </ElDescriptions>
      <p class="profile-help">注册联系方式只显示部分字符。角色由超级管理员分配，不能在这里修改。</p>
      <RouterLink v-if="session.account.role === 'customer'" :to="{ name: 'customer-addresses' }" class="demo-link">
        收货地址管理
      </RouterLink>
    </div>

    <div class="commerce-panel profile-panel security-panel">
      <div class="security-title">
        <h2>账号安全</h2>
        <ElButton native-type="button" :disabled="changingBusy" @click="togglePassword">{{ changing ? '收起' : '修改密码' }}</ElButton>
      </div>
      <ElForm v-if="changing" ref="passwordForm" :model="password" :rules="passwordRules" label-position="top"
        @submit.prevent="changePassword">
        <ElFormItem label="当前密码" prop="currentPassword">
          <ElInput v-model="password.currentPassword" type="password" autocomplete="current-password"
            maxlength="128" show-password :disabled="changingBusy" />
        </ElFormItem>
        <ElFormItem label="新密码" prop="newPassword">
          <ElInput v-model="password.newPassword" type="password" autocomplete="new-password"
            maxlength="72" show-password :disabled="changingBusy" />
        </ElFormItem>
        <ElFormItem label="确认新密码" prop="confirmPassword">
          <ElInput v-model="password.confirmPassword" type="password" autocomplete="new-password"
            maxlength="72" show-password :disabled="changingBusy" />
        </ElFormItem>
        <ElAlert v-if="changeError" class="profile-change-error" :title="changeError" type="error" :closable="false" show-icon />
        <ElButton type="primary" native-type="submit" :loading="changingBusy">更新密码</ElButton>
      </ElForm>
    </div>
  </section>
</template>

<style scoped lang="less">
.profile-page {
  --el-color-primary: var(--mall-accent);
  --el-text-color-primary: var(--mall-ink);
  --el-text-color-regular: var(--mall-ink);
  --el-border-color: var(--mall-border);
  --el-border-color-lighter: var(--mall-border-muted);
  --el-fill-color-light: var(--mall-surface);
  --el-fill-color-blank: var(--mall-surface);
  --el-bg-color: var(--mall-surface);
}
.profile-standalone { width: min(100% - 32px, 820px); margin: 24px auto; }
.profile-panel { display: grid; width: min(100%, 660px); gap: 16px; padding: clamp(15px, 3vw, 22px); }
.profile-panel :deep(.el-input) { max-width: 400px; }
.profile-panel :deep(.el-descriptions__cell) { overflow-wrap: anywhere; }
.profile-identity { display: flex; align-items: center; gap: 12px; padding-bottom: 14px; border-bottom: 1px solid var(--mall-border-muted); }
.profile-identity > div { display: grid; justify-items: start; gap: 5px; }
.profile-avatar { display: grid; width: 44px; height: 44px; place-items: center; border-radius: 10px; background: var(--mall-tint); color: var(--mall-accent); font-weight: 750; }
.profile-help { margin: 0; color: var(--mall-muted); font-size: 13px; }
.security-panel { margin-top: 16px; }
.security-title { display: flex; justify-content: space-between; align-items: center; }
.security-title h2 { margin: 0; font-size: 17px; }
.profile-change-error { margin: 0 0 12px; }
</style>
