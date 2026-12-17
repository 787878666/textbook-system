<template>
  <div class="login-wrap">
    <el-card class="login-card" shadow="always">
      <h2 class="login-title">高校教材选用与征订管理系统</h2>
      <p class="login-sub">请使用学号 / 工号登录</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="0" size="large">
        <el-form-item prop="username">
          <el-input v-model="form.username" placeholder="学号 / 工号" clearable @keyup.enter="submit" />
        </el-form-item>
        <el-form-item prop="password">
          <el-input v-model="form.password" type="password" show-password placeholder="密码" @keyup.enter="submit" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" class="login-btn" :loading="loading" @click="submit">登录</el-button>
        </el-form-item>
      </el-form>
      <div class="login-tip">初始教务账号：admin / 123456</div>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { homePath } from '@/utils/auth'

const router = useRouter()
const store = useUserStore()

const formRef = ref()
const loading = ref(false)
const form = reactive({
  username: '',
  password: ''
})

const rules = {
  username: [{ required: true, message: '请输入学号 / 工号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

async function submit() {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  loading.value = true
  try {
    const data = await store.login({
      username: form.username.trim(),
      password: form.password
    })
    ElMessage.success('登录成功')
    router.push(homePath(data.role))
  } catch {
    // 错误提示已由 axios 拦截器统一处理
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-wrap {
  height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #e0ecff 0%, #f5f7fa 60%, #e8f4ff 100%);
}
.login-card {
  width: 400px;
  padding: 12px 20px 8px;
  border-radius: 10px;
}
.login-title {
  margin: 0 0 6px;
  text-align: center;
  font-size: 20px;
  color: #303133;
}
.login-sub {
  margin: 0 0 24px;
  text-align: center;
  font-size: 13px;
  color: #909399;
}
.login-btn {
  width: 100%;
}
.login-tip {
  margin-top: 8px;
  text-align: center;
  font-size: 12px;
  color: #a8abb2;
}
</style>