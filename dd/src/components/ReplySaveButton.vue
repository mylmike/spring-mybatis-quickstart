<template>
  <el-button
    type="primary"
    plain
    size="small"
    :loading="loading"
    :disabled="state.dirty === 0"
    @click="$emit('save')"
  >保存备注{{ state.dirty ? '(' + state.dirty + ')' : '' }}</el-button>
</template>

<script setup>
// 单独抽成小组件：未保存条数(state.dirty)只由本组件订阅。
// 父组件模板不读它，输入备注触发计数变化时父组件（整张主表）不会重渲染，
// 避免上千行表格每敲一个字就重建全部单元格导致卡顿。
defineProps({
  state: { type: Object, required: true },
  loading: { type: Boolean, default: false }
})
defineEmits(['save'])
</script>
