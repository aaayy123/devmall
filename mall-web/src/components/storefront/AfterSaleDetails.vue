<script setup lang="ts">
import { afterSaleReasons, afterSaleStatuses, type AfterSaleDetail } from '@/data/afterSales'

defineProps<{ detail: AfterSaleDetail }>()
const dateFormat = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
</script>

<template>
  <dl class="case-details">
    <div><dt>申请编号</dt><dd>{{ detail.item.id }}</dd></div>
    <div><dt>订单号</dt><dd>{{ detail.item.orderId }}</dd></div>
    <div><dt>问题类型</dt><dd>{{ afterSaleReasons[detail.item.reason] }}</dd></div>
    <div><dt>当前状态</dt><dd>{{ afterSaleStatuses[detail.item.status] }}</dd></div>
  </dl>
  <h3>问题说明</h3>
  <p class="case-note">{{ detail.item.description }}</p>
  <template v-if="detail.item.reviewNote">
    <h3>审核说明</h3>
    <p class="case-note">{{ detail.item.reviewNote }}</p>
  </template>
  <template v-if="detail.item.completionNote">
    <h3>处理结果</h3>
    <p class="case-note">{{ detail.item.completionNote }}</p>
  </template>
  <h3>处理记录</h3>
  <ol class="case-timeline">
    <li v-for="step in detail.timeline" :key="step.status">
      {{ step.status === 'PENDING' ? '提交申请' : afterSaleStatuses[step.status] }} · {{ dateFormat.format(step.time) }}
    </li>
  </ol>
</template>

<style scoped>
.case-details { display: grid; grid-template-columns: repeat(auto-fit, minmax(135px, 1fr)); gap: 8px; }
.case-details dd { margin: 4px 0 0; font-weight: 600; overflow-wrap: anywhere; }
.case-note { white-space: pre-wrap; overflow-wrap: anywhere; }
.case-timeline { padding-inline-start: 20px; }
</style>
