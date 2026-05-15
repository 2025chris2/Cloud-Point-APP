<template>
  <el-card class="legacy-card" shadow="never">
    <template #header>
      <span>Viewer Panel (Legacy)</span>
    </template>
    <el-empty description="该视图面板已由中心 PointCloudViewport 替代" />
  </el-card>
</template>

<script setup lang="ts">
</script>

<style scoped>
.legacy-card {
  background: var(--ccw-color-panel);
}
</style>
