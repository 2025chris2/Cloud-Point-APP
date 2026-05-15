<template>
  <el-card class="legacy-card" shadow="never">
    <template #header>
      <span>Render Panel (Legacy)</span>
    </template>
    <el-empty description="该面板已并入右侧“属性”与视口控制" />
  </el-card>
</template>

<script setup lang="ts">
</script>

<style scoped>
.legacy-card {
  background: var(--ccw-color-panel);
}
</style>
