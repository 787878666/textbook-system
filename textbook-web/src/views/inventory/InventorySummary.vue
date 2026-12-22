<template>
  <div class="inventory-summary">
    <div v-for="[label, value, unit] in items" :key="label" class="summary-item">
      <span>{{ label }}</span>
      <div><strong>{{ value ?? 0 }}</strong><small v-if="unit">{{ unit }}</small></div>
    </div>
  </div>
</template>

<script setup>
defineProps({ items: { type: Array, required: true } })
</script>

<style scoped>
.inventory-summary {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}
.summary-item {
  background: #fff;
  padding: 16px 20px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 5px;
  color: var(--el-text-color-regular);
  font-size: 14px;
  overflow-wrap: anywhere;
}
.summary-item span { display: flex; align-items: center; gap: 8px; }
.summary-item span::before {
  content: '';
  width: 4px;
  height: 14px;
  border-radius: 4px;
  background: var(--el-color-primary);
}
.summary-item:nth-child(2) span::before { background: #d9912c; }
.summary-item:nth-child(3) span::before { background: #417ad9; }
.summary-item:nth-child(4) span::before { background: #259578; }
.summary-item div { margin-top: 8px; }
strong { font-size: 24px; color: var(--el-text-color-primary); font-variant-numeric: tabular-nums; }
small { margin-left: 6px; font-size: 13px; }
@media(max-width: 1000px) { .inventory-summary { grid-template-columns: repeat(2, minmax(0,1fr)); } }
</style>
