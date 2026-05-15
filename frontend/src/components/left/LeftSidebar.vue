<template>
  <aside class="left-sidebar" :class="{ collapsed: isCollapsed }">
    <div class="sidebar-top-actions">
      <el-tooltip :content="isCollapsed ? '展开侧栏' : '折叠侧栏'" placement="right">
        <el-button circle size="small" @click="settingsStore.toggleLeftSidebar()">
          <el-icon v-if="isCollapsed"><Expand /></el-icon>
          <el-icon v-else><Fold /></el-icon>
        </el-button>
      </el-tooltip>
    </div>

    <template v-if="!isCollapsed">
      <div ref="resizableStackRef" class="resizable-stack" :style="stackGridStyle">
        <section class="top-section strip-section">
          <h3 class="section-title">数据管理</h3>

          <el-upload
            ref="uploadRef"
            class="upload-box"
            drag
            :show-file-list="false"
            :auto-upload="false"
            :accept="acceptAttr"
            :before-upload="beforeUpload"
            :on-change="onUploadChange"
          >
            <el-icon class="upload-icon"><UploadFilled /></el-icon>
            <div class="upload-text">点击或拖拽上传</div>
            <div class="upload-hint">支持 .las/.laz/.ply/.pcd/.xyz/.e57，5MB 分片</div>
          </el-upload>

          <el-progress
            v-if="uploading"
            class="upload-progress"
            :percentage="uploadProgress"
            :stroke-width="8"
            status="success"
          />

          <div class="row-grid">
            <el-select v-model="exportFormat" size="small" placeholder="导出格式">
              <el-option label="LAS" value="las" />
              <el-option label="LAZ" value="laz" />
              <el-option label="PLY" value="ply" />
              <el-option label="PCD" value="pcd" />
            </el-select>
            <el-select v-model="exportCrs" size="small" placeholder="坐标系">
              <el-option label="WGS84" value="EPSG:4326" />
              <el-option label="CGCS2000" value="EPSG:4490" />
              <el-option label="UTM50N" value="EPSG:32650" />
            </el-select>
          </div>

          <div class="row-grid">
            <el-checkbox v-model="exportCrop">区域裁剪</el-checkbox>
            <el-button size="small" @click="handleExport">导出数据</el-button>
          </div>

          <el-button type="primary" size="small" @click="projectStore.saveProjectSnapshot()">保存项目</el-button>

          <el-collapse v-model="activeRecentPanels" class="recent-collapse">
            <el-collapse-item title="最近文件（10）" name="recent">
              <div class="recent-list">
                <div v-for="file in projectStore.recentFiles" :key="file.id" class="recent-item" @click="onOpenRecent(file)">
                  <div class="thumb"></div>
                  <div class="recent-meta">
                    <div class="name">{{ file.name }}</div>
                    <div class="sub">{{ file.time }} · {{ formatSize(file.size) }}</div>
                  </div>
                </div>
              </div>
            </el-collapse-item>
          </el-collapse>
        </section>

        <div
          class="resize-handle"
          role="separator"
          aria-orientation="horizontal"
          aria-label="调整数据管理和视图控制高度"
          @pointerdown.prevent="startResize('top-middle', $event)"
        >
          <span class="resize-handle-line"></span>
        </div>

        <section class="middle-section strip-section">
          <h3 class="section-title">视图控制</h3>

          <div class="mode-row">
            <el-button
              class="mode-main-button"
              :type="viewStore.navigationMode === 'orbit' || viewStore.navigationMode === 'pan' || viewStore.navigationMode === 'zoom' ? 'primary' : 'default'"
              @click="viewStore.setNavigationMode('orbit')"
            >
              移动物体
            </el-button>
          </div>

          <div class="mode-row">
            <el-button
              class="mode-box-button"
              :type="viewStore.navigationMode === 'box' ? 'primary' : 'default'"
              @click="viewStore.setNavigationMode('box')"
            >
              框选
            </el-button>
          </div>

          <div class="view-preset-grid">
            <el-button size="small" @click="applyPreset('front')">前</el-button>
            <el-button size="small" @click="applyPreset('back')">后</el-button>
            <el-button size="small" @click="applyPreset('left')">左</el-button>
            <el-button size="small" @click="applyPreset('right')">右</el-button>
            <el-button size="small" @click="applyPreset('top')">顶</el-button>
            <el-button size="small" @click="applyPreset('bottom')">底</el-button>
          </div>

          <div class="assist-actions">
            <el-button size="small" @click="emitEvent('ccw:fit-all')">适应窗口</el-button>
            <el-button size="small" @click="emitEvent('ccw:reset-view')">视图重置</el-button>
            <el-button size="small" @click="emitEvent('ccw:screenshot')">截图保存</el-button>
          </div>
        </section>

        <div
          class="resize-handle"
          role="separator"
          aria-orientation="horizontal"
          aria-label="调整视图控制和算法工具高度"
          @pointerdown.prevent="startResize('middle-bottom', $event)"
        >
          <span class="resize-handle-line"></span>
        </div>

        <section class="bottom-section strip-section">
          <h3 class="section-title">算法工具</h3>
          <el-collapse v-model="activeAlgorithmPanels" accordion>
            <el-collapse-item v-for="group in algorithmGroups" :key="group.name" :title="group.title" :name="group.name">
              <div class="algorithm-list">
                <el-button
                  v-for="algo in group.items"
                  :key="algo.key"
                  size="small"
                  plain
                  @click="openAlgorithm(algo.key)"
                >
                  {{ algo.label }}
                </el-button>
              </div>
            </el-collapse-item>
          </el-collapse>
        </section>
      </div>
    </template>

    <div v-else class="collapsed-actions">
      <el-tooltip content="导入点云" placement="right">
        <el-button circle @click="openUploadDialog">
          <el-icon><UploadFilled /></el-icon>
        </el-button>
      </el-tooltip>
      <el-tooltip content="适应窗口" placement="right">
        <el-button circle @click="emitEvent('ccw:fit-all')">
          <el-icon><Aim /></el-icon>
        </el-button>
      </el-tooltip>
      <el-tooltip content="算法面板" placement="right">
        <el-button circle @click="openAlgorithm('statistical_filter')">
          <el-icon><MagicStick /></el-icon>
        </el-button>
      </el-tooltip>
    </div>
  </aside>

  <AlgorithmDialog v-model="algorithmDialogVisible" :schema="currentAlgorithmSchema" @submit="runAlgorithm" />
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from "vue";
import type { UploadFile, UploadInstance, UploadRawFile } from "element-plus";
import { ElMessage, ElMessageBox } from "element-plus";
import { Aim, Expand, Fold, MagicStick, UploadFilled } from "@element-plus/icons-vue";
import AlgorithmDialog from "@/components/dialogs/AlgorithmDialog.vue";
import { algorithmSchemas } from "@/mock/algorithms";
import { createCloudCompareTask } from "@/services/backend";
import { useProjectStore } from "@/stores/project";
import { useSettingsStore } from "@/stores/settings";
import { useTaskStore } from "@/stores/task";
import { useViewStore } from "@/stores/view";
import { executeAlgorithm, subscribeTaskProgress } from "@/services/algorithms";
import { CHUNK_SIZE, isAcceptedPointCloud, uploadPointCloudInChunks } from "@/services/upload";
import type { RecentFile, TaskItem } from "@/types/domain";
import { formatSize } from "@/utils/number";

const uploadRef = ref<UploadInstance>();
const uploading = ref(false);
const uploadProgress = ref(0);
const exportFormat = ref("las");
const exportCrs = ref("EPSG:4326");
const exportCrop = ref(false);
const activeRecentPanels = ref(["recent"]);
const activeAlgorithmPanels = ref<string[]>([]);
const algorithmDialogVisible = ref(false);
const currentAlgorithmKey = ref<string | null>(null);
const resizableStackRef = ref<HTMLDivElement | null>(null);

const settingsStore = useSettingsStore();
const viewStore = useViewStore();
const projectStore = useProjectStore();
const taskStore = useTaskStore();

const acceptAttr = ".las,.laz,.ply,.pcd,.xyz,.e57";
const isCollapsed = computed(() => settingsStore.leftSidebarCollapsed);
const RESIZE_HANDLE_HEIGHT = 10;
const MIN_SECTION_HEIGHT = 120;

type ResizeHandle = "top-middle" | "middle-bottom";

interface ResizeDragState {
  handle: ResizeHandle;
  startY: number;
  availableHeight: number;
  topPx: number;
  middlePx: number;
  bottomPx: number;
}

const sectionRatios = ref({
  top: 0.25,
  middle: 0.45,
  bottom: 0.3
});
const resizeDragState = ref<ResizeDragState | null>(null);

const stackGridStyle = computed(() => ({
  gridTemplateRows: `${sectionRatios.value.top}fr ${RESIZE_HANDLE_HEIGHT}px ${sectionRatios.value.middle}fr ${RESIZE_HANDLE_HEIGHT}px ${sectionRatios.value.bottom}fr`
}));

const algorithmGroups = [
  {
    name: "filter",
    title: "滤波",
    items: [
      { key: "statistical_filter", label: "统计滤波" },
      { key: "voxel_downsample", label: "体素下采样" },
      { key: "radius_filter", label: "半径滤波" }
    ]
  },
  {
    name: "segment",
    title: "分割",
    items: [
      { key: "region_growing", label: "区域生长" },
      { key: "euclidean_cluster", label: "欧氏聚类" },
      { key: "plane_detect", label: "平面检测" }
    ]
  },
  {
    name: "register",
    title: "配准",
    items: [
      { key: "icp_registration", label: "ICP精配准" },
      { key: "feature_registration", label: "特征粗配准" },
      { key: "global_registration", label: "全局配准" }
    ]
  }
];

const currentAlgorithmSchema = computed(() => {
  if (!currentAlgorithmKey.value) {
    return null;
  }
  return algorithmSchemas[currentAlgorithmKey.value] || null;
});

function emitEvent(name: string): void {
  window.dispatchEvent(new CustomEvent(name));
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value));
}

function setSectionRatios(top: number, middle: number, bottom: number): void {
  const sum = top + middle + bottom;
  if (sum <= 0) {
    return;
  }
  sectionRatios.value = {
    top: top / sum,
    middle: middle / sum,
    bottom: bottom / sum
  };
}

function stopResize(): void {
  if (!resizeDragState.value) {
    return;
  }
  resizeDragState.value = null;
  window.removeEventListener("pointermove", onResizeMove);
  window.removeEventListener("pointerup", stopResize);
  window.removeEventListener("pointercancel", stopResize);
  document.body.classList.remove("ccw-left-resize-active");
}

function onResizeMove(event: PointerEvent): void {
  const state = resizeDragState.value;
  if (!state) {
    return;
  }

  const delta = event.clientY - state.startY;
  let nextTop = state.topPx;
  let nextMiddle = state.middlePx;
  let nextBottom = state.bottomPx;

  if (state.handle === "top-middle") {
    const minTop = MIN_SECTION_HEIGHT;
    const maxTop = state.availableHeight - state.bottomPx - MIN_SECTION_HEIGHT;
    if (maxTop <= minTop) {
      return;
    }
    nextTop = clamp(state.topPx + delta, minTop, maxTop);
    nextMiddle = state.middlePx - (nextTop - state.topPx);
  } else {
    const minMiddle = MIN_SECTION_HEIGHT;
    const maxMiddle = state.availableHeight - state.topPx - MIN_SECTION_HEIGHT;
    if (maxMiddle <= minMiddle) {
      return;
    }
    nextMiddle = clamp(state.middlePx + delta, minMiddle, maxMiddle);
    nextBottom = state.bottomPx - (nextMiddle - state.middlePx);
  }

  setSectionRatios(nextTop, nextMiddle, nextBottom);
}

function startResize(handle: ResizeHandle, event: PointerEvent): void {
  const root = resizableStackRef.value;
  if (!root) {
    return;
  }

  const rect = root.getBoundingClientRect();
  const availableHeight = rect.height - RESIZE_HANDLE_HEIGHT * 2;
  if (availableHeight <= MIN_SECTION_HEIGHT * 3) {
    return;
  }

  resizeDragState.value = {
    handle,
    startY: event.clientY,
    availableHeight,
    topPx: sectionRatios.value.top * availableHeight,
    middlePx: sectionRatios.value.middle * availableHeight,
    bottomPx: sectionRatios.value.bottom * availableHeight
  };

  document.body.classList.add("ccw-left-resize-active");
  window.addEventListener("pointermove", onResizeMove);
  window.addEventListener("pointerup", stopResize);
  window.addEventListener("pointercancel", stopResize);
}

async function openUploadDialog(): Promise<void> {
  if (isCollapsed.value) {
    settingsStore.leftSidebarCollapsed = false;
    await nextTick();
    await nextTick();
  }
  const input = uploadRef.value?.$el.querySelector("input[type='file']") as HTMLInputElement | null;
  if (input) {
    input.click();
    return;
  }

  // Fallback path for cases where the upload component is still mounting.
  const fallbackInput = document.createElement("input");
  fallbackInput.type = "file";
  fallbackInput.accept = acceptAttr;
  fallbackInput.style.display = "none";
  fallbackInput.onchange = () => {
    const picked = fallbackInput.files?.[0];
    if (picked) {
      void handleUpload(picked);
    }
    fallbackInput.remove();
  };
  document.body.appendChild(fallbackInput);
  fallbackInput.click();
}

async function ensureCurrentProjectId(): Promise<number> {
  if (projectStore.currentProjectId) {
    return projectStore.currentProjectId;
  }
  await projectStore.bootstrapWorkspace();
  if (!projectStore.currentProjectId) {
    throw new Error("当前项目尚未初始化，请稍后重试");
  }
  return projectStore.currentProjectId;
}

function beforeUpload(raw: UploadRawFile): boolean {
  if (!isAcceptedPointCloud(raw)) {
    ElMessage.error("文件格式不支持，请上传 .las/.laz/.ply/.pcd/.xyz/.e57");
    return false;
  }
  return true;
}

async function onUploadChange(file: UploadFile): Promise<void> {
  if (!file.raw) {
    return;
  }
  await handleUpload(file.raw);
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => window.setTimeout(resolve, ms));
}

function toEpoch(value?: string): number {
  if (!value) {
    return 0;
  }
  const parsed = Date.parse(value);
  return Number.isFinite(parsed) ? parsed : 0;
}

function stripExtension(name: string): string {
  return name.replace(/\.[^.]+$/, "");
}

function pickUploadedDatasetId(file: File, uploadStartedAt: number, explicitId: number | null): number | null {
  if (explicitId) {
    return explicitId;
  }

  const expectedName = stripExtension(file.name).trim();
  const matchingByName = projectStore.datasets
    .filter((item) => (item.name || "").trim() === expectedName)
    .map((item) => ({ id: item.id, createdAt: toEpoch(item.createdAt || item.updatedAt) }))
    .sort((a, b) => b.createdAt - a.createdAt);

  const recentMatch = matchingByName.find((item) => item.createdAt >= uploadStartedAt - 90_000);
  if (recentMatch) {
    return recentMatch.id;
  }
  if (matchingByName.length > 0) {
    return matchingByName[0].id;
  }

  const newestByCreatedAt = projectStore.datasets
    .map((item) => ({ id: item.id, createdAt: toEpoch(item.createdAt || item.updatedAt) }))
    .sort((a, b) => b.createdAt - a.createdAt)[0];
  if (newestByCreatedAt) {
    return newestByCreatedAt.id;
  }

  return null;
}

async function refreshDatasetsWithRetry(expectedDatasetId: number | null, attempts = 6): Promise<void> {
  for (let index = 0; index < attempts; index += 1) {
    await projectStore.refreshDatasets();
    if (!expectedDatasetId || projectStore.datasets.some((item) => item.id === expectedDatasetId)) {
      return;
    }
    await sleep(400);
  }
}

async function handleUpload(file: File): Promise<void> {
  if (!isAcceptedPointCloud(file)) {
    ElMessage.error("文件格式不支持");
    return;
  }

  uploading.value = true;
  uploadProgress.value = 0;

  try {
    const uploadStartedAt = Date.now();
    const projectId = await ensureCurrentProjectId();
    const chunkCount = Math.ceil(file.size / CHUNK_SIZE);
    projectStore.pushLog("info", `开始上传：${file.name}，共 ${chunkCount} 片`);

    const initResult = await uploadPointCloudInChunks(file, (p) => {
      uploadProgress.value = p;
    }, 3, projectId);

    taskStore.upsertTask({
      id: initResult.id,
      type: "upload",
      name: `上传 ${file.name}`,
      status: "running",
      progress: 0,
      startedAt: new Date().toISOString()
    });
    taskStore.updateTaskProgress(initResult.id, 100, "上传完成");
    uploadProgress.value = 100;
    uploading.value = false;
    projectStore.pushLog("info", `上传完成：${file.name}`);

    const uploadedDatasetId = typeof initResult.datasetId === "number" ? initResult.datasetId : null;
    await refreshDatasetsWithRetry(uploadedDatasetId);

    let targetDatasetId: number | null = pickUploadedDatasetId(file, uploadStartedAt, uploadedDatasetId);
    if (!targetDatasetId) {
      const latest = projectStore.recentFiles[0];
      const parsed = latest ? Number(latest.id) : NaN;
      targetDatasetId = Number.isFinite(parsed) ? parsed : null;
    }

    if (targetDatasetId) {
      projectStore.pushLog("info", `上传后选中数据集 #${targetDatasetId}`);
      projectStore.selectDatasetById(targetDatasetId);
      void projectStore.ensureDatasetPreview(targetDatasetId).catch((error) => {
        const message = error instanceof Error ? error.message : "预览生成失败";
        projectStore.pushLog("error", `上传成功但预览失败：${message}`);
      });
    } else if (!projectStore.recentFiles.length) {
      projectStore.pushLog("warning", "上传成功，但最近文件列表为空");
      ElMessage.warning("上传成功，但最近文件列表未刷新，请切换项目后重试");
    }
  } catch (error) {
    uploading.value = false;
    projectStore.pushLog("error", `上传失败：${file.name}`);
    ElMessage.error(error instanceof Error ? error.message : "上传失败");
  } finally {
    uploadRef.value?.clearFiles();
  }
}

function mapCloudExportFormat(value: string): string {
  if (value === "ply") {
    return "PLY";
  }
  if (value === "pcd") {
    return "PCD";
  }
  return "LAS";
}

async function resolveCropArgument(): Promise<string | null> {
  if (!exportCrop.value) {
    return null;
  }

  const range = projectStore.selectedNode?.range;
  if (range) {
    return `${range.x[0]}:${range.y[0]}:${range.z[0]}:${range.x[1]}:${range.y[1]}:${range.z[1]}`;
  }

  const result = await ElMessageBox.prompt("请输入裁剪范围：xmin:ymin:zmin:xmax:ymax:zmax", "区域裁剪", {
    inputValue: "-1:-1:-1:1:1:1",
    confirmButtonText: "确认",
    cancelButtonText: "取消"
  }).catch(() => null);
  const cropInput =
    result && typeof result === "object" && "value" in result && typeof result.value === "string"
      ? result.value.trim()
      : "";
  if (!cropInput) {
    return null;
  }
  const values = cropInput.split(":").map((item: string) => Number(item.trim()));
  if (values.length !== 6 || values.some((item) => !Number.isFinite(item))) {
    ElMessage.error("裁剪范围格式错误");
    return null;
  }
  return values.join(":");
}

async function handleExport(): Promise<void> {
  const selectedDataset = projectStore.selectedDataset;
  if (!selectedDataset) {
    ElMessage.warning("请先选择一个数据集");
    return;
  }

  const cropArg = await resolveCropArgument();
  if (exportCrop.value && !cropArg) {
    return;
  }

  try {
    const task = await createCloudCompareTask(selectedDataset.id, {
      commands: cropArg ? ["-CROP", cropArg] : [],
      outputName: `${selectedDataset.name}_export_${exportFormat.value}_${exportCrs.value.replace(/[:\s]/g, "_")}`,
      cloudFormat: mapCloudExportFormat(exportFormat.value),
      saveClouds: true,
      saveMeshes: false
    });

    const taskId = String(task.id);
    const title = `导出 ${selectedDataset.name}`;
    taskStore.upsertTask({
      id: taskId,
      type: "export",
      name: title,
      status: "running",
      progress: 0,
      startedAt: new Date().toISOString()
    });
    projectStore.pushLog("info", `导出任务已创建 #${taskId}，格式=${exportFormat.value}，CRS=${exportCrs.value}，裁剪=${exportCrop.value}`);

    const unsubscribe = subscribeTaskProgress(taskId, (event) => {
      if (event.type === "TASK_PROGRESS") {
        taskStore.updateTaskProgress(event.taskId, event.progress, event.message);
        return;
      }
      if (event.type === "TASK_COMPLETED") {
        taskStore.updateTaskProgress(event.taskId, 100, event.message ?? "导出完成");
        void (async () => {
          await projectStore.refreshDatasets();
          const createdId = Number(event.resultPointCloudId);
          if (Number.isFinite(createdId)) {
            projectStore.selectDatasetById(createdId);
            projectStore.downloadDatasetByNodeId(`dataset-${createdId}`);
          } else {
            projectStore.downloadSelectedDataset();
          }
        })();
        unsubscribe();
        ElMessage.success("导出完成，已开始下载");
        return;
      }
      if (event.type === "TASK_FAILED") {
        taskStore.upsertTask({
          id: taskId,
          type: "export",
          name: title,
          status: "failed",
          progress: event.progress,
          message: event.message,
          startedAt: new Date().toISOString(),
          finishedAt: new Date().toISOString()
        });
        unsubscribe();
        ElMessage.error(event.message || "导出失败");
      }
    });
  } catch (error) {
    projectStore.pushLog("error", `导出失败：${error instanceof Error ? error.message : "unknown"}`);
    ElMessage.error(error instanceof Error ? error.message : "导出失败");
  }
}

function onOpenRecent(file: RecentFile): void {
  projectStore.pushLog("info", `打开最近文件：${file.name}`);
  projectStore.openRecentFileById(file.id);
}

function applyPreset(view: "front" | "back" | "left" | "right" | "top" | "bottom"): void {
  window.dispatchEvent(new CustomEvent("ccw:view-preset", { detail: view }));
}

function openAlgorithm(key: string): void {
  currentAlgorithmKey.value = key;
  algorithmDialogVisible.value = true;
}

async function runAlgorithm(params: Record<string, string | number | boolean>): Promise<void> {
  if (!currentAlgorithmSchema.value) {
    return;
  }

  const type = currentAlgorithmSchema.value.type;
  const title = currentAlgorithmSchema.value.title;
  const selectedIds = projectStore.selectedDatasetIds.slice(0, 2);
  const datasetId = selectedIds[0] ?? projectStore.selectedDatasetId;
  if (!datasetId) {
    ElMessage.warning("请先在右侧场景树勾选数据源");
    return;
  }

  const requiresSecondary = new Set(["icp_registration", "feature_registration", "global_registration"]);
  let extraDatasetId: number | null = null;
  if (requiresSecondary.has(type)) {
    if (selectedIds.length < 2) {
      ElMessage.warning("该算法需要 2 个数据源，请在右侧场景树勾选两个点云");
      return;
    }
    extraDatasetId = selectedIds[1];
  }

  try {
    const response = await executeAlgorithm(type, {
      objectId: datasetId,
      extraDatasetId,
      params: { ...params }
    });

    const task: TaskItem = {
      id: response.taskId,
      type,
      name: title,
      status: "running",
      progress: 0,
      startedAt: new Date().toISOString()
    };
    taskStore.upsertTask(task);
    projectStore.pushLog("info", `算法启动：${title}`);

    const unsubscribe = subscribeTaskProgress(
      response.taskId,
      (event) => {
        if (event.type === "TASK_PROGRESS") {
          taskStore.updateTaskProgress(event.taskId, event.progress, event.message);
          return;
        }
        if (event.type === "TASK_COMPLETED") {
          taskStore.updateTaskProgress(event.taskId, 100, "任务完成");
          projectStore.pushLog("info", `算法完成：${title}`);
          ElMessage.success(`算法执行完成：${title}`);
          if (event.resultPointCloudId) {
            const createdId = Number(event.resultPointCloudId);
            if (Number.isFinite(createdId)) {
              void (async () => {
                await projectStore.refreshDatasets();
                projectStore.selectDatasetById(createdId);
              })();
            } else {
              void projectStore.refreshDatasets();
            }
          } else {
            void projectStore.refreshDatasets();
          }
          unsubscribe();
          return;
        }
        if (event.type === "TASK_FAILED") {
          taskStore.upsertTask({
            ...task,
            status: "failed",
            progress: event.progress,
            message: event.message,
            finishedAt: new Date().toISOString()
          });
          const reason = event.message?.trim() ? event.message.trim() : "未知错误";
          projectStore.pushLog("error", `算法失败：${title}，原因：${reason}`);
          ElMessage.error(`算法失败：${title}，原因：${reason}`);
          unsubscribe();
        }
      },
      () => {
        projectStore.pushLog("error", `任务订阅失败：${title}`);
      }
    );
  } catch (error) {
    projectStore.pushLog("error", `算法调用失败：${title}`);
    ElMessage.error(error instanceof Error ? error.message : "算法执行失败");
  }
}

const openFileHandler = (): void => {
  openUploadDialog();
};

const runAlgorithmHandler = (event: Event): void => {
  const custom = event as CustomEvent<string>;
  if (!custom.detail) {
    return;
  }
  openAlgorithm(custom.detail);
};

onMounted(() => {
  window.addEventListener("ccw:open-file", openFileHandler);
  window.addEventListener("ccw:run-algo", runAlgorithmHandler as EventListener);
});

onBeforeUnmount(() => {
  stopResize();
  window.removeEventListener("ccw:open-file", openFileHandler);
  window.removeEventListener("ccw:run-algo", runAlgorithmHandler as EventListener);
});
</script>

<style scoped>
.left-sidebar {
  height: 100%;
  min-height: 0;
  overflow: hidden;
  background: var(--ccw-color-panel);
  color: var(--ccw-color-text);
  border-right: 1px solid var(--ccw-color-panel-border);
  display: flex;
  flex-direction: column;
  padding: 8px 10px 10px;
  gap: 8px;
}

.left-sidebar.collapsed {
  padding: 8px;
}

.sidebar-top-actions {
  display: flex;
  justify-content: flex-end;
}

.resizable-stack {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 1fr;
}

.top-section,
.middle-section,
.bottom-section {
  border: 1px solid var(--ccw-color-panel-border);
  border-radius: 8px;
  padding: 10px 10px 10px 12px;
  overflow: auto;
  min-height: 0;
}

.resize-handle {
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: row-resize;
  touch-action: none;
}

.resize-handle-line {
  width: calc(100% - 8px);
  height: 2px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.7);
  transition: background-color 0.2s ease;
}

.resize-handle:hover .resize-handle-line {
  background: rgba(64, 158, 255, 0.95);
}

.upload-box {
  margin-top: 6px;
}

.upload-box :deep(.el-upload-dragger) {
  min-height: 86px;
  padding: 10px 8px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.upload-icon {
  font-size: 18px;
  margin-bottom: 2px;
}

.upload-text {
  font-size: 12px;
  line-height: 1.2;
}

.upload-hint {
  font-size: 11px;
  color: var(--ccw-color-muted);
  margin-top: 2px;
  line-height: 1.2;
}

.upload-progress {
  margin-top: 6px;
}

.row-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  margin-top: 8px;
  align-items: center;
}

.recent-collapse {
  margin-top: 8px;
}

.recent-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.recent-item {
  display: flex;
  gap: 8px;
  padding: 6px;
  border-radius: 6px;
  background: rgba(15, 23, 42, 0.45);
  cursor: pointer;
}

.recent-item:hover {
  background: rgba(64, 158, 255, 0.16);
}

.recent-item:hover .name {
  color: #94a3b8;
}

.thumb {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: #f472b6;
  flex-shrink: 0;
}

.recent-meta {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.name {
  font-size: 12px;
  color: #e2e8f0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sub {
  font-size: 11px;
  color: #94a3b8;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.mode-row {
  width: 100%;
  margin-top: 10px;
}

.mode-main-button,
.mode-box-button {
  width: 100%;
}

.view-preset-grid {
  margin-top: 10px;
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px;
}

.assist-actions {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.algorithm-list {
  display: grid;
  grid-template-columns: 1fr;
  gap: 8px;
}

.collapsed-actions {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

@media (max-width: 1440px) {
  .row-grid {
    grid-template-columns: 1fr;
  }
}

:global(body.ccw-left-resize-active) {
  user-select: none;
  cursor: row-resize;
}
</style>
