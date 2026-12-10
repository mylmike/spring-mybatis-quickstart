import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import App from './App.vue'

const app = createApp(App)
// 2026-12-07：Element Plus 默认英文，日期选择面板的月份/星期会显示 February/Sun 等。
// 全局注入中文语言包，所有 el-date-picker / el-calendar 等组件默认中文，不需要每个页面单独加 locale。
app.use(ElementPlus, { locale: zhCn })
app.mount('#app')
