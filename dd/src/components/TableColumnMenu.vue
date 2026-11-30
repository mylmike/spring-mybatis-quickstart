<template>
  <Teleport to="body">
    <div
      v-if="show"
      class="tcm-menu"
      :style="{ left: x + 'px', top: y + 'px' }"
      @mousedown.stop
      @contextmenu.prevent
    >
    <div class="tcm-head">
      <span>显示列（取消勾选即隐藏）</span>
      <span class="tcm-ops">
        <el-button link size="small" type="primary" @click="emit('all', true)">全选</el-button>
        <el-button link size="small" type="primary" @click="emit('all', false)">全不选</el-button>
      </span>
    </div>
    <div class="tcm-body">
      <div v-for="c in cols" :key="c.key" class="tcm-item">
        <el-checkbox
          :model-value="visibility[c.key] !== false"
          @change="(v) => emit('visible', c.key, v)"
        >{{ c.label }}</el-checkbox>
        <span class="tcm-fixed">
          <el-checkbox
            :model-value="!!fixed[c.key]"
            title="冻结该列（默认左侧；可切换左/右）"
            @change="(v) => emit('freeze', c.key, v)"
          >冻结</el-checkbox>
          <el-radio-group
            v-if="fixed[c.key]"
            :model-value="fixed[c.key]"
            size="small"
            @change="(v) => emit('freeze-side', c.key, v)"
          >
            <el-radio-button label="left">左</el-radio-button>
            <el-radio-button label="right">右</el-radio-button>
          </el-radio-group>
        </span>
      </div>
    </div>
    <div class="tcm-foot">
      <el-button size="small" @click="emit('reset')">恢复默认</el-button>
      <el-button size="small" type="primary" @click="emit('close')">关闭</el-button>
    </div>
    </div>
  </Teleport>
</template>

<script setup>
defineProps({
  show: { type: Boolean, default: false },
  x: { type: Number, default: 0 },
  y: { type: Number, default: 0 },
  cols: { type: Array, default: () => [] },
  visibility: { type: Object, default: () => ({}) },
  fixed: { type: Object, default: () => ({}) }
})
const emit = defineEmits(['visible', 'all', 'freeze', 'freeze-side', 'reset', 'close'])
</script>

<style scoped>
.tcm-menu {
  position: fixed;
  z-index: 3000;
  min-width: 268px;
  max-height: 440px;
  display: flex;
  flex-direction: column;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.16);
  overflow: hidden;
  font-size: 13px;
  color: #303133;
}
.tcm-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 12px;
  font-size: 12px;
  font-weight: 600;
  background: #f5f7fa;
  border-bottom: 1px solid #ebeef5;
}
.tcm-ops {
  display: inline-flex;
  gap: 2px;
}
.tcm-body {
  flex: 1;
  overflow-y: auto;
  padding: 6px 12px;
}
.tcm-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 0;
  cursor: pointer;
}
.tcm-item:hover {
  background: #f5f7fa;
}
.tcm-fixed {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}
.tcm-foot {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  padding: 6px 12px;
  border-top: 1px solid #ebeef5;
}
</style>
