<template>
  <section v-loading="loading">
    <div class="heading">
      <h3>{{ admin ? '待处理举报与争议' : '与我有关的举报与申诉' }}</h3>
      <el-button @click="load" :disabled="loading || busy">刷新</el-button>
    </div>
    <el-alert v-if="failed" type="error" show-icon :closable="false" title="记录加载失败，请刷新重试" />
    <el-empty v-else-if="!loading && !rows.length" :description="admin ? '暂无待处理事项' : '暂无举报或申诉'" />
    <article v-for="item in rows" :key="item.id">
      <div>
        <el-tag :type="item.decision ? 'info' : 'warning'">{{ item.tradeId ? '交易申诉' : '商品举报' }} #{{ item.id }}</el-tag>
        <strong>《{{ item.title }}》</strong>
        <span>商品 #{{ item.listingId }} {{ item.tradeId ? ' · 交易 #' + item.tradeId : '' }} · {{ formatDateTime(item.createdAt) }}</span>
      </div>
      <p v-if="item.notes">发布描述 · {{ item.notes }}</p>
      <img v-if="item.photo" :src="item.photo" alt="商品实拍" />
      <p v-if="item.tradeStatus">交易状态 · {{ statusText[item.tradeStatus] }}</p>
      <p v-if="item.reason">反馈事由 · {{ item.reason }}</p>
      <template v-if="admin">
        <el-button type="primary" plain :disabled="busy" data-testid="resume" @click="resolve(item,'RESUME')">恢复{{ item.tradeId ? '交易' : '上架' }}</el-button>
        <el-button type="danger" plain :disabled="busy" data-testid="remove" @click="resolve(item,'REMOVE')">下架{{ item.tradeId ? '并关闭交易' : '' }}</el-button>
      </template>
      <p v-else-if="item.decision">{{ item.decision === 'REMOVE' ? '已下架' : '已恢复' }} · {{ item.result }}</p>
      <p v-else>教务核实中，相关商品与交易暂时冻结。</p>
    </article>
  </section>
</template>
<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import { formatDateTime } from '@/utils/phase2'
import { statusText } from '@/utils/market'

const props = defineProps({ admin: Boolean })
const endpoint = props.admin ? '/admin/market/reports' : '/student/market/reports'
const rows = ref([])
const loading = ref(false)
const busy = ref(false)
const failed = ref(false)
async function load() {
  loading.value = true
  failed.value = false
  try { rows.value = await request.get(endpoint) }
  catch { rows.value = []; failed.value = true }
  finally { loading.value = false }
}
onMounted(load)

async function resolve(item, decision) {
  if (busy.value) return
  busy.value = true
  try {
    const warning = item.tradeStatus === 'DELIVERED' && decision === 'REMOVE' ? '请先核实实物已退回且双方已结清。' : ''
    const { value } = await ElMessageBox.prompt(warning + '请填写处理依据，将反馈给相关学生。', decision === 'REMOVE' ? '确认下架' : '确认恢复', {
      confirmButtonText: '确定', cancelButtonText: '取消', inputType: 'textarea',
      inputValidator: v => (v?.trim() && v.trim().length <= 200) || '请填写 1 至 200 字'
    })
    await request.post(endpoint + '/' + item.id, { decision, result: value.trim() })
    ElMessage.success('处理结果已记录')
    await load()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') await load()
  } finally { busy.value = false }
}
</script>

<style scoped>
.heading, article > div { display:flex; align-items:center; gap:10px; flex-wrap:wrap; }
.heading { justify-content:space-between; }
article { background: white; padding:20px; margin-top:12px; border:1px solid #e0e6ef; border-radius:12px; overflow-wrap:anywhere; }
article span { font-size:13px; color:#596b7f; }
p { font-size:14px; color:#465970; line-height:1.65; }
img { max-width:min(100%,340px); max-height:320px; }
</style>
