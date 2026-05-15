<template>
  <el-card class="legacy-card" shadow="never">
    <template #header>
      <span>Task Queue (Legacy)</span>
    </template>
    <el-empty description="该面板已并入底部状态栏与任务队列" />
  </el-card>
</template>

<script setup lang="ts">
</script>

<style scoped>
.legacy-card {
  background: var(--ccw-color-panel);
}
</style>
