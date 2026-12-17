<template>
  <div class="forbidden">
    <el-result icon="warning" title="403" sub-title="当前账号无权访问该页面">
      <template #extra>
        <el-button type="primary" @click="goHome">返回首页</el-button>
      </template>
    </el-result>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'
import { homePath } from '@/utils/auth'

const router = useRouter()

function goHome() {
  router.push(homePath(localStorage.getItem('role')))
}
</script>

<style scoped>
.forbidden {
  height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
}
</style>