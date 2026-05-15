<template>
  <el-card class="legacy-card" shadow="never">
    <template #header>
      <span>Toolbar (Legacy)</span>
    </template>
    <el-empty description="该工具栏已并入顶部 HeaderBar" />
  </el-card>
</template>

<script setup lang="ts">
</script>

<style scoped>
.legacy-card {
  background: var(--ccw-color-panel);
}
</style>
