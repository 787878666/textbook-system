<template>
  <div class="profile-layout">
    <section class="panel profile-panel">
      <div class="profile-head">
        <div class="avatar">{{ initials }}</div>
        <div>
          <div class="profile-name">{{ profile.realName || '-' }}</div>
          <div class="profile-sub">{{ profile.username || '-' }} · {{ roleLabel }}</div>
        </div>
        <el-tag :type="profile.status === 1 ? 'success' : 'danger'" class="status-tag">
          {{ profile.status === 1 ? '账号正常' : '账号禁用' }}
        </el-tag>
      </div>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="工号">{{ profile.username || '-' }}</el-descriptions-item>
        <el-descriptions-item label="姓名">{{ profile.realName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="角色">{{ roleLabel }}</el-descriptions-item>
        <el-descriptions-item label="所属院系">{{ profile.college || '-' }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ profile.phone || '-' }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ formatTime(profile.createTime) }}</el-descriptions-item>
      </el-descriptions>
    </section>

    <section class="panel password-panel">
      <h3>修改登录密码</h3>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="原密码" prop="oldPassword">
          <el-input v-model="form.oldPassword" type="password" show-password autocomplete="current-password" />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="form.newPassword" type="password" show-password autocomplete="new-password" />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input v-model="form.confirmPassword" type="password" show-password autocomplete="new-password" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="submitting" @click="submitPassword">保存新密码</el-button>
          <el-button @click="resetPasswordForm">重置</el-button>
        </el-form-item>
      </el-form>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import { ROLE_LABELS } from '@/utils/auth'

const profile = ref({})
const formRef = ref()
const submitting = ref(false)
const form = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })
const roleLabel = computed(() => ROLE_LABELS[profile.value.role] || profile.value.role || '教师')
const initials = computed(() => (profile.value.realName || profile.value.username || '师').slice(0, 1))

const rules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度需在 6~32 位之间', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== form.newPassword) callback(new Error('两次输入的新密码不一致'))
        else callback()
      },
      trigger: 'blur'
    }
  ]
}

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '-'
}

async function fetchProfile() {
  try {
    profile.value = (await request.get('/auth/me')) || {}
  } catch {
    profile.value = {}
  }
}

function resetPasswordForm() {
  Object.assign(form, { oldPassword: '', newPassword: '', confirmPassword: '' })
  formRef.value?.clearValidate()
}

async function submitPassword() {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    await request.put('/auth/password', {
      oldPassword: form.oldPassword,
      newPassword: form.newPassword
    })
    ElMessage.success('密码修改成功')
    resetPasswordForm()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    submitting.value = false
  }
}

onMounted(fetchProfile)
</script>

<style scoped>
.profile-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.7fr) minmax(320px, 0.9fr);
  gap: 16px;
}
.panel {
  padding: 22px 24px;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  background: #ffffff;
}
.profile-head {
  display: flex;
  align-items: center;
  gap: 14px;
  padding-bottom: 18px;
  margin-bottom: 18px;
  border-bottom: 1px solid #ebeef5;
}
.avatar {
  display: grid;
  width: 54px;
  height: 54px;
  flex: 0 0 54px;
  place-items: center;
  border-radius: 50%;
  background: #e8f1ff;
  color: #2f6fcf;
  font-size: 22px;
  font-weight: 600;
}
.profile-name {
  color: #303133;
  font-size: 19px;
  font-weight: 600;
  line-height: 27px;
}
.profile-sub {
  margin-top: 2px;
  color: #909399;
  font-size: 13px;
  line-height: 20px;
}
.status-tag {
  margin-left: auto;
}
.password-panel h3 {
  margin: 0 0 20px;
  color: #303133;
  font-size: 16px;
  line-height: 24px;
}
@media (max-width: 980px) {
  .profile-layout {
    grid-template-columns: 1fr;
  }
}
</style>
