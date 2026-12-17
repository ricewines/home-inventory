import { createApp } from 'vue'
import { createPinia } from 'pinia'
import Vant from 'vant'
import 'vant/lib/index.css'
import './styles/global.css'
import App from './App.vue'
import router from './router'
import { useAppStore } from './stores/app'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)
app.use(Vant)
app.use(router)

// 应用设备模式（桌面 / 平板 / 手机），由隐藏设置面板切换
useAppStore(pinia).applyDevice()

app.mount('#app')
