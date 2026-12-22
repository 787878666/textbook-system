<template>
  <div class="home-card">
    <el-card>
      <h2>欢迎，{{ store.realName || store.username }}</h2>
      <p>当前身份：{{ roleLabel }}</p>
      <template v-if="store.role === 'STUDENT'">
        <p class="tip">可申请回收多种教材，查看验收进度和收款记录。</p>
        <el-button type="primary" @click="$router.push({ name: 'MyRecycles' })">我的旧书回收</el-button>
      </template>
      <p v-else class="tip">请从左侧菜单选择要办理的业务。</p>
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
