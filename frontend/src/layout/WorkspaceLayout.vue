<template>
  <div class="workspace-shell">
    <HeaderBar @menu-command="handleMenuCommand" />
    <div class="workspace-body" :style="bodyStyle">
      <LeftSidebar />
      <PointCloudViewport />
      <RightSidebar v-if="showRightSidebar" />
    </div>
    <FooterBar />
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import HeaderBar from "@/components/header/HeaderBar.vue";
import LeftSidebar from "@/components/left/LeftSidebar.vue";
import PointCloudViewport from "@/components/center/PointCloudViewport.vue";
import RightSidebar from "@/components/right/RightSidebar.vue";
import FooterBar from "@/components/footer/FooterBar.vue";
import { useSettingsStore } from "@/stores/settings";
import { useProjectStore } from "@/stores/project";
import { useTaskStore } from "@/stores/task";
import { useUserStore } from "@/stores/user";
import { useViewStore } from "@/stores/view";
import { useKeyboardShortcuts } from "@/composables/useKeyboardShortcuts";
import { logout } from "@/services/auth";

const settingsStore = useSettingsStore();
const projectStore = useProjectStore();
const taskStore = useTaskStore();
const userStore = useUserStore();
const viewStore = useViewStore();
const viewportWidth = ref(typeof window === "undefined" ? 1440 : window.innerWidth);

useKeyboardShortcuts();

const showRightSidebar = computed(() => viewportWidth.value >= 900);

const bodyStyle = computed(() => ({
  gridTemplateColumns: `${leftWidth.value} minmax(0, 1fr) ${showRightSidebar.value ? rightWidth.value : "0px"}`
}));

const leftWidth = computed(() => {
  if (viewportWidth.value < 900) {
    return "var(--ccw-left-width-collapsed)";
  }
  return settingsStore.leftSidebarCollapsed ? "var(--ccw-left-width-collapsed)" : "var(--ccw-left-width)";
});

const rightWidth = computed(() => {
  if (settingsStore.rightSidebarCollapsed) {
    return "var(--ccw-right-width-collapsed)";
  }
  if (viewportWidth.value < 1200) {
    return "240px";
  }
  return "var(--ccw-right-width)";
});

const resizeHandler = (): void => {
  viewportWidth.value = window.innerWidth;
};

onMounted(() => {
  window.addEventListener("resize", resizeHandler);
  if (!userStore.loggedIn) {
    return;
  }
  void projectStore.bootstrapWorkspace();
  void taskStore.refreshFromBackend();
});

onBeforeUnmount(() => {
  window.removeEventListener("resize", resizeHandler);
});

function runAlgorithmFromMenu(command: string): void {
  const mapping: Record<string, string> = {
    "tool:statistical-filter": "statistical_filter",
    "tool:voxel-downsample": "voxel_downsample",
    "tool:radius-filter": "radius_filter",
    "tool:region-grow": "region_growing",
    "tool:euclidean-cluster": "euclidean_cluster",
    "tool:plane-detect": "plane_detect",
    "tool:icp": "icp_registration",
    "tool:feature-reg": "feature_registration",
    "tool:global-reg": "global_registration",
    "tool:reconstruct": "poisson_reconstruction"
  };
  const mapped = mapping[command];
  if (!mapped) {
    return;
  }
  window.dispatchEvent(new CustomEvent("ccw:run-algo", { detail: mapped }));
}

function applyShadingMode(mode: "elevation" | "intensity" | "rgb" | "classification" | "scalar"): void {
  viewStore.setShadingMode(mode);
  projectStore.updateSelectedRender({ shadingMode: mode });
}

function resolveMenuCommand(input: unknown): string | null {
  if (typeof input === "string") {
    return input;
  }
  if (Array.isArray(input)) {
    for (const item of input) {
      if (typeof item === "string") {
        return item;
      }
    }
    return null;
  }
  if (input && typeof input === "object") {
    const maybeCommand = (input as { command?: unknown }).command;
    if (typeof maybeCommand === "string") {
      return maybeCommand;
    }
  }
  return null;
}

async function handleMenuCommand(rawCommand: unknown): Promise<void> {
  const command = resolveMenuCommand(rawCommand);
  if (!command) {
    projectStore.pushLog("warning", `收到无法识别的菜单命令: ${String(rawCommand)}`);
    console.warn("[WorkspaceLayout] unsupported menu-command payload:", rawCommand);
    return;
  }

  try {
    switch (command) {
    case "file:open":
      window.dispatchEvent(new CustomEvent("ccw:open-file"));
      return;
    case "file:save":
      projectStore.saveProjectSnapshot();
      return;
    case "file:save-as":
      projectStore.exportSnapshotFile();
      return;
    case "file:export":
      projectStore.downloadSelectedDataset();
      return;
    case "edit:undo":
      await projectStore.undo();
      return;
    case "edit:redo":
      await projectStore.redo();
      return;
    case "file:exit":
      projectStore.pushLog("warning", "收到退出请求：Web 环境不执行窗口关闭");
      return;
    case "view:bg-black":
      viewStore.setBackground("black");
      return;
    case "view:bg-white":
      viewStore.setBackground("white");
      return;
    case "view:bg-gray":
      viewStore.setBackground("gray");
      return;
    case "view:shading-elevation":
      applyShadingMode("elevation");
      return;
    case "view:shading-intensity":
      applyShadingMode("intensity");
      return;
    case "view:shading-rgb":
      applyShadingMode("rgb");
      return;
    case "view:shading-classification":
      applyShadingMode("classification");
      return;
    case "view:shading-scalar":
      applyShadingMode("scalar");
      return;
    case "analysis:measure":
      window.dispatchEvent(new CustomEvent("ccw:toggle-measure-panel"));
      return;
    case "analysis:compare":
      window.dispatchEvent(new CustomEvent("ccw:analysis-compare"));
      return;
    case "analysis:report":
      window.dispatchEvent(new CustomEvent("ccw:analysis-report"));
      return;
    case "help:docs":
      await ElMessageBox.alert("请查看项目根目录 README.md / PROJECT_OVERVIEW.md", "帮助", {
        confirmButtonText: "知道了"
      });
      return;
    case "help:about":
      projectStore.pushLog("info", "CloudCompare Web v1.0.0");
      await ElMessageBox.alert("CloudCompare Web\nFrontend + Spring Boot Backend + Potree", "关于", {
        confirmButtonText: "知道了"
      });
      return;
    case "user:login":
      userStore.logout();
      ElMessage.info("请先登录");
      return;
    case "user:change-password":
      userStore.openChangePasswordPage();
      return;
    case "user:logout":
      try {
        await logout();
      } catch {
        // Ignore backend logout failure and clear client state anyway.
      } finally {
        userStore.logout();
      }
      ElMessage.success("已退出登录");
      return;
    default:
      if (command.startsWith("tool:")) {
        runAlgorithmFromMenu(command);
        return;
      }
      projectStore.pushLog("info", `菜单命令触发: ${command}`);
    }
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    projectStore.pushLog("error", `菜单命令执行失败: ${command} - ${message}`);
    console.error("[WorkspaceLayout] handleMenuCommand failed:", command, error);
  }
}
</script>

<style scoped>
.workspace-shell {
  display: grid;
  grid-template-rows: var(--ccw-header-height) minmax(0, 1fr) var(--ccw-footer-height);
  width: 100%;
  height: 100%;
  background: var(--ccw-color-workspace);
}

.workspace-body {
  display: grid;
  min-height: 0;
  overflow: hidden;
}
</style>
