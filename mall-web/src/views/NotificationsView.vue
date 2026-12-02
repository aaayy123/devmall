<script setup lang="ts">
import { onMounted } from 'vue'
import dayjs from 'dayjs'
import { useDemoCommerce } from '@/stores/demoCommerce'
const commerce=useDemoCommerce()
onMounted(()=>void commerce.refreshNotices())
</script>

<template>
  <section class="store-container commerce-page">
    <header class="commerce-heading"><div><h1>消息通知</h1><p>查看发给当前账号的消息。</p></div></header>
    <p v-if="commerce.error" role="alert">{{ commerce.error }}</p>
    <div v-if="commerce.notifications.length" class="commerce-stack">
      <article v-for="n in commerce.notifications" :key="n.id" class="commerce-panel notice-row">
        <div><h2>{{ n.title }}</h2><p>{{ n.content }}</p><small>{{ dayjs(n.createdAt).format('YYYY-MM-DD HH:mm') }}</small></div>
        <button v-if="!n.read" class="demo-btn" @click="commerce.readNotice(n.id)">标为已读</button><span v-else>已读</span>
      </article>
    </div>
    <p v-else class="commerce-panel commerce-empty">暂无通知。</p>
  </section>
</template>

<style scoped>.notice-row{padding:16px;display:flex;justify-content:space-between;align-items:center}</style>
