<template>
  <footer class="footer-bar">
    <div class="left-zone">
      <transition name="mode-fade" mode="out-in">
        <span :key="viewStore.modeLabel" class="mode-text">{{ viewStore.modeLabel }}</span>
      </transition>
    </div>

    <div class="center-zone mono">
      X: {{ xText }}&nbsp;&nbsp;Y: {{ yText }}&nbsp;&nbsp;Z: {{ zText }}
    </div>

    <div class="right-zone">
      <span class="network-dot" :class="networkClass"></span>
      <span class="meta-text">v1.0.0</span>
      <span class="meta-text">© 2026 CloudCompare Web</span>
    </div>
  </footer>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { useTaskStore } from "@/stores/task";
import { useViewStore } from "@/stores/view";
import { formatCoord } from "@/utils/number";

const viewStore = useViewStore();
const taskStore = useTaskStore();
const online = ref(typeof navigator !== "undefined" ? navigator.onLine : true);

const networkClass = computed(() => {
  if (!online.value) {
    return "net-red";
  }
  if (taskStore.runningTasks.length > 0) {
    return "net-yellow";
  }
  return "net-green";
});
const xText = computed(() => formatCoord(viewStore.hoverCoord?.x ?? null));
const yText = computed(() => formatCoord(viewStore.hoverCoord?.y ?? null));
const zText = computed(() => formatCoord(viewStore.hoverCoord?.z ?? null));

const toOnline = (): void => {
  online.value = true;
};
const toOffline = (): void => {
  online.value = false;
};

onMounted(() => {
  window.addEventListener("online", toOnline);
  window.addEventListener("offline", toOffline);
});

onBeforeUnmount(() => {
  window.removeEventListener("online", toOnline);
  window.removeEventListener("offline", toOffline);
});
</script>

<style scoped>
.footer-bar {
  height: var(--ccw-footer-height);
  background: var(--ccw-color-footer);
  color: #cbd5e1;
  display: grid;
  grid-template-columns: 150px minmax(0, 1fr) 200px;
  align-items: center;
  border-top: 1px solid rgba(148, 163, 184, 0.2);
}

.left-zone {
  padding: 0 10px;
  font-size: 12px;
}

.mode-text {
  color: #93c5fd;
}

.center-zone {
  text-align: center;
  font-size: 12px;
  color: #e2e8f0;
}

.right-zone {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  padding-right: 10px;
  min-width: 0;
}

.network-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  display: inline-block;
}

.net-green {
  background: var(--ccw-color-success);
}

.net-yellow {
  background: var(--ccw-color-warning);
}

.net-red {
  background: var(--ccw-color-danger);
}

.meta-text {
  font-size: 11px;
  color: #94a3b8;
  white-space: nowrap;
}

.mode-fade-enter-active,
.mode-fade-leave-active {
  transition: opacity 0.2s ease;
}

.mode-fade-enter-from,
.mode-fade-leave-to {
  opacity: 0;
}
</style>
