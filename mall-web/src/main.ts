import { createApp } from 'vue'
import { createPinia } from 'pinia'

import { loadCatalog } from '@/data/storefront'
import App from './App.vue'
import router from './router'
import './styles/storefront.less'

const app = createApp(App)

app.use(createPinia())
app.use(router)

app.mount('#app')
void loadCatalog()
