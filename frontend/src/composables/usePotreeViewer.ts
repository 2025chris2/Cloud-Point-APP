import { onBeforeUnmount, ref, shallowRef, type Ref } from "vue";
import type { NavigationMode } from "@/types/domain";

export interface PotreeViewerOptions {
  pointBudget: number;
  fov: number;
  edlEnabled: boolean;
  background: string;
  controls?: NavigationMode;
}

const MIN_CONTAINER_SIZE = 2;

function normalizePointBudget(value: number): number {
  if (!Number.isFinite(value)) {
    return 3_000_000;
  }
  const rounded = Math.round(value);
  return Math.min(50_000_000, Math.max(100_000, rounded));
}

export function usePotreeViewer(container: Ref<HTMLDivElement | null>) {
  const viewer = shallowRef<any>(null);
  const ready = ref(false);
  const error = ref("");
  let visibilityHandler: (() => void) | null = null;

  function toSafeDimension(value: unknown, min = 1): number {
    const numeric = Number(value);
    if (!Number.isFinite(numeric)) {
      return min;
    }
    return Math.max(min, Math.floor(numeric));
  }

  function installRenderGuards(currentViewer: any): void {
    if (!currentViewer || currentViewer.__ccwRenderGuardsInstalled) {
      return;
    }
    currentViewer.__ccwRenderGuardsInstalled = true;

    const renderer = currentViewer.renderer;
    if (renderer?.setSize && !renderer.__ccwSetSizeGuardInstalled) {
      const rawSetSize = renderer.setSize.bind(renderer);
      renderer.setSize = (width: number, height: number, updateStyle?: boolean) => {
        const safeWidth = toSafeDimension(width, 1);
        const safeHeight = toSafeDimension(height, 1);
        return rawSetSize(safeWidth, safeHeight, updateStyle);
      };
      renderer.__ccwSetSizeGuardInstalled = true;
    }

    if (typeof currentViewer.getPRenderer === "function" && !currentViewer.__ccwGetPRendererGuardInstalled) {
      const rawGetPRenderer = currentViewer.getPRenderer.bind(currentViewer);
      currentViewer.getPRenderer = (...args: any[]) => {
        const pRenderer = rawGetPRenderer(...args);
        if (pRenderer && typeof pRenderer.resize === "function" && !pRenderer.__ccwResizeGuardInstalled) {
          const rawResize = pRenderer.resize.bind(pRenderer);
          pRenderer.resize = (width: number, height: number) => {
            const safeWidth = toSafeDimension(width, 1);
            const safeHeight = toSafeDimension(height, 1);
            return rawResize(safeWidth, safeHeight);
          };
          pRenderer.__ccwResizeGuardInstalled = true;
        }
        return pRenderer;
      };
      currentViewer.__ccwGetPRendererGuardInstalled = true;
    }

    if (typeof currentViewer.renderDefault === "function" && !currentViewer.__ccwRenderDefaultGuardInstalled) {
      const rawRenderDefault = currentViewer.renderDefault.bind(currentViewer);
      currentViewer.renderDefault = (...args: any[]) => {
        const width = Number(currentViewer.renderArea?.clientWidth ?? 0);
        const height = Number(currentViewer.renderArea?.clientHeight ?? 0);
        const valid = Number.isFinite(width) && Number.isFinite(height) && width >= MIN_CONTAINER_SIZE && height >= MIN_CONTAINER_SIZE;

        if (!valid) {
          currentViewer.renderer?.setSize?.(1, 1);
          return;
        }

        return rawRenderDefault(...args);
      };
      currentViewer.__ccwRenderDefaultGuardInstalled = true;
    }
  }

  function getContainerSize(): { width: number; height: number } {
    const element = container.value;
    if (!element) {
      return { width: 0, height: 0 };
    }
    return {
      width: Math.max(0, Math.floor(element.clientWidth)),
      height: Math.max(0, Math.floor(element.clientHeight))
    };
  }

  function hasUsableContainerSize(): boolean {
    const { width, height } = getContainerSize();
    return width >= MIN_CONTAINER_SIZE && height >= MIN_CONTAINER_SIZE;
  }

  async function waitForContainerReady(timeoutMs = 3000): Promise<boolean> {
    if (hasUsableContainerSize()) {
      return true;
    }

    return new Promise<boolean>((resolve) => {
      const deadline = Date.now() + timeoutMs;

      const tick = (): void => {
        if (hasUsableContainerSize()) {
          resolve(true);
          return;
        }
        if (Date.now() >= deadline) {
          resolve(false);
          return;
        }
        window.requestAnimationFrame(tick);
      };

      window.requestAnimationFrame(tick);
    });
  }

  function syncViewerSize(): void {
    const currentViewer = viewer.value;
    const { width, height } = getContainerSize();
    if (!currentViewer || width < 1 || height < 1) {
      return;
    }

    const safeWidth = Math.max(1, width);
    const safeHeight = Math.max(1, height);
    const ratio = Math.min(window.devicePixelRatio || 1, 2);

    try {
      currentViewer.setSize?.(safeWidth, safeHeight);
    } catch {
      // no-op
    }

    const renderer = currentViewer.renderer ?? currentViewer.pRenderer?.renderer ?? currentViewer.edlRenderer?.renderer ?? null;
    if (renderer) {
      renderer.setPixelRatio?.(ratio);
      renderer.setSize?.(safeWidth, safeHeight, false);
    }

    const camera = currentViewer.scene?.cameraP;
    if (camera) {
      camera.aspect = safeWidth / Math.max(safeHeight, 1);
      camera.updateProjectionMatrix?.();
    }
  }

  function applyPageVisibilityState(): void {
    if (typeof document === "undefined") {
      return;
    }

    const currentViewer = viewer.value;
    if (!currentViewer) {
      return;
    }

    const hidden = document.hidden;
    currentViewer.setFreeze?.(hidden);

    if (!hidden) {
      syncViewerSize();
    }
  }

  function bindVisibilityHandler(): void {
    if (visibilityHandler || typeof document === "undefined") {
      return;
    }

    visibilityHandler = () => {
      applyPageVisibilityState();
    };

    document.addEventListener("visibilitychange", visibilityHandler);
    window.addEventListener("pageshow", visibilityHandler);
    window.addEventListener("pagehide", visibilityHandler);
    applyPageVisibilityState();
  }

  function unbindVisibilityHandler(): void {
    if (!visibilityHandler) {
      return;
    }

    document.removeEventListener("visibilitychange", visibilityHandler);
    window.removeEventListener("pageshow", visibilityHandler);
    window.removeEventListener("pagehide", visibilityHandler);
    visibilityHandler = null;
  }

  async function init(options: PotreeViewerOptions): Promise<void> {
    if (!container.value) {
      return;
    }
    if (!window.Potree) {
      error.value = "Potree script not found. Please load potree.js first.";
      ready.value = false;
      return;
    }

    const containerReady = await waitForContainerReady();
    if (!containerReady || !container.value) {
      error.value = "Viewer container size is not ready. Please retry.";
      ready.value = false;
      return;
    }

    try {
      const Potree = window.Potree;
      viewer.value = new Potree.Viewer(container.value);
      installRenderGuards(viewer.value);

      if (viewer.value.setEDLEnabled) {
        viewer.value.setEDLEnabled(options.edlEnabled);
      }
      if (viewer.value.setFOV) {
        viewer.value.setFOV(options.fov);
      }
      setPointBudget(options.pointBudget);
      if (viewer.value.setBackground) {
        viewer.value.setBackground(options.background);
      }
      setNavigationMode(options.controls ?? "orbit");
      bindVisibilityHandler();
      syncViewerSize();

      ready.value = true;
      error.value = "";
    } catch (err) {
      ready.value = false;
      error.value = err instanceof Error ? err.message : "Potree init failed.";
    }
  }

  function setNavigationMode(mode: NavigationMode): void {
    if (!viewer.value) {
      return;
    }
    const controlsMap: Partial<Record<NavigationMode, any>> = {
      orbit: viewer.value.orbitControls,
      pan: viewer.value.earthControls,
      zoom: viewer.value.orbitControls,
      box: viewer.value.orbitControls
    };
    if (viewer.value.controls && controlsMap[mode]) {
      viewer.value.controls = controlsMap[mode];
    } else if (viewer.value.setControls && controlsMap[mode]) {
      viewer.value.setControls(controlsMap[mode]);
    }
  }

  function fitAll(): void {
    viewer.value?.fitToScreen?.();
  }

  function resetView(): void {
    if (viewer.value?.scene?.view?.position && viewer.value?.scene?.view?.lookAt) {
      viewer.value.scene.view.position.set(0, 0, 80);
      viewer.value.scene.view.lookAt(0, 0, 0);
    }
  }

  function setBackground(color: string): void {
    if (!viewer.value) {
      return;
    }
    viewer.value.setBackground?.(color);
  }

  function setPointBudget(value: number): void {
    if (!viewer.value) {
      return;
    }
    const budget = normalizePointBudget(value);
    if (viewer.value.setPointBudget) {
      viewer.value.setPointBudget(budget);
      return;
    }
    viewer.value.pointBudget = budget;
  }

  onBeforeUnmount(() => {
    unbindVisibilityHandler();
    viewer.value?.dispose?.();
    viewer.value = null;
    ready.value = false;
  });

  return {
    viewer,
    ready,
    error,
    init,
    syncViewerSize,
    setNavigationMode,
    fitAll,
    resetView,
    setBackground,
    setPointBudget
  };
}
