<template>
  <!--
    2026-12-07 通用「后台进度按钮」：按钮内嵌进度条，实时显示后台任务百分比。
    用法：<ProgressButton label="后台进度" :percent="dialog.percent" :status="dialog.status" @click="dialog.visible=true" />
    口径：status=queued/running → 黄；done → 绿；failed/cancelled → 红；无任务 → 灰。
    进度条只在有任务时显示；百分比文字同时显示在按钮上，关闭弹窗也能看到实时进度。
  -->
  <button
    type="button"
    class="progress-btn"
    :class="btnClass"
    :title="title || `${label}（${percent}%${statusText ? ' · ' + statusText : ''}）`"
    :disabled="disabled"
    @click="$emit('click')"
  >
    <span v-if="hasTask" class="progress-btn-fill" :style="{ width: clampedPercent + '%' }"></span>
    <span class="progress-btn-label">
      <span v-if="loading" class="progress-btn-spin">◌</span>
      <span>{{ label }}</span>
      <span v-if="hasTask" class="progress-btn-pct">{{ clampedPercent }}%</span>
    </span>
  </button>
</template>

<script setup>
import { computed } from 'vue'

/**
 * 2026-12-07：所有后台处理任务的「查看进度」按钮统一用本组件，按钮上直接显示后台实时进度条。
 * 用户规则：所有后台任务前端用于查看进度的按钮，都要显示后台实时进度（有进度条的按钮）。
 */
const props = defineProps({
  label: { type: String, default: '后台进度' },
  percent: { type: [Number, String], default: 0 },
  status: { type: String, default: '' },
  loading: { type: Boolean, default: false },
  disabled: { type: Boolean, default: false },
  title: { type: String, default: '' }
})
defineEmits(['click'])

const clampedPercent = computed(() => {
  const n = Number(props.percent)
  if (!isFinite(n)) return 0
  return Math.max(0, Math.min(100, Math.round(n)))
})
const hasTask = computed(() => !!props.status || clampedPercent.value > 0)
const tone = computed(() => {
  const s = String(props.status || '').toLowerCase()
  if (props.loading || s === 'queued' || s === 'running') return 'running'
  if (s === 'done' || s === 'success') return 'done'
  if (s === 'failed' || s === 'cancelled' || s === 'exception') return 'failed'
  return 'idle'
})
const btnClass = computed(() => [`tone-${tone.value}`, { 'is-loading': props.loading }])
const statusText = computed(() => ({ running: '执行中', done: '已完成', failed: '失败/终止', idle: '' })[tone.value] || '')
</script>

<style scoped>
.progress-btn {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 20px;
  padding: 0 8px;
  border-radius: 3px;
  border: 1px solid #dcdfe6;
  background: #f5f7fa;
  color: #606266;
  font-size: 12px;
  line-height: 1;
  cursor: pointer;
  overflow: hidden;
  white-space: nowrap;
  vertical-align: middle;
}
.progress-btn:hover { opacity: .88; }
.progress-btn:disabled { cursor: not-allowed; opacity: .65; }
.progress-btn-fill {
  position: absolute;
  left: 0; top: 0; bottom: 0;
  z-index: 0;
  transition: width .35s ease;
  opacity: .55;
}
.progress-btn-label { position: relative; z-index: 1; display: inline-flex; align-items: center; gap: 3px; }
.progress-btn-pct { font-variant-numeric: tabular-nums; font-size: 11px; opacity: .9; }
.progress-btn-spin { display: inline-block; animation: pb-spin 1s linear infinite; }
@keyframes pb-spin { to { transform: rotate(360deg); } }

/* 执行中：黄底+深黄进度 */
.tone-running { border-color: #e6a23c; color: #8a5a00; }
.tone-running .progress-btn-fill { background: #f5c76b; }
/* 完成：绿底+深绿进度 */
.tone-done { border-color: #67c23a; color: #2f7a14; }
.tone-done .progress-btn-fill { background: #95d475; }
/* 失败/终止：红底+红进度 */
.tone-failed { border-color: #f56c6c; color: #a83232; }
.tone-failed .progress-btn-fill { background: #f9a7a7; }
/* 无任务：灰底 */
.tone-idle .progress-btn-fill { background: #c9ced6; }
</style>
