<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useDemoCommerce, type AddressInput } from '@/stores/demoCommerce'
const commerce=useDemoCommerce()
const draft=reactive<AddressInput>({recipient:'',phone:'',address:''})
const editing=ref<string|null>(null)
const busy=ref(false)
onMounted(()=>void commerce.refreshAddresses())
function open(id=''){
  editing.value=id
  Object.assign(draft,{recipient:'',phone:'',address:''})
}
async function save(){
  if(editing.value===null||busy.value)return
  busy.value=true
  try{
    const saved=editing.value ? await commerce.editAddress(editing.value,draft) : await commerce.addAddress(draft)
    if(saved){ editing.value=null;Object.assign(draft,{recipient:'',phone:'',address:''}) }
  }finally{busy.value=false}
}
</script>

<template>
  <section class="store-container commerce-page">
    <header class="commerce-heading"><div><h1>收货地址</h1><p>最多保存 30 条地址。编辑时请重新填写完整联系方式。</p></div>
      <button class="demo-btn demo-btn--primary" @click="open()">新增地址</button></header>
    <p v-if="commerce.error" role="alert">{{ commerce.error }}</p>
    <ul class="commerce-stack address-list">
      <li v-for="a in commerce.addresses" :key="a.id" class="commerce-panel address-card">
        <strong>{{ a.recipient }} · {{ a.phone }}</strong>
        <p>{{ a.address }} <span v-if="a.isDefault" class="demo-badge">默认</span></p>
        <div class="address-controls">
          <button class="demo-btn" @click="open(a.id)">编辑</button>
          <button v-if="!a.isDefault" class="demo-btn" @click="commerce.switchDefault(a.id)">设为默认</button>
          <button class="demo-btn" @click="commerce.deleteAddress(a.id)">删除</button>
        </div>
      </li>
    </ul>
    <form v-if="editing!==null" class="commerce-panel address-card address-form" @submit.prevent="save">
      <h2>{{ editing?'编辑地址':'新增地址' }}</h2>
      <label>收件人 <input v-model="draft.recipient" required maxlength="60" autocomplete="name" /></label>
      <label>电话 <input v-model="draft.phone" required maxlength="18" autocomplete="tel" /></label>
      <label>详细地址 <input v-model="draft.address" required maxlength="200" autocomplete="street-address" /></label>
      <div class="address-controls">
        <button type="submit" class="demo-btn demo-btn--primary" :disabled="busy">保存地址</button>
        <button type="button" class="demo-btn" :disabled="busy" @click="editing=null">取消编辑</button>
      </div>
    </form>
  </section>
</template>

<style scoped>
.address-list{list-style:none;padding:0}
.address-card{padding:16px}
.address-controls{display:flex;gap:8px;flex-wrap:wrap}
.address-form{display:grid;gap:8px}
</style>
