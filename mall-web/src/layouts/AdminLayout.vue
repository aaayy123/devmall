<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'

import { errorText } from '@/api/http'
import StoreIcon from '@/components/storefront/StoreIcon.vue'
import { platformMenu, useDemoSession } from '@/stores/demoSession'

const route = useRoute()
const router = useRouter()
const session = useDemoSession()
const section = computed(
  () => platformMenu.find((item) => item.name === route.name)?.label ?? '个人信息',
)

const error=ref('')
async function signOut() {
  try { await session.signOut(); await router.replace({name:'home'}) } catch(e:unknown) { error.value=errorText(e) }
}
</script>

<template>
  <div class="admin-shell">
    <aside class="admin-sidebar">
      <RouterLink :to="{ name: 'platform-home' }" class="admin-brand">
        <span><StoreIcon name="shop" /></span>
        <div><strong>DevMall</strong><small>平台管理后台</small></div>
      </RouterLink>
      <nav aria-label="超级管理员导航">
        <span class="nav-caption">平台运营</span>
        <RouterLink v-for="item in platformMenu" :key="item.name" :to="{ name: item.name }">
          <StoreIcon :name="item.icon" />{{ item.label }}
        </RouterLink>
        <RouterLink :to="{name:'operations-home'}">运营工作台</RouterLink>
        <RouterLink :to="{name:'support-home'}">客服工作台</RouterLink>
      </nav>
    </aside>
    <div class="admin-body">
      <p v-if="error" role="alert">{{ error }}</p>
      <header class="admin-top">
        <nav aria-label="面包屑">
          <RouterLink :to="{ name: 'platform-home' }">管理后台</RouterLink>
          <span aria-hidden="true"> / </span><strong>{{ section }}</strong>
        </nav>
        <div class="admin-account">
          <span class="demo-badge">超级管理员</span>
          <RouterLink :to="{ name: 'platform-profile' }" class="demo-link">个人信息</RouterLink>
          <button type="button" class="demo-btn" @click="signOut">退出登录</button>
        </div>
      </header>
      <main class="admin-content"><RouterView /></main>
    </div>
  </div>
</template>

<style scoped lang="less">
.admin-shell {
  display: grid;
  min-height: 100dvh;
  grid-template-columns: 212px minmax(0, 1fr);
}
.admin-sidebar {
  padding: 19px 12px;
  background: #24292f;
  color: #e6edf3;
}
.admin-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 8px 20px;
  border-bottom: 1px solid #40474f;
}
.admin-brand > span {
  display: grid;
  width: 36px;
  height: 36px;
  flex: none;
  place-items: center;
  border-radius: 8px;
  background: #0969da;
  color: #fff;
}
.admin-brand svg,
.admin-sidebar nav svg {
  width: 17px;
  height: 17px;
}
.admin-brand strong {
  display: block;
  font-size: 20px;
  letter-spacing: -0.04em;
}
.admin-brand small {
  color: #b3c0d1;
  font-size: 12px;
}
.admin-sidebar nav {
  display: grid;
  gap: 4px;
  margin-top: 16px;
}
.nav-caption {
  color: #b3c0d1;
  padding: 4px 8px;
  font-size: 12px;
}
.admin-sidebar nav a {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 9px;
  border-radius: 7px;
  font-size: 14px;
}
.admin-sidebar nav a:hover {
  background: #343b44;
}
.admin-sidebar nav .router-link-exact-active {
  background: #0969da;
  color: #fff;
}
.admin-body {
  min-width: 0;
}
.admin-top {
  display: flex;
  min-height: 56px;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 9px;
  padding: 9px clamp(12px, 3vw, 28px);
  border-bottom: 1px solid var(--mall-border);
  background: var(--mall-surface);
  color: var(--mall-muted);
  font-size: 14px;
}
.admin-top nav strong {
  color: var(--mall-ink);
}
.admin-account {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.admin-content {
  width: min(100%, 1320px);
  margin-inline: auto;
  padding: clamp(12px, 3vw, 28px);
}
@media (max-width: 700px) {
  .admin-shell {
    grid-template-columns: minmax(0, 1fr);
  }
  .admin-sidebar {
    padding: 9px;
  }
  .admin-brand {
    padding-bottom: 8px;
  }
  .admin-sidebar nav {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    margin: 7px 0 0;
  }
  .nav-caption {
    display: none;
  }
}
</style>
