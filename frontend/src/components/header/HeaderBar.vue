<template>
  <header class="header-bar">
    <div class="left-zone">
      <div class="logo-box">PC</div>
      <div class="brand-text">PointCloud Web</div>
    </div>

    <div class="center-zone">
      <el-dropdown
        v-for="menu in menus"
        :key="menu.key"
        trigger="click"
        @command="onDropdownCommand"
      >
        <span class="menu-item">
          {{ menu.label }}
          <el-icon><ArrowDown /></el-icon>
        </span>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item
              v-for="item in menu.items"
              :key="item.command"
              :command="item.command"
              :disabled="item.disabled"
              :divided="item.divided"
            >
              <span>{{ item.label }}</span>
              <span class="shortcut">{{ item.shortcut }}</span>
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>

    <div class="right-zone">
      <el-badge :value="userStore.notificationCount" :max="99" class="action-badge">
        <el-button circle size="small" @click="userStore.markNotificationsRead()">
          <el-icon><Bell /></el-icon>
        </el-button>
      </el-badge>

      <el-button circle size="small" @click="settingsStore.toggleTheme()">
        <el-icon v-if="settingsStore.theme === 'dark'"><Sunny /></el-icon>
        <el-icon v-else><Moon /></el-icon>
      </el-button>

      <el-button circle size="small" @click="toggleFullscreen">
        <el-icon><FullScreen /></el-icon>
      </el-button>

      <el-dropdown trigger="click" @command="onDropdownCommand">
        <span class="avatar-entry">
          <el-avatar :size="28" :icon="UserFilled">{{ avatarText }}</el-avatar>
          <span class="username">{{ userStore.displayName }}</span>
        </span>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item v-if="!userStore.loggedIn" command="user:login">登录</el-dropdown-item>
            <template v-else>
              <el-dropdown-item command="user:change-password">修改密码</el-dropdown-item>
              <el-dropdown-item command="user:logout" divided>退出登录</el-dropdown-item>
            </template>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </header>
</template>

<script setup lang="ts">
import { computed } from "vue";
import { ArrowDown, Bell, FullScreen, Moon, Sunny, UserFilled } from "@element-plus/icons-vue";
import { useSettingsStore } from "@/stores/settings";
import { useUserStore } from "@/stores/user";

interface MenuItem {
  label: string;
  command: string;
  shortcut?: string;
  disabled?: boolean;
  divided?: boolean;
}

interface MenuDefinition {
  key: string;
  label: string;
  items: MenuItem[];
}

const emit = defineEmits<{
  (event: "menu-command", command: string): void;
}>();

const settingsStore = useSettingsStore();
const userStore = useUserStore();
const avatarText = computed(() => (userStore.displayName || "U").slice(0, 1).toUpperCase());

function resolveCommandPayload(value: unknown): string | null {
  if (typeof value === "string") {
    return value;
  }
  if (Array.isArray(value)) {
    for (const item of value) {
      if (typeof item === "string") {
        return item;
      }
    }
    return null;
  }
  if (value && typeof value === "object") {
    const command = (value as { command?: unknown }).command;
    if (typeof command === "string") {
      return command;
    }
  }
  return null;
}

function onDropdownCommand(...args: unknown[]): void {
  const command = resolveCommandPayload(args[0]);
  if (!command) {
    console.warn("[HeaderBar] ignore unsupported dropdown command payload:", args);
    return;
  }
  emit("menu-command", command);
}

const menus: MenuDefinition[] = [
  {
    key: "file",
    label: "文件",
    items: [
      { label: "打开文件", command: "file:open", shortcut: "Ctrl+O" },
      { label: "保存", command: "file:save", shortcut: "Ctrl+S" },
      { label: "撤销", command: "edit:undo", shortcut: "Ctrl+Z" },
      { label: "重做", command: "edit:redo", shortcut: "Ctrl+Y" },
      { label: "导出工作区快照", command: "file:save-as" },
      { label: "导出结果", command: "file:export" },
      { label: "退出", command: "file:exit", divided: true }
    ]
  },
  {
    key: "view",
    label: "视图",
    items: [
      { label: "着色：高程", command: "view:shading-elevation" },
      { label: "着色：强度", command: "view:shading-intensity" },
      { label: "着色：RGB", command: "view:shading-rgb" },
      { label: "着色：分类", command: "view:shading-classification" },
      { label: "着色：标量场", command: "view:shading-scalar" },
      { label: "背景：黑", command: "view:bg-black", divided: true },
      { label: "背景：白", command: "view:bg-white" },
      { label: "背景：灰", command: "view:bg-gray" }
    ]
  },
  {
    key: "tool",
    label: "工具",
    items: [
      { label: "统计滤波", command: "tool:statistical-filter" },
      { label: "体素下采样", command: "tool:voxel-downsample" },
      { label: "半径滤波", command: "tool:radius-filter" },
      { label: "区域生长", command: "tool:region-grow", divided: true },
      { label: "欧氏聚类", command: "tool:euclidean-cluster" },
      { label: "平面检测", command: "tool:plane-detect" },
      { label: "ICP精配准", command: "tool:icp", divided: true },
      { label: "特征粗配准", command: "tool:feature-reg" },
      { label: "全局配准", command: "tool:global-reg" }
    ]
  },
  {
    key: "analysis",
    label: "分析",
    items: [
      { label: "测量工具", command: "analysis:measure" },
      { label: "对比分析", command: "analysis:compare" },
      { label: "统计报告", command: "analysis:report" }
    ]
  },
  {
    key: "help",
    label: "帮助",
    items: [
      { label: "在线文档", command: "help:docs" },
      { label: "关于", command: "help:about" }
    ]
  },
  {
    key: "red",
    label: "红色事迹",
    items: [

    ]
  }
];

async function toggleFullscreen(): Promise<void> {
  if (document.fullscreenElement) {
    await document.exitFullscreen();
    return;
  }
  await document.documentElement.requestFullscreen();
}
</script>

<style scoped>
.header-bar {
  display: flex;
  align-items: center;
  height: var(--ccw-header-height);
  background: var(--ccw-color-header);
  color: var(--ccw-color-text);
  border-bottom: 1px solid rgba(148, 163, 184, 0.2);
  padding: 0 12px;
  gap: 12px;
}

.left-zone {
  width: 200px;
  display: flex;
  align-items: center;
  gap: 10px;
}

.logo-box {
  width: 40px;
  height: 40px;
  border-radius: 8px;
  background: linear-gradient(140deg, #2563eb, #0ea5e9);
  display: grid;
  place-items: center;
  font-size: 14px;
  font-weight: 700;
  color: #ffffff;
}

.brand-text {
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.3px;
}

.center-zone {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.menu-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: #e2e8f0;
  font-size: 13px;
  cursor: pointer;
  padding: 6px 8px;
  border-radius: 6px;
}

.menu-item:hover {
  background: rgba(64, 158, 255, 0.14);
}

.right-zone {
  width: 240px;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.action-badge {
  display: inline-flex;
}

.avatar-entry {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 2px 6px;
  border-radius: 14px;
  cursor: pointer;
  color: #e2e8f0;
}

.avatar-entry:hover {
  background: rgba(148, 163, 184, 0.2);
}

.username {
  max-width: 90px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
}

.shortcut {
  margin-left: 20px;
  color: #94a3b8;
  font-size: 12px;
}
</style>
