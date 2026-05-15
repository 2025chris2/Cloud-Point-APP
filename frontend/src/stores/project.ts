import { computed, ref } from "vue";
import { defineStore } from "pinia";
import type { RecentFile, SceneNode, TimelineLog } from "@/types/domain";
import { CommandHistory, type Command } from "@/utils/commandHistory";
import { safeLocalStorage } from "@/utils/storage";
import {
  type BackendDataset,
  type BackendProject,
  createCloudCompareTask,
  createProject,
  createPotreeTask,
  deleteDataset,
  listDatasets,
  listProjects,
  renameDataset,
  resolveDatasetDownloadUrl,
  resolvePreviewUrl,
  waitTaskCompleted
} from "@/services/backend";

const SNAPSHOT_PREFIX = "ccw:snapshot:";
const RANGE_ABS_LIMIT = 1e15;

function walkNodes(nodes: SceneNode[], visit: (node: SceneNode, parent: SceneNode | null) => void, parent: SceneNode | null = null): void {
  for (const node of nodes) {
    visit(node, parent);
    if (node.children?.length) {
      walkNodes(node.children, visit, node);
    }
  }
}

function findNodeById(nodes: SceneNode[], id: string): SceneNode | null {
  let target: SceneNode | null = null;
  walkNodes(nodes, (node) => {
    if (node.id === id) {
      target = node;
    }
  });
  return target;
}

function nodeIdOfDataset(datasetId: number): string {
  return `dataset-${datasetId}`;
}

function datasetIdFromNodeId(nodeId: string): number | null {
  if (!nodeId.startsWith("dataset-")) {
    return null;
  }
  const value = Number(nodeId.slice("dataset-".length));
  return Number.isFinite(value) ? value : null;
}

function formatTime(value?: string): string {
  if (!value) {
    return new Date().toLocaleString("zh-CN", { hour12: false });
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return new Date().toLocaleString("zh-CN", { hour12: false });
  }
  return date.toLocaleString("zh-CN", { hour12: false });
}

function formatDensity(pointCount?: number | null): number | undefined {
  if (!pointCount || pointCount <= 0) {
    return undefined;
  }
  if (pointCount >= 1_000_000) {
    return Number((pointCount / 1_000_000).toFixed(2));
  }
  return Number((pointCount / 100_000).toFixed(2));
}

function normalizePointCount(value: number | null | undefined): number | undefined {
  if (value === null || value === undefined) {
    return undefined;
  }
  const pointCount = Number(value);
  if (!Number.isFinite(pointCount) || pointCount < 0) {
    return undefined;
  }
  return Math.round(pointCount);
}

function normalizeRange(
  value:
    | {
        x: [number, number];
        y: [number, number];
        z: [number, number];
      }
    | null
    | undefined
):
  | {
      x: [number, number];
      y: [number, number];
      z: [number, number];
    }
  | undefined {
  if (!value) {
    return undefined;
  }

  const numbers = [
    Number(value.x?.[0]),
    Number(value.x?.[1]),
    Number(value.y?.[0]),
    Number(value.y?.[1]),
    Number(value.z?.[0]),
    Number(value.z?.[1])
  ];
  if (numbers.some((item) => !Number.isFinite(item) || Math.abs(item) > RANGE_ABS_LIMIT)) {
    return undefined;
  }

  return {
    x: [Math.min(numbers[0], numbers[1]), Math.max(numbers[0], numbers[1])],
    y: [Math.min(numbers[2], numbers[3]), Math.max(numbers[2], numbers[3])],
    z: [Math.min(numbers[4], numbers[5]), Math.max(numbers[4], numbers[5])]
  };
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => window.setTimeout(resolve, ms));
}

export const useProjectStore = defineStore("project", () => {
  const projects = ref<BackendProject[]>([]);
  const datasets = ref<BackendDataset[]>([]);

  const currentProjectId = ref<number | null>(null);
  const currentProjectName = ref("PointCloud Workspace");

  const sceneTree = ref<SceneNode[]>([]);
  const selectedNodeId = ref("");
  const selectedDatasetIds = ref<number[]>([]);
  const recentFiles = ref<RecentFile[]>([]);
  const logs = ref<TimelineLog[]>([]);

  const loadingProjects = ref(false);
  const loadingDatasets = ref(false);

  const history = new CommandHistory(50);
  const historyTick = ref(0);

  const selectedNode = computed(() => findNodeById(sceneTree.value, selectedNodeId.value));

  const selectedDatasetId = computed<number | null>(() => {
    const selected = selectedNode.value;
    if (selected?.datasetId) {
      return selected.datasetId;
    }
    return datasetIdFromNodeId(selectedNodeId.value);
  });

  const selectedDataset = computed<BackendDataset | null>(() => {
    if (!selectedDatasetId.value) {
      return null;
    }
    return datasets.value.find((item) => item.id === selectedDatasetId.value) ?? null;
  });

  const totalPointCount = computed(() => datasets.value.reduce((sum, item) => sum + (item.pointCount ?? 0), 0));

  const canUndo = computed(() => {
    historyTick.value;
    return history.canUndo();
  });

  const canRedo = computed(() => {
    historyTick.value;
    return history.canRedo();
  });

  function pushLog(level: TimelineLog["level"], message: string): void {
    logs.value.unshift({
      id: crypto.randomUUID(),
      level,
      message,
      timestamp: new Date().toLocaleString("zh-CN", { hour12: false })
    });
  }

  function normalizeSelectedDatasetIds(ids: number[]): number[] {
    const existing = new Set(datasets.value.map((item) => item.id));
    const normalized: number[] = [];
    for (const id of ids) {
      if (!Number.isFinite(id) || !existing.has(id) || normalized.includes(id)) {
        continue;
      }
      normalized.push(id);
      if (normalized.length >= 2) {
        break;
      }
    }
    return normalized;
  }

  function syncSelectedDatasetIds(): void {
    const normalized = normalizeSelectedDatasetIds(selectedDatasetIds.value);
    if (normalized.length > 0) {
      selectedDatasetIds.value = normalized;
      return;
    }
    if (selectedDatasetId.value && datasets.value.some((item) => item.id === selectedDatasetId.value)) {
      selectedDatasetIds.value = [selectedDatasetId.value];
      return;
    }
    selectedDatasetIds.value = [];
  }

  function selectNode(id: string): void {
    selectedNodeId.value = id;
  }

  function selectDatasetById(datasetId: number): void {
    selectedNodeId.value = nodeIdOfDataset(datasetId);
    selectedDatasetIds.value = normalizeSelectedDatasetIds([datasetId, ...selectedDatasetIds.value]);
  }

  function setSelectedDatasetIds(ids: number[]): void {
    selectedDatasetIds.value = normalizeSelectedDatasetIds(ids);
    if (selectedDatasetIds.value.length > 0) {
      selectedNodeId.value = nodeIdOfDataset(selectedDatasetIds.value[0]);
    }
  }

  function tryAddSelectedDatasetId(datasetId: number): boolean {
    const normalized = normalizeSelectedDatasetIds([datasetId]);
    if (normalized.length === 0) {
      return false;
    }
    if (selectedDatasetIds.value.includes(datasetId)) {
      return true;
    }
    if (selectedDatasetIds.value.length >= 2) {
      return false;
    }
    selectedDatasetIds.value = [...selectedDatasetIds.value, datasetId];
    return true;
  }

  function removeSelectedDatasetId(datasetId: number): void {
    selectedDatasetIds.value = selectedDatasetIds.value.filter((id) => id !== datasetId);
  }

  async function runCommand(command: Command): Promise<void> {
    await history.execute(command);
    historyTick.value += 1;
    pushLog("info", `执行操作: ${command.label}`);
  }

  async function undo(): Promise<void> {
    const command = await history.undo();
    if (!command) {
      return;
    }
    historyTick.value += 1;
    pushLog("info", `撤销操作: ${command.label}`);
  }

  async function redo(): Promise<void> {
    const command = await history.redo();
    if (!command) {
      return;
    }
    historyTick.value += 1;
    pushLog("info", `重做操作: ${command.label}`);
  }

  async function toggleVisibility(id: string): Promise<void> {
    const node = findNodeById(sceneTree.value, id);
    if (!node) {
      return;
    }

    const oldValue = node.visible;
    await runCommand({
      id: `toggle-${id}`,
      label: `可见性切换(${node.label})`,
      execute: () => {
        node.visible = !oldValue;
      },
      undo: () => {
        node.visible = oldValue;
      }
    });
  }

  async function renameNode(id: string, name: string): Promise<void> {
    const node = findNodeById(sceneTree.value, id);
    if (!node || !name.trim()) {
      return;
    }
    const oldName = node.label;
    const newName = name.trim();
    await runCommand({
      id: `rename-${id}`,
      label: `重命名(${oldName} -> ${newName})`,
      execute: () => {
        node.label = newName;
      },
      undo: () => {
        node.label = oldName;
      }
    });
  }

  function updateSelectedRender(params: Partial<NonNullable<SceneNode["render"]>>): void {
    const node = selectedNode.value;
    if (!node || node.type !== "pointcloud") {
      return;
    }
    node.render = {
      pointSize: node.render?.pointSize ?? 1,
      opacity: node.render?.opacity ?? 100,
      shadingMode: node.render?.shadingMode ?? "rgb",
      colorRange: node.render?.colorRange ?? [0, 100],
      ...params
    };
  }

  function updateSelectedTransform(
    params: Partial<Pick<SceneNode, "position" | "rotation" | "scale">> & {
      rotationMode?: SceneNode["rotationMode"];
    }
  ): void {
    const node = selectedNode.value;
    if (!node) {
      return;
    }
    if (params.position) {
      node.position = { ...params.position };
    }
    if (params.rotation) {
      node.rotation = { ...params.rotation };
    }
    if (params.rotationMode) {
      node.rotationMode = params.rotationMode;
    }
    if (params.scale) {
      node.scale = { ...params.scale };
    }
  }

  function updateDatasetRuntimeStats(
    datasetId: number,
    payload: {
      pointCount?: number | null;
      range?:
        | {
            x: [number, number];
            y: [number, number];
            z: [number, number];
          }
        | null;
      memoryUsage?: string | null;
    }
  ): void {
    if (!Number.isFinite(datasetId)) {
      return;
    }

    const normalizedPointCount = normalizePointCount(payload.pointCount);
    const normalizedRange = normalizeRange(payload.range);

    const dataset = datasets.value.find((item) => item.id === datasetId);
    if (dataset && normalizedPointCount !== undefined) {
      dataset.pointCount = normalizedPointCount;
    }

    const node = findNodeById(sceneTree.value, nodeIdOfDataset(datasetId));
    if (!node || node.type !== "pointcloud") {
      return;
    }

    if (normalizedPointCount !== undefined) {
      node.pointCount = normalizedPointCount;
      node.density = normalizedPointCount === 0 ? 0 : formatDensity(normalizedPointCount);
    }
    if (normalizedRange) {
      node.range = normalizedRange;
    }
    if (payload.memoryUsage !== undefined && payload.memoryUsage !== null) {
      const memoryUsage = String(payload.memoryUsage).trim();
      if (memoryUsage) {
        node.memoryUsage = memoryUsage;
      }
    }
  }

  function addRecentFile(file: RecentFile): void {
    recentFiles.value = [file, ...recentFiles.value.filter((item) => item.id !== file.id)].slice(0, 10);
  }

  function rebuildSceneTree(): void {
    const pointCloudChildren: SceneNode[] = datasets.value
      .slice()
      .sort((a, b) => {
        const aTime = Date.parse(a.updatedAt || a.createdAt || "") || 0;
        const bTime = Date.parse(b.updatedAt || b.createdAt || "") || 0;
        return bTime - aTime;
      })
      .map((dataset) => ({
        id: nodeIdOfDataset(dataset.id),
        datasetId: dataset.id,
        previewKey: resolvePreviewUrl(dataset),
        datasetStatus: dataset.status,
        label: dataset.name,
        type: "pointcloud",
        visible: true,
        color: "#7dd3fc",
        pointCount: dataset.pointCount ?? 0,
        density: formatDensity(dataset.pointCount),
        format: dataset.format ?? "-",
        memoryUsage: dataset.fileSize ? `${(dataset.fileSize / (1024 * 1024)).toFixed(2)} MB` : "-",
        render: {
          pointSize: 1.8,
          opacity: 100,
          shadingMode: "rgb",
          colorRange: [0, 100]
        },
        position: { x: 0, y: 0, z: 0 },
        rotation: { x: 0, y: 0, z: 0 },
        rotationMode: "euler",
        scale: { x: 1, y: 1, z: 1 }
      }));

    sceneTree.value = [
      {
        id: "root-project",
        label: currentProjectName.value,
        type: "root",
        visible: true,
        children: [
          {
            id: "group-pointcloud",
            label: "点云",
            type: "group",
            visible: true,
            children: pointCloudChildren
          },
          {
            id: "group-mesh",
            label: "网格",
            type: "group",
            visible: true,
            children: []
          },
          {
            id: "group-annotation",
            label: "标注",
            type: "group",
            visible: true,
            children: []
          },
          {
            id: "group-measure",
            label: "测量",
            type: "group",
            visible: true,
            children: []
          }
        ]
      }
    ];

    const selectedExists = !!findNodeById(sceneTree.value, selectedNodeId.value);
    if (!selectedExists) {
      selectedNodeId.value = pointCloudChildren[0]?.id ?? "root-project";
    }
    syncSelectedDatasetIds();
  }

  function rebuildRecentFiles(): void {
    recentFiles.value = datasets.value
      .slice()
      .sort((a, b) => {
        const aTime = Date.parse(a.updatedAt || a.createdAt || "") || 0;
        const bTime = Date.parse(b.updatedAt || b.createdAt || "") || 0;
        return bTime - aTime;
      })
      .slice(0, 10)
      .map((dataset) => ({
        id: String(dataset.id),
        name: `${dataset.name}${dataset.format ? `.${dataset.format.toLowerCase()}` : ""}`,
        time: formatTime(dataset.updatedAt || dataset.createdAt),
        size: dataset.fileSize ?? 0
      }));
  }

  async function refreshDatasets(): Promise<void> {
    if (!currentProjectId.value) {
      datasets.value = [];
      selectedDatasetIds.value = [];
      rebuildSceneTree();
      rebuildRecentFiles();
      return;
    }

    loadingDatasets.value = true;
    try {
      datasets.value = await listDatasets(currentProjectId.value);
      rebuildSceneTree();
      rebuildRecentFiles();
    } finally {
      loadingDatasets.value = false;
    }
  }

  async function switchProject(projectId: number): Promise<void> {
    const project = projects.value.find((item) => item.id === projectId) ?? null;
    currentProjectId.value = projectId;
    currentProjectName.value = project?.name ?? `Project ${projectId}`;
    await refreshDatasets();
  }

  async function bootstrapWorkspace(): Promise<void> {
    loadingProjects.value = true;
    try {
      const result = await listProjects();
      projects.value = result;
      if (projects.value.length === 0) {
        const created = await createProject("PointCloud Project", "Auto-created project");
        projects.value = [created];
      }
      const first = projects.value[0];
      await switchProject(first.id);
      pushLog("info", `项目已加载: ${first.name}`);
    } catch (error) {
      pushLog("error", `项目加载失败: ${error instanceof Error ? error.message : "unknown"}`);
      throw error;
    } finally {
      loadingProjects.value = false;
    }
  }

  async function ensureDatasetPreview(datasetId: number): Promise<BackendDataset | null> {
    let dataset = datasets.value.find((item) => item.id === datasetId) ?? null;
    if (!dataset) {
      return null;
    }
    if (resolvePreviewUrl(dataset)) {
      return dataset;
    }

    const ensurePreviewByPolling = async (attempts: number, intervalMs: number): Promise<BackendDataset | null> => {
      for (let i = 0; i < attempts; i += 1) {
        await refreshDatasets();
        const current = datasets.value.find((item) => item.id === datasetId) ?? null;
        if (current?.previewKey) {
          return current;
        }
        await sleep(intervalMs);
      }
      return null;
    };

    const task = await createPotreeTask(datasetId);
    pushLog("info", `开始生成预览: ${dataset.name}`);
    const finalTask = await waitTaskCompleted(task.id);
    if (finalTask.status === "COMPLETED") {
      const ready = await ensurePreviewByPolling(6, 500);
      if (ready?.previewKey) {
        return ready;
      }
      throw new Error("Preview file is not available");
    }

    // Potree conversion may race with another task for the same dataset.
    // If another task has already finished, previewKey can appear shortly after this failure.
    const fromRace = await ensurePreviewByPolling(10, 600);
    if (fromRace?.previewKey) {
      return fromRace;
    }

    const failedMessage = finalTask.message || "Potree conversion failed";
    const canRetry = /another POTREE_CONVERT task is running|Failed to finalize potree output directory/i.test(failedMessage);
    if (!canRetry) {
      throw new Error(failedMessage);
    }

    const retryTask = await createPotreeTask(datasetId);
    const retryFinal = await waitTaskCompleted(retryTask.id);
    if (retryFinal.status !== "COMPLETED") {
      throw new Error(retryFinal.message || failedMessage);
    }
    const retried = await ensurePreviewByPolling(6, 500);
    if (!retried?.previewKey) {
      throw new Error("Preview file is not available");
    }
    return retried;
  }

  async function deleteDatasetByNodeId(nodeId: string): Promise<void> {
    const datasetId = datasetIdFromNodeId(nodeId) ?? findNodeById(sceneTree.value, nodeId)?.datasetId;
    if (!datasetId) {
      return;
    }
    await deleteDataset(datasetId);
    pushLog("warning", `已删除数据集 #${datasetId}`);
    await refreshDatasets();
  }

  async function renameDatasetByNodeId(nodeId: string, name: string): Promise<void> {
    const nextName = name.trim();
    if (!nextName) {
      return;
    }
    const datasetId = datasetIdFromNodeId(nodeId) ?? findNodeById(sceneTree.value, nodeId)?.datasetId;
    if (!datasetId) {
      await renameNode(nodeId, nextName);
      return;
    }
    await renameDataset(datasetId, nextName);
    await refreshDatasets();
    selectDatasetById(datasetId);
    pushLog("info", `数据集已重命名: #${datasetId} -> ${nextName}`);
  }

  function downloadDatasetByNodeId(nodeId: string): void {
    const datasetId = datasetIdFromNodeId(nodeId) ?? findNodeById(sceneTree.value, nodeId)?.datasetId;
    if (!datasetId) {
      return;
    }
    const link = document.createElement("a");
    link.href = resolveDatasetDownloadUrl(datasetId);
    link.target = "_blank";
    link.rel = "noopener";
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
  }

  function downloadSelectedDataset(): void {
    if (!selectedDatasetId.value) {
      return;
    }
    downloadDatasetByNodeId(nodeIdOfDataset(selectedDatasetId.value));
  }

  async function copyDatasetByNodeId(nodeId: string): Promise<number | null> {
    const datasetId = datasetIdFromNodeId(nodeId) ?? findNodeById(sceneTree.value, nodeId)?.datasetId;
    if (!datasetId) {
      return null;
    }
    const dataset = datasets.value.find((item) => item.id === datasetId) ?? null;
    const task = await createCloudCompareTask(datasetId, {
      commands: [],
      outputName: dataset ? `${dataset.name}_copy` : `dataset_${datasetId}_copy`,
      saveClouds: true,
      saveMeshes: false
    });
    pushLog("info", `复制任务已创建: task #${task.id}`);
    return task.id;
  }

  function pickSecondaryDataset(baseDatasetId: number): number | null {
    const isLikelyPointCloud = (format?: string | null): boolean => {
      if (!format) {
        return true;
      }
      const upper = format.toUpperCase();
      return upper !== "TXT" && upper !== "CSV" && upper !== "JSON";
    };
    const byRecencyDesc = (a: BackendDataset, b: BackendDataset): number => {
      const aTime = Date.parse(a.updatedAt || a.createdAt || "") || 0;
      const bTime = Date.parse(b.updatedAt || b.createdAt || "") || 0;
      return bTime - aTime;
    };

    const preferred = datasets.value
      .filter((item) => item.id !== baseDatasetId)
      .filter((item) => item.status === "READY")
      .filter((item) => (item.fileSize ?? 0) > 0)
      .filter((item) => isLikelyPointCloud(item.format))
      .sort(byRecencyDesc)[0];
    if (preferred) {
      return preferred.id;
    }

    const fallback = datasets.value.find((item) => item.id !== baseDatasetId);
    return fallback?.id ?? null;
  }

  function openRecentFileById(recentId: string): void {
    const datasetId = Number(recentId);
    if (!Number.isFinite(datasetId)) {
      return;
    }
    selectDatasetById(datasetId);
  }

  function saveProjectSnapshot(): void {
    const storage = safeLocalStorage();
    if (!storage || !currentProjectId.value) {
      pushLog("warning", "浏览器存储不可用，快照未保存");
      return;
    }

    const payload = {
      projectId: currentProjectId.value,
      projectName: currentProjectName.value,
      selectedNodeId: selectedNodeId.value,
      recentFiles: recentFiles.value,
      sceneTree: sceneTree.value,
      datasets: datasets.value,
      timestamp: new Date().toISOString()
    };
    storage.setItem(`${SNAPSHOT_PREFIX}${currentProjectId.value}`, JSON.stringify(payload));
    pushLog("info", "项目快照已保存到浏览器本地存储");
  }

  function exportSnapshotFile(): void {
    if (!currentProjectId.value) {
      return;
    }
    const payload = {
      projectId: currentProjectId.value,
      projectName: currentProjectName.value,
      selectedNodeId: selectedNodeId.value,
      recentFiles: recentFiles.value,
      sceneTree: sceneTree.value,
      datasets: datasets.value,
      logs: logs.value,
      exportedAt: new Date().toISOString()
    };
    const blob = new Blob([JSON.stringify(payload, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `workspace-project-${currentProjectId.value}.json`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  }

  return {
    projects,
    datasets,
    currentProjectId,
    currentProjectName,
    sceneTree,
    selectedNodeId,
    selectedDatasetIds,
    selectedNode,
    selectedDatasetId,
    selectedDataset,
    recentFiles,
    logs,
    loadingProjects,
    loadingDatasets,
    totalPointCount,
    canUndo,
    canRedo,
    pushLog,
    selectNode,
    selectDatasetById,
    setSelectedDatasetIds,
    tryAddSelectedDatasetId,
    removeSelectedDatasetId,
    toggleVisibility,
    renameNode,
    updateSelectedRender,
    updateSelectedTransform,
    updateDatasetRuntimeStats,
    addRecentFile,
    saveProjectSnapshot,
    exportSnapshotFile,
    undo,
    redo,
    bootstrapWorkspace,
    refreshDatasets,
    switchProject,
    ensureDatasetPreview,
    deleteDatasetByNodeId,
    renameDatasetByNodeId,
    downloadDatasetByNodeId,
    downloadSelectedDataset,
    copyDatasetByNodeId,
    pickSecondaryDataset,
    openRecentFileById
  };
});
