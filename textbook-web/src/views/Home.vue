<template>
  <div class="home-card">
    <el-card>
      <h2>欢迎，{{ store.realName || store.username }}</h2>
      <p>当前身份：{{ roleLabel }}</p>
      <p class="tip">成员 A 已完成：登录认证、用户管理、班级管理。教师申报、教务审核、征订与旧书回收页面由后续成员继续补充。</p>
    </el-card>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useUserStore } from '@/stores/user'
import { ROLE_LABELS } from '@/utils/auth'

const store = useUserStore()
const roleLabel = computed(() => ROLE_LABELS[store.role] || store.role)
</script>

<style scoped>
.home-card {
  max-width: 720px;
}
h2 {
  margin-top: 0;
  color: #303133;
}
p {
  color: #606266;
  margin: 8px 0;
}
.tip {
  color: #909399;
  font-size: 13px;
}
</style>