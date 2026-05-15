import { defineStore } from "pinia";
import { ref, watch } from "vue";
import type { ThemeMode } from "@/types/domain";
import { readStorage, safeLocalStorage, writeStorage } from "@/utils/storage";

interface PerformanceSettings {
  pointBudget: number;
  edlEnabled: boolean;
}

interface ShortcutMapping {
  openFile: string;
  saveFile: string;
  undo: string;
  redo: string;
  fitAll: string;
  resetView: string;
  orbitMode: string;
  panMode: string;
  zoomMode: string;
  boxMode: string;
}

interface SettingsState {
  theme: ThemeMode;
  language: string;
  leftSidebarCollapsed: boolean;
  rightSidebarCollapsed: boolean;
  shortcuts: ShortcutMapping;
  performance: PerformanceSettings;
}

const SETTINGS_STORAGE_KEY = "ccw:settings-store";

function normalizePointBudget(value: unknown): number {
  if (typeof value !== "number" || !Number.isFinite(value)) {
    return 3_000_000;
  }
  return Math.min(50_000_000, Math.max(100_000, Math.round(value)));
}

function normalizePerformance(input: Partial<PerformanceSettings> | undefined): PerformanceSettings {
  return {
    pointBudget: normalizePointBudget(input?.pointBudget),
    edlEnabled: typeof input?.edlEnabled === "boolean" ? input.edlEnabled : true
  };
}

const defaultSettings: SettingsState = {
  theme: "dark",
  language: "zh-CN",
  leftSidebarCollapsed: false,
  rightSidebarCollapsed: false,
  shortcuts: {
    openFile: "mod+o",
    saveFile: "mod+s",
    undo: "mod+z",
    redo: "mod+y",
    fitAll: "f",
    resetView: "r",
    orbitMode: "1",
    panMode: "2",
    zoomMode: "3",
    boxMode: "4"
  },
  performance: {
    pointBudget: 3_000_000,
    edlEnabled: true
  }
};

export const useSettingsStore = defineStore("settings", () => {
  const local = safeLocalStorage();
  const initial = readStorage<SettingsState>(local, SETTINGS_STORAGE_KEY, defaultSettings);

  const theme = ref<ThemeMode>(initial.theme);
  const language = ref(initial.language);
  const leftSidebarCollapsed = ref(initial.leftSidebarCollapsed);
  const rightSidebarCollapsed = ref(initial.rightSidebarCollapsed ?? false);
  const shortcuts = ref<ShortcutMapping>({
    ...defaultSettings.shortcuts,
    ...initial.shortcuts
  });
  const performance = ref<PerformanceSettings>({
    ...normalizePerformance(defaultSettings.performance),
    ...normalizePerformance(initial.performance)
  });

  watch(
    [theme, language, leftSidebarCollapsed, rightSidebarCollapsed, shortcuts, performance],
    () => {
      writeStorage(local, SETTINGS_STORAGE_KEY, {
        theme: theme.value,
        language: language.value,
        leftSidebarCollapsed: leftSidebarCollapsed.value,
        rightSidebarCollapsed: rightSidebarCollapsed.value,
        shortcuts: shortcuts.value,
        performance: performance.value
      });
    },
    { deep: true, immediate: true }
  );

  watch(
    theme,
    (nextTheme) => {
      if (typeof document !== "undefined") {
        document.documentElement.setAttribute("data-theme", nextTheme);
      }
    },
    { immediate: true }
  );

  function toggleTheme(): void {
    theme.value = theme.value === "dark" ? "light" : "dark";
  }

  function toggleLeftSidebar(): void {
    leftSidebarCollapsed.value = !leftSidebarCollapsed.value;
  }

  function toggleRightSidebar(): void {
    rightSidebarCollapsed.value = !rightSidebarCollapsed.value;
  }

  function updatePointBudget(value: number): void {
    performance.value.pointBudget = normalizePointBudget(value);
  }

  return {
    theme,
    language,
    leftSidebarCollapsed,
    rightSidebarCollapsed,
    shortcuts,
    performance,
    toggleTheme,
    toggleLeftSidebar,
    toggleRightSidebar,
    updatePointBudget
  };
});
