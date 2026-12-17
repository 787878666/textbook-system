import { defineStore } from 'pinia'
import request from '@/utils/request'
import { clearLoginStorage } from '@/utils/auth'

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem('token') || '',
    id: localStorage.getItem('id') || '',
    username: localStorage.getItem('username') || '',
    realName: localStorage.getItem('realName') || '',
    role: localStorage.getItem('role') || ''
  }),
  actions: {
    saveLogin(data) {
      this.token = data.token || ''
      this.id = data.id != null ? String(data.id) : ''
      this.username = data.username || ''
      this.realName = data.realName || ''
      this.role = data.role || ''
      localStorage.setItem('token', this.token)
      localStorage.setItem('id', this.id)
      localStorage.setItem('username', this.username)
      localStorage.setItem('realName', this.realName)
      localStorage.setItem('role', this.role)
    },
    async login(form) {
      const data = await request.post('/auth/login', form)
      this.saveLogin(data)
      return data
    },
    async fetchMe() {
      const data = await request.get('/auth/me')
      this.saveLogin({
        token: this.token,
        id: data.id,
        username: data.username,
        realName: data.realName,
        role: data.role
      })
      return data
    },
    async logout() {
      try {
        await request.post('/auth/logout')
      } catch (e) {
        // 忽略退出接口异常，本地仍然清理登录态
      }
      this.token = ''
      this.id = ''
      this.username = ''
      this.realName = ''
      this.role = ''
      clearLoginStorage()
    }
  }
})