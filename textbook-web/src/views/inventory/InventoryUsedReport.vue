<template>
  <section class="used-report" v-loading="loading" :aria-busy="loading" aria-label="旧书统计">
    <div class="report-head">
      <strong class="report-title">旧书统计</strong>
      <div class="metrics">
        <div v-for="item in items" :key="item.key" class="metric">
          <span class="metric-label">{{ item.label }}</span>
          <span class="metric-value"><strong>{{ show(report ? report[item.key] : null) }}</strong><small>本</small></span>
        </div>
        <div class="metric available">
          <span class="metric-label">当前可用</span>
          <span class="metric-value"><strong>{{ show(report ? report.usedAvailable : null) }}</strong><small>本</small></span>
        </div>
      </div>
    </div>
    <p class="note">旧书收发按教材和日期汇总，不受流水类型影响。当前可用量按教材实时计算。</p>
  </section>
</template>

<script setup>
defineProps({
  report: { type: Object, default: null },
  loading: { type: Boolean, default: false }
})

const items = [
  { key: 'recycled', label: '期间回收' },
  { key: 'issued', label: '期间发放' },
  { key: 'scrapped', label: '期间报废' }
]
const show = value => value == null ? '—' : value
</script>

<style scoped>
.used-report {
  position: relative;
  margin-bottom: 10px;
  padding: 8px 12px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 5px;
  background: var(--el-fill-color-lighter, #f8fafc);
}
.report-head {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  align-items: center;
  gap: 12px;
}
.report-title {
  font-size: 13px;
  color: var(--el-text-color-primary);
  white-space: nowrap;
}
.metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 4px 12px; }
.metric { display: flex; align-items: baseline; gap: 6px; min-width: 0; white-space: nowrap; }
.metric-label { font-size: 12px; color: var(--el-text-color-regular); }
.metric-value { display: inline-flex; align-items: baseline; gap: 2px; }
.metric-value strong {
  font-size: 18px;
  line-height: 1.3;
  color: var(--el-text-color-primary);
  font-variant-numeric: tabular-nums;
}
.available .metric-value strong { color: var(--el-color-primary); }
.metric-value small { font-size: 12px; color: var(--el-text-color-regular); }
.note {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
}
@media (max-width: 900px) {
  .report-head { grid-template-columns: minmax(0, 1fr); gap: 5px; }
}
@media (max-width: 760px) {
  .metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px 10px; }
}
</style>
