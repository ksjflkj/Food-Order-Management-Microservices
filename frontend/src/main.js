import { createApp } from 'vue'
import { createPinia } from 'pinia'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import '@fontsource/space-grotesk/500.css'
import '@fontsource/space-grotesk/700.css'
import '@fontsource/jetbrains-mono/400.css'
import '@fontsource/jetbrains-mono/600.css'
import '@/styles/base.scss'

import App from './App.vue'
import router from './router'
import icons from './plugins/icons'
import directives from './directives'
import { initTheme } from '@/utils/theme'

initTheme()

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(icons)
app.use(directives)

app.mount('#app')
