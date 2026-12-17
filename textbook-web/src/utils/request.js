import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'
import { clearLoginStorage } from '@/utils/auth'

const request = axios.create({
  baseURL: '/api',
  timeout: 15000
})

request.interceptors.request.use((config) => {
  const token = localStorage.getItem('token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

function goLogin() {
  clearLoginStorage()
  if (router.currentRoute.value.path !== '/login') {
    router.push('/login')
  }
}

request.interceptors.response.use(
  (response) => {
    const res = response.data
    if (res && res.code === 200) {
      return res.data
    }
    if (res && res.code === 401) {
      ElMessage.error(res.msg || '登录已过期，请重新登录')
      goLogin()
    } else {
      ElMessage.error((res && res.msg) || '操作失败')
    }
    return Promise.reject(new Error((res && res.msg) || '操作失败'))
  },
  (error) => {
    const status = error.response?.status
    const msg = error.response?.data?.msg
    if (status === 401) {
      ElMessage.error(msg || '登录已过期，请重新登录')
      goLogin()
    } else {
      ElMessage.error(msg || error.message || '网络异常，请稍后重试')
    }
    return Promise.reject(error)
  }
)

export default request