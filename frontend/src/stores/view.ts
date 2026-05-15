import { computed, ref, watch } from "vue";
import { defineStore } from "pinia";
import type { NavigationMode, ShadingMode, Vec3, ViewLayoutMode } from "@/types/domain";
import { readStorage, safeSessionStorage, writeStorage } from "@/utils/storage";

interface ViewSession {
  navigationMode: NavigationMode;
  background: "black" | "white" | "gray";
  shadingMode: ShadingMode;
  layoutMode: ViewLayoutMode;
  camera: {
    position: Vec3;
    target: Vec3;
    up: Vec3;
  };
}

const VIEW_STORAGE_KEY = "ccw:view-store";
const defaultSession: ViewSession = {
  navigationMode: "orbit",
  background: "black",
  shadingMode: "rgb",
  layoutMode: "single",
  camera: {
    position: { x: 0, y: 0, z: 80 },
    target: { x: 0, y: 0, z: 0 },
    up: { x: 0, y: 1, z: 0 }
  }
};

function loadUrlOverrides(session: ViewSession): ViewSession {
  if (typeof window === "undefined") {
    return session;
  }

  const params = new URLSearchParams(window.location.search);
  const mode = params.get("nav");
  const bg = params.get("bg");
  const layout = params.get("layout");

  if (mode === "orbit" || mode === "pan" || mode === "zoom" || mode === "box") {
    session.navigationMode = mode;
  }
  if (bg === "black" || bg === "white" || bg === "gray") {
    session.background = bg;
  }
  if (layout === "single" || layout === "double" || layout === "quad") {
    session.layoutMode = layout;
  }
  return session;
}

export const useViewStore = defineStore("view", () => {
  const sessionStorage = safeSessionStorage();
  const persisted = readStorage<ViewSession>(sessionStorage, VIEW_STORAGE_KEY, defaultSession);
  const initial = loadUrlOverrides({ ...persisted });

  const navigationMode = ref<NavigationMode>(initial.navigationMode);
  const background = ref<"black" | "white" | "gray">(initial.background);
  const shadingMode = ref<ShadingMode>(initial.shadingMode);
  const layoutMode = ref<ViewLayoutMode>(initial.layoutMode);
  const camera = ref(initial.camera);
  const hoverCoord = ref<Vec3 | null>(null);
  const fps = ref(0);

  const modeLabel = computed(() => {
    const mapping: Record<NavigationMode, string> = {
      orbit: "旋转模式",
      pan: "平移模式",
      zoom: "缩放模式",
      box: "框选模式"
    };
    return mapping[navigationMode.value];
  });

  watch(
    [navigationMode, background, shadingMode, layoutMode, camera],
    () => {
      writeStorage(sessionStorage, VIEW_STORAGE_KEY, {
        navigationMode: navigationMode.value,
        background: background.value,
        shadingMode: shadingMode.value,
        layoutMode: layoutMode.value,
        camera: camera.value
      });
    },
    { deep: true, immediate: true }
  );

  watch(
    [navigationMode, background, layoutMode],
    () => {
      if (typeof window === "undefined") {
        return;
      }
      const params = new URLSearchParams(window.location.search);
      params.set("nav", navigationMode.value);
      params.set("bg", background.value);
      params.set("layout", layoutMode.value);
      const target = `${window.location.pathname}?${params.toString()}`;
      window.history.replaceState({}, "", target);
    },
    { immediate: true }
  );

  function setNavigationMode(mode: NavigationMode): void {
    navigationMode.value = mode;
  }

  function setBackground(value: "black" | "white" | "gray"): void {
    background.value = value;
  }

  function setLayoutMode(value: ViewLayoutMode): void {
    layoutMode.value = value;
  }

  function setShadingMode(mode: ShadingMode): void {
    shadingMode.value = mode;
  }

  function setHoverCoord(coord: Vec3 | null): void {
    hoverCoord.value = coord;
  }

  function setFPS(value: number): void {
    fps.value = value;
  }

  function updateCamera(nextCamera: ViewSession["camera"]): void {
    camera.value = nextCamera;
  }

  function resetView(): void {
    camera.value = defaultSession.camera;
  }

  return {
    navigationMode,
    background,
    shadingMode,
    layoutMode,
    camera,
    hoverCoord,
    fps,
    modeLabel,
    setNavigationMode,
    setBackground,
    setLayoutMode,
    setShadingMode,
    setHoverCoord,
    setFPS,
    updateCamera,
    resetView
  };
});
