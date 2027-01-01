<template>
  <div class="inventory-summary">
    <component
      :is="item.onSelect ? 'button' : 'div'"
      v-for="(item, index) in rows"
      :key="item.label || index"
      class="summary-item"
      :class="{ 'summary-button': item.onSelect, 'is-selected': item.onSelect && item.selected }"
      :type="item.onSelect ? 'button' : undefined"
      :aria-pressed="item.onSelect ? (item.selected ? 'true' : 'false') : undefined"
      @click="item.onSelect && item.onSelect()"
    >
      <span class="summary-label">{{ item.label }}</span>
      <div class="summary-value">
        <strong>{{ item.value ?? 0 }}</strong><small v-if="item.unit">{{ item.unit }}</small>
      </div>
      <div v-if="item.note" class="summary-note">{{ item.note }}</div>
    </component>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({ items: { type: Array, required: true } })
const rows = computed(() => props.items.map(item => Array.isArray(item)
  ? { label: item[0], value: item[1], unit: item[2], note: item[3] }
  : item))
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
.summary-button {
  appearance: none;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  justify-content: flex-start;
  width: 100%;
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition: border-color .18s, background-color .18s, box-shadow .18s;
}
.summary-button:hover {
  border-color: var(--el-color-primary-light-5);
  background: var(--el-color-primary-light-9);
}
.summary-button:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 2px;
}
.summary-button.is-selected {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  box-shadow: inset 0 0 0 1px var(--el-color-primary);
}
.summary-button.is-selected .summary-label { color: var(--el-color-primary-dark-2, #337ecc); font-weight: 600; }
.summary-button.is-selected strong { color: var(--el-color-primary-dark-2, #337ecc); }
.summary-label { display: flex; align-items: center; gap: 8px; }
.summary-label::before {
  content: '';
  width: 4px;
  height: 14px;
  border-radius: 4px;
  background: var(--el-color-primary);
}
.summary-item:nth-child(2) .summary-label::before { background: #d9912c; }
.summary-item:nth-child(3) .summary-label::before { background: #417ad9; }
.summary-item:nth-child(4) .summary-label::before { background: #259578; }
.summary-value { margin-top: 8px; }
strong { font-size: 24px; color: var(--el-text-color-primary); font-variant-numeric: tabular-nums; }
small { margin-left: 6px; font-size: 13px; }
.summary-note { margin-top: 4px; font-size: 13px; line-height: 1.5; color: var(--el-text-color-regular); }
@media(max-width: 1000px) { .inventory-summary { grid-template-columns: repeat(2, minmax(0,1fr)); } }
</style>
