<template>
  <main
    class="viewport-main"
    @mousemove="handleMouseMove"
    @mouseleave="viewStore.setHoverCoord(null)"
    @dblclick="handleDoubleClick"
    @touchstart.passive="handleTouchStart"
    @touchmove.passive="handleTouchMove"
    @wheel.passive="handleWheel"
  >
    <div ref="potreeContainer" class="potree-layer"></div>
    <canvas ref="auxCanvas" class="aux-layer"></canvas>
    <div
      v-if="viewStore.navigationMode === 'box'"
      class="box-select-layer"
      @mousedown.left.prevent.stop="startBoxSelection"
      @mousemove.prevent.stop="updateBoxSelection"
      @mouseup.left.prevent.stop="finishBoxSelection"
      @mouseleave="cancelBoxSelection"
    ></div>
    <div v-if="boxSelecting" class="box-select-rect" :style="boxRectStyle"></div>

    <div class="hud-layer">
      <div class="hud-card">
        <div>FPS: {{ viewStore.fps }}</div>
        <div>点数: {{ formatPointCount(hudPointCount) }}</div>
        <div>比例尺: {{ hudScaleText }}</div>
        <div class="hud-scale-bar"><span></span></div>
      </div>
      <div class="compass">N</div>
    </div>

    <div v-if="measurePanelVisible" class="measure-panel">
      <div class="measure-panel-title">测量工具</div>
      <div class="measure-panel-actions">
        <el-button size="small" type="primary" @click="handleAddMeasure">添加测距</el-button>
        <el-button size="small" @click="handleCloseMeasure">关闭测距</el-button>
      </div>
    </div>

    <div v-if="potreeError" class="viewer-warning">
      {{ potreeError }}
    </div>
  </main>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from "vue";
import * as THREE from "three";
import { ElMessage } from "element-plus";
import { usePotreeViewer } from "@/composables/usePotreeViewer";
import { useProjectStore } from "@/stores/project";
import { useSettingsStore } from "@/stores/settings";
import { useViewStore } from "@/stores/view";
import type { NavigationMode, SceneNode } from "@/types/domain";
import { formatPointCount } from "@/utils/number";

type PresetView = "front" | "back" | "left" | "right" | "top" | "bottom";
type PointCloudRange = {
  x: [number, number];
  y: [number, number];
  z: [number, number];
};
const RANGE_ABS_LIMIT = 1e15;
const STATS_SYNC_INTERVAL_MS = 500;
const STATS_SYNC_MAX_ATTEMPTS = 36;
const MIN_RENDER_SIZE = 2;

const potreeContainer = ref<HTMLDivElement | null>(null);
const auxCanvas = ref<HTMLCanvasElement | null>(null);

const settingsStore = useSettingsStore();
const viewStore = useViewStore();
const projectStore = useProjectStore();

const { viewer, error, init, syncViewerSize, setBackground, setNavigationMode, fitAll, resetView, setPointBudget } = usePotreeViewer(
  potreeContainer
);
const potreeError = computed(() => error.value);
const boxSelecting = ref(false);
const boxStart = ref<{ x: number; y: number } | null>(null);
const boxCurrent = ref<{ x: number; y: number } | null>(null);
const loadedDatasetId = ref<number | null>(null);
const rgbFallbackDatasetId = ref<number | null>(null);
const previewLoadSeq = ref(0);
const activePointCloud = shallowRef<any | null>(null);
const lastShadingLogKey = ref("");
const measurePanelVisible = ref(false);
const activeCloudPointCount = ref<number | null>(null);
const hudScaleText = ref("1 : 500");
const hudPointCount = computed(() => {
  if (activeCloudPointCount.value !== null) {
    return Math.max(0, Math.round(activeCloudPointCount.value));
  }
  const selectedPointCount = projectStore.selectedNode?.pointCount;
  if (typeof selectedPointCount === "number" && Number.isFinite(selectedPointCount)) {
    return Math.max(0, Math.round(selectedPointCount));
  }
  return Math.max(0, Math.round(projectStore.totalPointCount));
});
const boxRectStyle = computed(() => {
  if (!boxStart.value || !boxCurrent.value) {
    return {};
  }
  const left = Math.min(boxStart.value.x, boxCurrent.value.x);
  const top = Math.min(boxStart.value.y, boxCurrent.value.y);
  const width = Math.abs(boxCurrent.value.x - boxStart.value.x);
  const height = Math.abs(boxCurrent.value.y - boxStart.value.y);
  return {
    left: `${left}px`,
    top: `${top}px`,
    width: `${width}px`,
    height: `${height}px`
  };
});

let renderer: any | null = null;
let overlayScene: any | null = null;
let overlayCamera: any | null = null;
let frameId = 0;
let previousFrameTime = 0;
let statsSyncTimer: number | null = null;
let statsSyncAttempts = 0;
let statsSyncDatasetId: number | null = null;
let containerResizeObserver: ResizeObserver | null = null;

function normalizedPointBudget(value: number): number {
  if (!Number.isFinite(value)) {
    return 3_000_000;
  }
  return Math.min(50_000_000, Math.max(100_000, Math.round(value)));
}

function getCurrentPointCloud(): any | null {
  if (activePointCloud.value) {
    return activePointCloud.value;
  }
  const list = viewer.value?.scene?.pointclouds;
  if (!Array.isArray(list) || list.length === 0) {
    return null;
  }
  return list[list.length - 1] ?? null;
}

function toSafeNumber(value: unknown): number | null {
  const num = Number(value);
  if (!Number.isFinite(num) || Math.abs(num) > RANGE_ABS_LIMIT) {
    return null;
  }
  return num;
}

function resolvePointCount(pointCloud: any): number | null {
  const candidates: number[] = [];
  const pushCandidate = (candidate: unknown): void => {
    const value = Number(candidate);
    if (!Number.isFinite(value) || value < 0) {
      return;
    }
    candidates.push(Math.round(value));
  };

  pushCandidate(pointCloud?.pcoGeometry?.pointCount);
  pushCandidate(pointCloud?.pcoGeometry?.numPoints);
  pushCandidate(pointCloud?.numPoints);
  pushCandidate(pointCloud?.pcoGeometry?.points);
  pushCandidate(pointCloud?.pcoGeometry?.root?.numPoints);
  pushCandidate(pointCloud?.root?.numPoints);
  pushCandidate(pointCloud?.root?.geometryNode?.numPoints);
  pushCandidate(pointCloud?.numVisiblePoints);

  const geometryNodes = pointCloud?.pcoGeometry?.nodes;
  if (geometryNodes && typeof geometryNodes === "object") {
    let sumFromNodes = 0;
    for (const node of Object.values(geometryNodes as Record<string, any>)) {
      const numPoints = Number((node as any)?.numPoints);
      if (Number.isFinite(numPoints) && numPoints > 0) {
        sumFromNodes += numPoints;
      }
    }
    if (sumFromNodes > 0) {
      pushCandidate(sumFromNodes);
    }
  }

  const visibleNodes = Array.isArray(pointCloud?.visibleNodes) ? (pointCloud.visibleNodes as any[]) : [];
  if (visibleNodes.length > 0) {
    let sumFromVisibleNodes = 0;
    let sumFromGeometryBuffers = 0;
    for (const node of visibleNodes) {
      const getterValue = typeof node?.getNumPoints === "function" ? Number(node.getNumPoints()) : Number(node?.geometryNode?.numPoints);
      if (Number.isFinite(getterValue) && getterValue > 0) {
        sumFromVisibleNodes += getterValue;
      }
      const positionCount = Number(node?.sceneNode?.geometry?.attributes?.position?.count);
      if (Number.isFinite(positionCount) && positionCount > 0) {
        sumFromGeometryBuffers += positionCount;
      }
    }
    if (sumFromVisibleNodes > 0) {
      pushCandidate(sumFromVisibleNodes);
    }
    if (sumFromGeometryBuffers > 0) {
      pushCandidate(sumFromGeometryBuffers);
    }
  }

  if (candidates.length === 0) {
    return 0;
  }
  let maxValue = 0;
  for (const value of candidates) {
    if (value > maxValue) {
      maxValue = value;
    }
  }
  return maxValue;
}

function stopStatsSyncTimer(): void {
  if (statsSyncTimer !== null) {
    window.clearInterval(statsSyncTimer);
    statsSyncTimer = null;
  }
  statsSyncAttempts = 0;
  statsSyncDatasetId = null;
}

function syncRuntimeStats(datasetId: number, pointCloud: any): number {
  const pointCount = resolvePointCount(pointCloud) ?? 0;
  const range = resolvePointCloudRange(pointCloud);
  activeCloudPointCount.value = pointCount;
  projectStore.updateDatasetRuntimeStats(datasetId, {
    pointCount,
    range
  });
  return pointCount;
}

function startStatsSync(datasetId: number): void {
  stopStatsSyncTimer();
  statsSyncDatasetId = datasetId;

  const tick = (): void => {
    if (statsSyncDatasetId !== datasetId || loadedDatasetId.value !== datasetId || projectStore.selectedDatasetId !== datasetId) {
      stopStatsSyncTimer();
      return;
    }

    const pointCloud = getCurrentPointCloud();
    if (!pointCloud) {
      stopStatsSyncTimer();
      return;
    }

    statsSyncAttempts += 1;
    const pointCount = syncRuntimeStats(datasetId, pointCloud);
    if (pointCount > 0 || statsSyncAttempts >= STATS_SYNC_MAX_ATTEMPTS) {
      if (pointCount > 0) {
        projectStore.pushLog("info", `点数统计更新: #${datasetId}，点数=${pointCount}`);
      }
      stopStatsSyncTimer();
    }
  };

  tick();
  if (statsSyncDatasetId === datasetId) {
    statsSyncTimer = window.setInterval(tick, STATS_SYNC_INTERVAL_MS);
  }
}

function resolvePointCloudRange(pointCloud: any): PointCloudRange | null {
  const box = pointCloud?.pcoGeometry?.tightBoundingBox ?? pointCloud?.pcoGeometry?.boundingBox;
  const x0 = toSafeNumber(box?.min?.x);
  const x1 = toSafeNumber(box?.max?.x);
  const y0 = toSafeNumber(box?.min?.y);
  const y1 = toSafeNumber(box?.max?.y);
  const z0 = toSafeNumber(box?.min?.z);
  const z1 = toSafeNumber(box?.max?.z);
  if ([x0, x1, y0, y1, z0, z1].some((item) => item === null)) {
    return null;
  }
  return {
    x: [Math.min(x0 as number, x1 as number), Math.max(x0 as number, x1 as number)],
    y: [Math.min(y0 as number, y1 as number), Math.max(y0 as number, y1 as number)],
    z: [Math.min(z0 as number, z1 as number), Math.max(z0 as number, z1 as number)]
  };
}

function normalizeNumericRange(candidate: unknown): [number, number] | null {
  if (!Array.isArray(candidate) || candidate.length < 2) {
    return null;
  }
  const min = Number(candidate[0]);
  const max = Number(candidate[1]);
  if (!Number.isFinite(min) || !Number.isFinite(max) || min === max) {
    return null;
  }
  return [Math.min(min, max), Math.max(min, max)];
}

function normalizePercentRange(candidate: [number, number] | undefined): [number, number] {
  if (!candidate) {
    return [0, 100];
  }
  const min = Number(candidate[0]);
  const max = Number(candidate[1]);
  if (!Number.isFinite(min) || !Number.isFinite(max)) {
    return [0, 100];
  }
  const clampedMin = Math.max(0, Math.min(100, min));
  const clampedMax = Math.max(0, Math.min(100, max));
  return [Math.min(clampedMin, clampedMax), Math.max(clampedMin, clampedMax)];
}

function mapPercentRangeToAbsolute(percentRange: [number, number], absoluteRange: [number, number]): [number, number] {
  const [absMin, absMax] = absoluteRange;
  const span = absMax - absMin;
  if (!Number.isFinite(span) || span <= 0) {
    return [absMin, absMax];
  }
  const mappedMin = absMin + span * (percentRange[0] / 100);
  const mappedMax = absMin + span * (percentRange[1] / 100);
  if (mappedMin === mappedMax) {
    const epsilon = Math.max(1e-6, span * 1e-6);
    return [mappedMin, mappedMax + epsilon];
  }
  return [Math.min(mappedMin, mappedMax), Math.max(mappedMin, mappedMax)];
}

function resolveAttributeRange(pointCloud: any, attributeNames: string[]): [number, number] | null {
  const normalizedNames = attributeNames.map((name) => name.toLowerCase());
  for (const name of normalizedNames) {
    if (!name) {
      continue;
    }

    if (typeof pointCloud?.getAttribute === "function") {
      const attribute = pointCloud.getAttribute(name) ?? pointCloud.getAttribute(name.toUpperCase());
      const range = normalizeNumericRange(attribute?.range) ?? normalizeNumericRange(attribute?.initialRange);
      if (range) {
        return range;
      }
    }

    const attributes = pointCloud?.pcoGeometry?.pointAttributes?.attributes;
    if (Array.isArray(attributes)) {
      for (const item of attributes) {
        const attrName = String((item as any)?.name ?? "").toLowerCase();
        if (attrName !== name) {
          continue;
        }
        const range = normalizeNumericRange((item as any)?.range) ?? normalizeNumericRange((item as any)?.initialRange);
        if (range) {
          return range;
        }
      }
    }
  }
  return null;
}

function applyNodeRotation(pointCloud: any, selected: SceneNode): void {
  if (!selected.rotation) {
    return;
  }

  if (selected.rotationMode === "quat") {
    const qx = Number(selected.rotation.x);
    const qy = Number(selected.rotation.y);
    const qz = Number(selected.rotation.z);
    const qwSquared = Math.max(0, 1 - qx * qx - qy * qy - qz * qz);
    const quaternion = new THREE.Quaternion(qx, qy, qz, Math.sqrt(qwSquared));
    if (quaternion.lengthSq() < 1e-8) {
      quaternion.set(0, 0, 0, 1);
    } else {
      quaternion.normalize();
    }
    pointCloud.quaternion?.copy?.(quaternion);
    return;
  }

  const rx = (selected.rotation.x * Math.PI) / 180;
  const ry = (selected.rotation.y * Math.PI) / 180;
  const rz = (selected.rotation.z * Math.PI) / 180;
  pointCloud.rotation?.set?.(rx, ry, rz);
}

function applyColorRangeToPointCloud(pointCloud: any, selected: SceneNode): void {
  const material = pointCloud?.material;
  const percentRange = normalizePercentRange(selected.render?.colorRange);
  if (!material) {
    return;
  }

  const shadingMode = selected.render?.shadingMode ?? "elevation";
  if (shadingMode === "elevation") {
    const zRange =
      normalizeNumericRange(selected.range?.z) ??
      normalizeNumericRange(resolvePointCloudRange(pointCloud)?.z) ??
      normalizeNumericRange(material.elevationRange);
    if (!zRange) {
      return;
    }
    material.elevationRange = mapPercentRangeToAbsolute(percentRange, zRange);
    material.needsUpdate = true;
    return;
  }

  if (shadingMode === "intensity" || shadingMode === "scalar") {
    const intensityRange =
      resolveAttributeRange(pointCloud, ["intensity"]) ??
      normalizeNumericRange(material.intensityRange);
    if (!intensityRange) {
      return;
    }
    const mapped = mapPercentRangeToAbsolute(percentRange, intensityRange);
    material.intensityRange = mapped;
    if (typeof material.setRange === "function") {
      material.setRange("intensity", mapped);
    }
    material.needsUpdate = true;
    return;
  }

  const activeAttributeName = typeof material.activeAttributeName === "string" ? material.activeAttributeName : "";
  if (!activeAttributeName || typeof material.setRange !== "function") {
    return;
  }
  const extraRange = resolveAttributeRange(pointCloud, [activeAttributeName]);
  if (!extraRange) {
    return;
  }
  material.setRange(activeAttributeName, mapPercentRangeToAbsolute(percentRange, extraRange));
  material.needsUpdate = true;
}

function formatVec3(value: any): string {
  const x = Number(value?.x);
  const y = Number(value?.y);
  const z = Number(value?.z);
  if (!Number.isFinite(x) || !Number.isFinite(y) || !Number.isFinite(z)) {
    return "-";
  }
  return `${x.toFixed(3)},${y.toFixed(3)},${z.toFixed(3)}`;
}

function getPointAttributeNames(pointCloud: any): string[] {
  const names = new Set<string>();
  const pointAttributes = pointCloud?.pcoGeometry?.pointAttributes;
  if (!pointAttributes) {
    return [];
  }

  const collect = (candidate: unknown): void => {
    if (!candidate) {
      return;
    }
    if (Array.isArray(candidate)) {
      for (const item of candidate) {
        collect(item);
      }
      return;
    }
    if (typeof candidate === "string") {
      names.add(candidate.toUpperCase());
      return;
    }
    if (typeof candidate === "object") {
      const anyCandidate = candidate as { name?: unknown };
      if (typeof anyCandidate.name === "string") {
        names.add(anyCandidate.name.toUpperCase());
      }
    }
  };

  collect(pointAttributes);
  collect(pointAttributes.attributes);
  return Array.from(names);
}

function getPointAttributeNamesLower(pointCloud: any): string[] {
  const raw = pointCloud?.pcoGeometry?.pointAttributes?.attributes;
  if (!Array.isArray(raw)) {
    return [];
  }
  return raw
    .map((item) => {
      if (!item || typeof item !== "object") {
        return "";
      }
      const name = (item as { name?: unknown }).name;
      return typeof name === "string" ? name.toLowerCase() : "";
    })
    .filter((name) => name.length > 0);
}

function getPointAttributeNameMap(pointCloud: any): Map<string, string> {
  const map = new Map<string, string>();
  const raw = pointCloud?.pcoGeometry?.pointAttributes?.attributes;
  if (!Array.isArray(raw)) {
    return map;
  }
  for (const item of raw) {
    if (!item || typeof item !== "object") {
      continue;
    }
    const name = (item as { name?: unknown }).name;
    if (typeof name !== "string" || !name) {
      continue;
    }
    map.set(name.toLowerCase(), name);
  }
  return map;
}

function hasRgbAttribute(pointCloud: any): boolean {
  const names = getPointAttributeNames(pointCloud);
  return names.includes("RGBA") || names.includes("RGB") || names.includes("COLOR_PACKED");
}

function resolveActiveAttributeName(pointCloud: any, shadingMode: string): string {
  const nameMap = getPointAttributeNameMap(pointCloud);
  const pick = (candidates: string[]): string | null => {
    for (const item of candidates) {
      const matched = nameMap.get(item);
      if (matched) {
        return matched;
      }
    }
    return null;
  };

  if (shadingMode === "rgb") {
    return pick(["rgba", "rgb", "color", "color_packed"]) ?? "elevation";
  }
  if (shadingMode === "intensity") {
    return pick(["intensity"]) ?? "elevation";
  }
  if (shadingMode === "classification") {
    return pick(["classification"]) ?? "elevation";
  }
  if (shadingMode === "scalar") {
    if (pick(["intensity"])) {
      return "intensity gradient";
    }
    return "elevation";
  }
  return "elevation";
}

function applyHighContrastClassification(material: any): void {
  material.classification = {
    0: { visible: true, name: "never classified", color: [1.0, 0.2, 0.2, 1.0] },
    1: { visible: true, name: "unclassified", color: [0.1, 0.9, 1.0, 1.0] },
    2: { visible: true, name: "ground", color: [1.0, 0.7, 0.1, 1.0] },
    3: { visible: true, name: "low vegetation", color: [0.2, 1.0, 0.2, 1.0] },
    4: { visible: true, name: "medium vegetation", color: [0.0, 0.8, 0.0, 1.0] },
    5: { visible: true, name: "high vegetation", color: [0.0, 0.55, 0.0, 1.0] },
    6: { visible: true, name: "building", color: [0.95, 0.45, 0.0, 1.0] },
    7: { visible: true, name: "low point(noise)", color: [1.0, 0.0, 1.0, 1.0] },
    8: { visible: true, name: "key-point", color: [1.0, 0.0, 0.0, 1.0] },
    9: { visible: true, name: "water", color: [0.0, 0.35, 1.0, 1.0] },
    12: { visible: true, name: "overlap", color: [1.0, 1.0, 0.0, 1.0] },
    DEFAULT: { visible: true, name: "default", color: [0.85, 0.85, 0.85, 1.0] }
  };
  material.recomputeClassification?.();
}

function applyElevationEnhancement(pointCloud: any, material: any): void {
  const gradients = window.Potree?.Gradients as Record<string, unknown> | undefined;
  const preferredGradient =
    gradients?.TURBO ??
    gradients?.SPECTRAL ??
    gradients?.VIRIDIS ??
    gradients?.RAINBOW ??
    null;
  if (preferredGradient) {
    material.gradient = preferredGradient;
  }

  const box = pointCloud?.pcoGeometry?.tightBoundingBox ?? pointCloud?.pcoGeometry?.boundingBox;
  const minZ = Number(box?.min?.z);
  const maxZ = Number(box?.max?.z);
  if (Number.isFinite(minZ) && Number.isFinite(maxZ) && maxZ > minZ) {
    const padding = Math.max(0.01, (maxZ - minZ) * 0.02);
    material.elevationRange = [minZ - padding, maxZ + padding];
  }
}

function applyShadingModeToPointCloud(pointCloud: any, requestedMode: string): void {
  const material = pointCloud?.material;
  if (!material) {
    return;
  }

  let nextMode = requestedMode;
  if (requestedMode === "rgb" && !hasRgbAttribute(pointCloud)) {
    nextMode = "elevation";
    if (loadedDatasetId.value && rgbFallbackDatasetId.value !== loadedDatasetId.value) {
      rgbFallbackDatasetId.value = loadedDatasetId.value;
      projectStore.pushLog("warning", "当前数据缺少 RGB 属性，已自动切换到高程着色");
      projectStore.updateSelectedRender({ shadingMode: "elevation" });
      viewStore.setShadingMode("elevation");
    }
  }

  const activeAttributeName = resolveActiveAttributeName(pointCloud, nextMode);
  if (material.activeAttributeName !== activeAttributeName) {
    material.activeAttributeName = activeAttributeName;
  }

  if (nextMode === "classification") {
    applyHighContrastClassification(material);
  }
  if (nextMode === "elevation") {
    applyElevationEnhancement(pointCloud, material);
  }

  const logKey = `${loadedDatasetId.value ?? 0}|${requestedMode}|${activeAttributeName}`;
  if (lastShadingLogKey.value !== logKey) {
    lastShadingLogKey.value = logKey;
    projectStore.pushLog("info", `着色切换: 请求=${requestedMode}，应用=${activeAttributeName}`);
  }
  material.needsUpdate = true;
}

function setupOverlayLayer(): void {
  if (!auxCanvas.value || !potreeContainer.value) {
    return;
  }

  renderer = new THREE.WebGLRenderer({
    canvas: auxCanvas.value,
    alpha: true,
    antialias: true
  });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
  renderer.setClearColor(0x000000, 0);

  overlayScene = new THREE.Scene();
  overlayCamera = new THREE.PerspectiveCamera(45, 1, 0.1, 2000);
  overlayCamera.position.set(3.4, 2.8, 3.2);
  overlayCamera.lookAt(0, 0, 0);

  resizeOverlay();
}

function getContainerSize(): { width: number; height: number } | null {
  if (!potreeContainer.value) {
    return null;
  }
  const width = Math.max(0, Math.floor(potreeContainer.value.clientWidth));
  const height = Math.max(0, Math.floor(potreeContainer.value.clientHeight));
  return { width, height };
}

function resizeOverlay(): void {
  if (!renderer || !overlayCamera || !potreeContainer.value) {
    return;
  }

  const size = getContainerSize();
  if (!size) {
    return;
  }

  const safeWidth = Math.max(1, size.width);
  const safeHeight = Math.max(1, size.height);
  renderer.setSize(safeWidth, safeHeight, false);
  overlayCamera.aspect = safeWidth / Math.max(safeHeight, 1);
  overlayCamera.updateProjectionMatrix();

  if (size.width >= MIN_RENDER_SIZE && size.height >= MIN_RENDER_SIZE) {
    syncViewerSize();
  }
}

function renderOverlay(now: number): void {
  if (typeof document !== "undefined" && document.hidden) {
    frameId = 0;
    return;
  }

  if (!renderer || !overlayScene || !overlayCamera) {
    frameId = requestAnimationFrame(renderOverlay);
    return;
  }

  if (previousFrameTime > 0) {
    const fps = Math.round(1000 / Math.max(1, now - previousFrameTime));
    viewStore.setFPS(fps >= 100 ? 120 : 45);
  }
  previousFrameTime = now;

  const currentViewer = viewer.value;
  const activeCamera = currentViewer?.scene?.getActiveCamera?.();
  const pivot = currentViewer?.scene?.view?.getPivot?.();
  if (activeCamera?.position && pivot) {
    const distance = Number(activeCamera.position.distanceTo?.(pivot));
    if (Number.isFinite(distance) && distance > 0) {
      const denominator = Math.max(1, Math.round(distance * 20));
      hudScaleText.value = `1 : ${denominator.toLocaleString("zh-CN")}`;
    }
  }

  const size = getContainerSize();
  const canRender = Boolean(size && size.width >= MIN_RENDER_SIZE && size.height >= MIN_RENDER_SIZE);
  if (canRender) {
    renderer.render(overlayScene, overlayCamera);
  }
  frameId = requestAnimationFrame(renderOverlay);
}

function startOverlayLoop(): void {
  if (frameId !== 0) {
    return;
  }
  frameId = requestAnimationFrame(renderOverlay);
}

function stopOverlayLoop(): void {
  if (frameId !== 0) {
    cancelAnimationFrame(frameId);
    frameId = 0;
  }
}

function handlePageVisibilityChange(): void {
  if (typeof document === "undefined") {
    return;
  }
  if (document.hidden) {
    stopOverlayLoop();
    return;
  }
  resizeOverlay();
  startOverlayLoop();
}

function observeContainerResize(): void {
  if (!potreeContainer.value || typeof ResizeObserver === "undefined") {
    return;
  }
  containerResizeObserver?.disconnect();
  containerResizeObserver = new ResizeObserver(() => {
    resizeOverlay();
  });
  containerResizeObserver.observe(potreeContainer.value);
}

function unobserveContainerResize(): void {
  containerResizeObserver?.disconnect();
  containerResizeObserver = null;
}

function getPotreeBackground(): "black" | "white" | "gradient" {
  if (viewStore.background === "white") {
    return "white";
  }
  if (viewStore.background === "gray") {
    return "gradient";
  }
  return "black";
}

function clearViewerPointClouds(): void {
  stopStatsSyncTimer();
  const currentScene = viewer.value?.scene;
  if (!currentScene) {
    activePointCloud.value = null;
    activeCloudPointCount.value = null;
    hudScaleText.value = "1 : 500";
    return;
  }

  const list = Array.isArray(currentScene.pointclouds) ? [...currentScene.pointclouds] : [];
  for (const pointCloud of list) {
    try {
      currentScene.removePointCloud?.(pointCloud);
    } catch {
      // no-op
    }
    try {
      currentScene.scenePointCloud?.remove?.(pointCloud);
    } catch {
      // no-op
    }
    try {
      currentScene.scene?.remove?.(pointCloud);
    } catch {
      // no-op
    }
    if (Array.isArray(currentScene.pointclouds)) {
      let index = currentScene.pointclouds.indexOf(pointCloud);
      while (index !== -1) {
        currentScene.pointclouds.splice(index, 1);
        index = currentScene.pointclouds.indexOf(pointCloud);
      }
    }
  }
  const remainCount = Array.isArray(currentScene.pointclouds) ? currentScene.pointclouds.length : 0;
  if (remainCount > 0) {
    projectStore.pushLog("warning", `切换前清理后仍残留 ${remainCount} 个点云对象`);
  }
  activePointCloud.value = null;
  activeCloudPointCount.value = null;
  hudScaleText.value = "1 : 500";

  const cleanupFns = [
    "removeAllMeasurements",
    "removeAllProfiles",
    "removeAllVolumes",
    "removeAllClipVolumes",
    "removeAllAnnotations"
  ];
  for (const fn of cleanupFns) {
    try {
      const handler = (currentScene as Record<string, unknown>)[fn];
      if (typeof handler === "function") {
        (handler as () => void)();
      }
    } catch {
      // no-op
    }
  }
}

function applySelectedNodeState(): void {
  const currentViewer = viewer.value;
  const selected = projectStore.selectedNode;
  const pointCloud = getCurrentPointCloud();
  if (!currentViewer || !selected || !pointCloud) {
    return;
  }

  if (selected.position) {
    pointCloud.position?.set?.(selected.position.x, selected.position.y, selected.position.z);
  }
  applyNodeRotation(pointCloud, selected);
  if (selected.scale) {
    pointCloud.scale?.set?.(selected.scale.x, selected.scale.y, selected.scale.z);
  }
  if (selected.visible !== undefined) {
    pointCloud.visible = selected.visible;
  }

  const material = pointCloud.material;
  if (!material) {
    return;
  }

  if (selected.render?.pointSize !== undefined) {
    material.size = selected.render.pointSize;
  }
  if (selected.render?.opacity !== undefined) {
    material.opacity = Math.min(1, Math.max(0, selected.render.opacity / 100));
  }

  if (selected.render?.shadingMode) {
    applyShadingModeToPointCloud(pointCloud, selected.render.shadingMode);
  }
  applyColorRangeToPointCloud(pointCloud, selected);

  material.needsUpdate = true;
}

function applyGlobalShadingMode(): void {
  const pointCloud = getCurrentPointCloud();
  if (!pointCloud) {
    return;
  }
  applyShadingModeToPointCloud(pointCloud, viewStore.shadingMode);
  if (projectStore.selectedNode) {
    applyColorRangeToPointCloud(pointCloud, projectStore.selectedNode);
  }
}

async function loadSelectedDatasetPreview(datasetId: number): Promise<void> {
  const seq = ++previewLoadSeq.value;
  const isStale = (): boolean => seq !== previewLoadSeq.value || projectStore.selectedDatasetId !== datasetId;
  let loadedFresh = false;

  if (!viewer.value || !window.Potree || typeof window.Potree.loadPointCloud !== "function") {
    return;
  }

  const dataset = await projectStore.ensureDatasetPreview(datasetId);
  if (isStale()) {
    return;
  }
  if (!dataset?.previewKey) {
    throw new Error("当前数据集无可用预览");
  }

  if (loadedDatasetId.value === dataset.id && getCurrentPointCloud()) {
    const currentCloud = getCurrentPointCloud();
    activeCloudPointCount.value = resolvePointCount(currentCloud);
    if (currentCloud) {
      syncRuntimeStats(dataset.id, currentCloud);
      startStatsSync(dataset.id);
    }
    applySelectedNodeState();
    return;
  }

  if (isStale()) {
    return;
  }
  clearViewerPointClouds();

  await new Promise<void>((resolve, reject) => {
    let settled = false;
    const timeoutId = window.setTimeout(() => {
      if (settled) {
        return;
      }
      settled = true;
      if (isStale()) {
        resolve();
        return;
      }
      reject(new Error(`点云预览加载超时：${dataset.previewKey}`));
    }, 20_000);

    const finish = (handler: () => void): void => {
      if (settled) {
        return;
      }
      settled = true;
      window.clearTimeout(timeoutId);
      handler();
    };

    try {
      window.Potree?.loadPointCloud(dataset.previewKey, dataset.name, (event: any) => {
        finish(() => {
          if (isStale()) {
            resolve();
            return;
          }
          if (!event?.pointcloud || !viewer.value?.scene) {
            reject(new Error("Potree pointcloud load failed"));
            return;
          }
          event.pointcloud.visible = true;
          viewer.value.scene.addPointCloud(event.pointcloud);
          activePointCloud.value = event.pointcloud;
          setPointBudget(normalizedPointBudget(settingsStore.performance.pointBudget));
          viewer.value.fitToScreen?.();
          window.setTimeout(() => {
            if (!isStale()) {
              viewer.value?.fitToScreen?.();
            }
          }, 300);
          loadedDatasetId.value = dataset.id;
          applySelectedNodeState();
          const totalPoints = resolvePointCount(event.pointcloud);
          activeCloudPointCount.value = totalPoints;
          const range = resolvePointCloudRange(event.pointcloud);
          projectStore.updateDatasetRuntimeStats(dataset.id, {
            pointCount: totalPoints,
            range
          });
          startStatsSync(dataset.id);
          const pointAttributes = getPointAttributeNames(event.pointcloud);
          const box = event.pointcloud?.pcoGeometry?.tightBoundingBox ?? event.pointcloud?.pcoGeometry?.boundingBox;
          const budget = Number(viewer.value?.getPointBudget?.() ?? viewer.value?.pointBudget ?? 0);
          const cloudObjectCount = Array.isArray(viewer.value.scene?.pointclouds) ? viewer.value.scene.pointclouds.length : 0;
          projectStore.pushLog(
            "info",
            `预览已加载: #${dataset.id} ${dataset.name}，点数=${totalPoints ?? 0}，预算=${Number.isFinite(budget) ? budget : 0}，场景对象=${cloudObjectCount}`
          );
          projectStore.pushLog(
            "info",
            `预览详情: 属性=${pointAttributes.join("|") || "-"}，范围=[${formatVec3(box?.min)}]~[${formatVec3(box?.max)}]`
          );
          loadedFresh = true;
          resolve();
        });
      });
    } catch (error) {
      finish(() => {
        if (isStale()) {
          resolve();
          return;
        }
        reject(error instanceof Error ? error : new Error("Potree pointcloud load failed"));
      });
    }
  });

  if (isStale()) {
    return;
  }
  projectStore.pushLog("info", `已加载点云预览: ${dataset.name}`);
  if (loadedFresh) {
    ElMessage.success(`可视化完成：${dataset.name}`);
  }
}

function handleMouseMove(event: MouseEvent): void {
  if (!potreeContainer.value) {
    return;
  }
  const rect = potreeContainer.value.getBoundingClientRect();
  const px = (event.clientX - rect.left) / rect.width;
  const py = (event.clientY - rect.top) / rect.height;
  const x = (px - 0.5) * 200;
  const y = (0.5 - py) * 200;
  const z = Math.sin(px * Math.PI) * 8 + Math.cos(py * Math.PI) * 6;
  viewStore.setHoverCoord({ x, y, z });
}

function getLocalPoint(event: MouseEvent, target?: EventTarget | null): { x: number; y: number } {
  const element = (target as HTMLElement) || potreeContainer.value;
  if (!element) {
    return { x: 0, y: 0 };
  }
  const rect = element.getBoundingClientRect();
  const x = event.clientX - rect.left;
  const y = event.clientY - rect.top;
  return { x, y };
}

function startBoxSelection(event: MouseEvent): void {
  const point = getLocalPoint(event, event.currentTarget);
  boxStart.value = point;
  boxCurrent.value = point;
  boxSelecting.value = true;
}

function updateBoxSelection(event: MouseEvent): void {
  if (!boxSelecting.value) {
    return;
  }
  boxCurrent.value = getLocalPoint(event, event.currentTarget);
}

function finishBoxSelection(event: MouseEvent): void {
  if (!boxSelecting.value) {
    return;
  }
  boxCurrent.value = getLocalPoint(event, event.currentTarget);
  runBoxSelection();
  clearBoxSelectionState();
}

function cancelBoxSelection(): void {
  if (!boxSelecting.value) {
    return;
  }
  clearBoxSelectionState();
}

function clearBoxSelectionState(): void {
  boxSelecting.value = false;
  boxStart.value = null;
  boxCurrent.value = null;
}

function runBoxSelection(): void {
  if (!boxStart.value || !boxCurrent.value) {
    return;
  }
  const currentViewer = viewer.value;
  const Potree = window.Potree;
  if (!currentViewer?.scene?.pointclouds?.length || !Potree?.Utils?.getMousePointCloudIntersection) {
    projectStore.pushLog("warning", "框选失败：当前场景未加载可选点云。");
    return;
  }

  const minX = Math.min(boxStart.value.x, boxCurrent.value.x);
  const minY = Math.min(boxStart.value.y, boxCurrent.value.y);
  const maxX = Math.max(boxStart.value.x, boxCurrent.value.x);
  const maxY = Math.max(boxStart.value.y, boxCurrent.value.y);
  const width = maxX - minX;
  const height = maxY - minY;

  if (width < 4 || height < 4) {
    projectStore.pushLog("warning", "框选区域过小，已取消。");
    return;
  }

  const camera = currentViewer.scene.getActiveCamera?.();
  if (!camera) {
    return;
  }

  const sampleCols = Math.min(6, Math.max(2, Math.floor(width / 80) + 1));
  const sampleRows = Math.min(6, Math.max(2, Math.floor(height / 80) + 1));
  let hitCount = 0;
  let lastLocation: any | null = null;

  for (let c = 0; c < sampleCols; c += 1) {
    for (let r = 0; r < sampleRows; r += 1) {
      const x = minX + ((c + 0.5) / sampleCols) * width;
      const y = minY + ((r + 0.5) / sampleRows) * height;
      const hit = Potree.Utils.getMousePointCloudIntersection({ x, y }, camera, currentViewer, currentViewer.scene.pointclouds, {
        pickClipped: true
      });
      if (hit?.location) {
        hitCount += 1;
        lastLocation = hit.location;
      }
    }
  }

  if (lastLocation) {
    viewStore.setHoverCoord({
      x: lastLocation.x,
      y: lastLocation.y,
      z: lastLocation.z
    });
  }
  const totalSamples = sampleCols * sampleRows;
  projectStore.pushLog("info", `框选完成：采样 ${totalSamples} 点，命中 ${hitCount} 点。`);
}

function handleTouchStart(event: TouchEvent): void {
  if (event.touches.length === 1) {
    viewStore.setNavigationMode("orbit");
  }
}

function handleTouchMove(event: TouchEvent): void {
  if (event.touches.length >= 2) {
    viewStore.setNavigationMode("zoom");
  }
}

function handleWheel(): void {
  setNavigationMode("zoom");
}

function handleDoubleClick(): void {
  fitAll();
}

function saveScreenshot(): void {
  const canvas = potreeContainer.value?.querySelector("canvas") as HTMLCanvasElement | null;
  if (!canvas) {
    ElMessage.warning("当前无可导出的渲染画面");
    return;
  }
  const link = document.createElement("a");
  link.href = canvas.toDataURL("image/png");
  link.download = `cloudcompare-${Date.now()}.png`;
  link.click();
  ElMessage.success("截图已保存");
}

function applyPresetView(view: PresetView): void {
  const currentViewer = viewer.value;
  if (!currentViewer?.scene?.view) {
    return;
  }

  const activeCamera = currentViewer.scene.getActiveCamera?.();
  const pivot: any = currentViewer.scene.view.getPivot ? currentViewer.scene.view.getPivot() : new THREE.Vector3(0, 0, 0);
  const distance = activeCamera?.position ? Math.max(5, activeCamera.position.distanceTo(pivot)) : 120;

  const directionMap: Record<PresetView, any> = {
    front: new THREE.Vector3(0, -1, 0),
    back: new THREE.Vector3(0, 1, 0),
    left: new THREE.Vector3(-1, 0, 0),
    right: new THREE.Vector3(1, 0, 0),
    top: new THREE.Vector3(0, 0, 1),
    bottom: new THREE.Vector3(0, 0, -1)
  };
  const nextPosition = pivot.clone().add(directionMap[view].multiplyScalar(distance));

  if (currentViewer.scene.view.setView) {
    currentViewer.scene.view.setView(nextPosition, pivot, 300);
  } else {
    currentViewer.scene.view.position.copy(nextPosition);
    currentViewer.scene.view.lookAt(pivot);
  }

  viewStore.updateCamera({
    position: { x: nextPosition.x, y: nextPosition.y, z: nextPosition.z },
    target: { x: pivot.x, y: pivot.y, z: pivot.z },
    up: { x: 0, y: 1, z: 0 }
  });
  viewStore.setNavigationMode("orbit");
}

function startDistanceMeasure(): void {
  const tool = viewer.value?.measuringTool;
  if (!tool?.startInsertion) {
    ElMessage.warning("当前视图不支持测距");
    return;
  }
  tool.startInsertion({
    showDistances: true,
    showAngles: true,
    showCoordinates: true,
    showArea: false,
    closed: false,
    maxMarkers: 2
  });
  projectStore.pushLog("info", "测距工具已开启");
}

function stopDistanceMeasure(): void {
  const scene = viewer.value?.scene as { removeAllMeasurements?: () => void; measurements?: unknown[] } | undefined;
  if (!scene) {
    return;
  }
  if (typeof scene.removeAllMeasurements === "function") {
    scene.removeAllMeasurements();
    viewStore.setNavigationMode("orbit");
    projectStore.pushLog("info", "测距工具已关闭");
    ElMessage.success("测距工具已关闭");
  }
}

function handleAddMeasure(): void {
  startDistanceMeasure();
}

function handleCloseMeasure(): void {
  stopDistanceMeasure();
}

function toggleMeasurePanel(): void {
  measurePanelVisible.value = !measurePanelVisible.value;
}

const fitAllHandler = (): void => fitAll();
const resetViewHandler = (): void => resetView();
const screenshotHandler = (): void => saveScreenshot();
const presetViewHandler = (event: Event): void => {
  const customEvent = event as CustomEvent<PresetView>;
  applyPresetView(customEvent.detail);
};
const focusNodeHandler = (): void => fitAll();
const measureHandler = (): void => startDistanceMeasure();
const measurePanelHandler = (): void => toggleMeasurePanel();
const compareHandler = (): void => {
  window.dispatchEvent(new CustomEvent("ccw:run-algo", { detail: "plane_detect" }));
};
const reportHandler = (): void => {
  projectStore.exportSnapshotFile();
};

onMounted(async () => {
  await nextTick();
  setupOverlayLayer();
  observeContainerResize();
  startOverlayLoop();

  await init({
    pointBudget: normalizedPointBudget(settingsStore.performance.pointBudget),
    fov: 60,
    edlEnabled: settingsStore.performance.edlEnabled,
    background: getPotreeBackground(),
    controls: viewStore.navigationMode
  });
  resizeOverlay();
  syncViewerSize();
  setPointBudget(normalizedPointBudget(settingsStore.performance.pointBudget));

  if (projectStore.selectedDatasetId) {
    try {
      await loadSelectedDatasetPreview(projectStore.selectedDatasetId);
    } catch (error) {
      projectStore.pushLog("error", error instanceof Error ? error.message : "加载预览失败");
    }
  }

  window.addEventListener("resize", resizeOverlay);
  document.addEventListener("visibilitychange", handlePageVisibilityChange);
  window.addEventListener("ccw:fit-all", fitAllHandler);
  window.addEventListener("ccw:reset-view", resetViewHandler);
  window.addEventListener("ccw:screenshot", screenshotHandler);
  window.addEventListener("ccw:view-preset", presetViewHandler as EventListener);
  window.addEventListener("ccw:focus-node", focusNodeHandler);
  window.addEventListener("ccw:measure-distance", measureHandler);
  window.addEventListener("ccw:toggle-measure-panel", measurePanelHandler);
  window.addEventListener("ccw:analysis-compare", compareHandler);
  window.addEventListener("ccw:analysis-report", reportHandler);
});

onBeforeUnmount(() => {
  stopStatsSyncTimer();
  stopOverlayLoop();
  unobserveContainerResize();
  renderer?.dispose();
  renderer = null;
  overlayScene = null;
  overlayCamera = null;

  window.removeEventListener("resize", resizeOverlay);
  document.removeEventListener("visibilitychange", handlePageVisibilityChange);
  window.removeEventListener("ccw:fit-all", fitAllHandler);
  window.removeEventListener("ccw:reset-view", resetViewHandler);
  window.removeEventListener("ccw:screenshot", screenshotHandler);
  window.removeEventListener("ccw:view-preset", presetViewHandler as EventListener);
  window.removeEventListener("ccw:focus-node", focusNodeHandler);
  window.removeEventListener("ccw:measure-distance", measureHandler);
  window.removeEventListener("ccw:toggle-measure-panel", measurePanelHandler);
  window.removeEventListener("ccw:analysis-compare", compareHandler);
  window.removeEventListener("ccw:analysis-report", reportHandler);
});

watch(
  () => viewStore.navigationMode,
  (mode: NavigationMode) => {
    setNavigationMode(mode);
  }
);

watch(
  () => viewStore.background,
  () => {
    setBackground(getPotreeBackground());
  }
);

watch(
  () => viewStore.shadingMode,
  () => {
    projectStore.updateSelectedRender({ shadingMode: viewStore.shadingMode });
    applyGlobalShadingMode();
  }
);

watch(
  () => settingsStore.performance.pointBudget,
  () => {
    const applied = normalizedPointBudget(settingsStore.performance.pointBudget);
    setPointBudget(applied);
    projectStore.pushLog("info", `点预算已更新：${applied.toLocaleString("zh-CN")}`);
  }
);

watch(
  () => projectStore.selectedDatasetId,
  (datasetId) => {
    if (!datasetId) {
      previewLoadSeq.value += 1;
      clearViewerPointClouds();
      loadedDatasetId.value = null;
      activePointCloud.value = null;
      return;
    }
    void loadSelectedDatasetPreview(datasetId).catch((error) => {
      projectStore.pushLog("error", error instanceof Error ? error.message : "加载预览失败");
    });
  },
  { immediate: false }
);

watch(
  () => [projectStore.selectedNode?.render, projectStore.selectedNode?.position, projectStore.selectedNode?.rotation, projectStore.selectedNode?.scale, projectStore.selectedNode?.visible],
  () => {
    applySelectedNodeState();
  },
  { deep: true }
);
</script>

<style scoped>
.viewport-main {
  position: relative;
  min-width: 0;
  min-height: 0;
  background: var(--ccw-color-viewer);
  overflow: hidden;
}

.potree-layer,
.aux-layer {
  position: absolute;
  inset: 0;
}

.potree-layer {
  background: #000000;
}

.aux-layer {
  pointer-events: none;
}

.box-select-layer {
  position: absolute;
  inset: 0;
  z-index: 4;
  cursor: crosshair;
}

.box-select-rect {
  position: absolute;
  z-index: 5;
  border: 1px dashed #60a5fa;
  background: rgba(59, 130, 246, 0.16);
  pointer-events: none;
}

.hud-layer {
  position: absolute;
  inset: 10px 10px auto 10px;
  pointer-events: none;
  z-index: 6;
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
}

.hud-card {
  padding: 8px 10px;
  background: rgba(15, 23, 42, 0.68);
  border: 1px solid rgba(148, 163, 184, 0.25);
  border-radius: 8px;
  color: #e2e8f0;
  font-size: 12px;
  line-height: 1.5;
}

.hud-scale-bar {
  margin-top: 4px;
  width: 72px;
  height: 8px;
  display: flex;
  align-items: center;
}

.hud-scale-bar span {
  width: 100%;
  height: 2px;
  border-radius: 999px;
  background: linear-gradient(90deg, #60a5fa, #22d3ee);
  box-shadow: 0 0 0 1px rgba(125, 211, 252, 0.35);
}

.compass {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: rgba(15, 23, 42, 0.8);
  color: #38bdf8;
  display: grid;
  place-items: center;
  font-size: 12px;
  font-weight: 700;
  border: 1px solid rgba(56, 189, 248, 0.3);
}

.measure-panel {
  position: absolute;
  top: 12px;
  left: 12px;
  z-index: 6;
  min-width: 180px;
  padding: 10px;
  border-radius: 8px;
  border: 1px solid rgba(148, 163, 184, 0.3);
  background: rgba(15, 23, 42, 0.9);
  color: #e2e8f0;
  box-shadow: 0 8px 22px rgba(2, 6, 23, 0.5);
}

.measure-panel-title {
  font-size: 12px;
  margin-bottom: 8px;
  color: #93c5fd;
}

.measure-panel-actions {
  display: flex;
  gap: 8px;
}

.viewer-warning {
  position: absolute;
  left: 10px;
  bottom: 10px;
  max-width: min(560px, 75%);
  background: rgba(239, 68, 68, 0.15);
  border: 1px solid rgba(239, 68, 68, 0.6);
  color: #fecaca;
  border-radius: 8px;
  font-size: 12px;
  padding: 8px 10px;
}
</style>
