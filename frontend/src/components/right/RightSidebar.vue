<template>
  <aside class="right-sidebar" :class="{ collapsed: isCollapsed }">
    <div class="sidebar-top-actions">
      <el-tooltip :content="isCollapsed ? '展开侧栏' : '折叠侧栏'" placement="left">
        <el-button circle size="small" @click="settingsStore.toggleRightSidebar()">
          <el-icon v-if="isCollapsed"><Expand /></el-icon>
          <el-icon v-else><Fold /></el-icon>
        </el-button>
      </el-tooltip>
    </div>

    <el-tabs v-if="!isCollapsed" v-model="activeTab" class="info-tabs">
      <el-tab-pane label="场景" name="scene">
        <div class="scene-tab-layout">
          <div ref="sceneScrollRef" class="tree-wrap" @contextmenu.prevent @scroll.passive="onSceneScroll">
            <el-tree
              ref="treeRef"
              :data="projectStore.sceneTree"
              :props="treeProps"
              node-key="id"
              draggable
              show-checkbox
              check-strictly
              highlight-current
              default-expand-all
              :current-node-key="projectStore.selectedNodeId"
              :default-checked-keys="checkedNodeKeys"
              @node-click="onNodeClick"
              @check-change="onNodeCheckChange"
              @node-contextmenu="onNodeContextmenu"
            >
              <template #default="{ data }">
                <div class="tree-node">
                  <span class="type-dot" :class="`type-${data.type}`"></span>
                  <span class="node-label">{{ data.label }}</span>
                  <span v-if="data.color" class="color-preview" :style="{ backgroundColor: data.color }"></span>
                  <el-icon v-if="data.locked" size="14"><Lock /></el-icon>
                  <el-switch
                    size="small"
                    :model-value="data.visible"
                    :disabled="data.locked"
                    @click.stop
                    @change="() => projectStore.toggleVisibility(data.id)"
                  />
                </div>
              </template>
            </el-tree>
            <div class="selection-tip">数据源选择：{{ projectStore.selectedDatasetIds.length }} / 2（勾选点云节点）</div>

            <div
              v-if="contextMenu.visible"
              class="context-menu"
              :style="{ left: `${contextMenu.x}px`, top: `${contextMenu.y}px` }"
            >
              <button @click="handleContextAction('rename')">重命名</button>
              <button @click="handleContextAction('copy')">复制</button>
              <button @click="handleContextAction('delete')">删除</button>
              <button @click="handleContextAction('export')">导出</button>
              <button @click="handleContextAction('props')">属性</button>
              <button @click="handleContextAction('focus')">聚焦</button>
            </div>
          </div>
          <div class="scene-horizontal-slider">
            <el-slider
              v-model="sceneScrollPercent"
              :min="0"
              :max="100"
              :step="1"
              :show-tooltip="false"
              :disabled="!sceneScrollable"
              @input="onSceneSliderInput"
            />
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="属性" name="properties">
        <div v-if="projectStore.selectedNode" class="properties-wrap">
          <el-descriptions :title="projectStore.selectedNode.label" :column="1" size="small" border>
            <el-descriptions-item label="类型">{{ typeText(projectStore.selectedNode.type) }}</el-descriptions-item>
            <el-descriptions-item label="文件名">{{ projectStore.selectedNode.label }}</el-descriptions-item>
            <el-descriptions-item label="格式">{{ projectStore.selectedNode.format || '-' }}</el-descriptions-item>
            <el-descriptions-item label="点数">
              {{ projectStore.selectedNode.pointCount !== undefined ? formatPointCount(projectStore.selectedNode.pointCount) : '-' }}
            </el-descriptions-item>
            <el-descriptions-item label="密度">
              {{ projectStore.selectedNode.density !== undefined ? `${projectStore.selectedNode.density} points/m²` : '-' }}
            </el-descriptions-item>
            <el-descriptions-item label="XYZ范围">
              {{ rangeText(projectStore.selectedNode.range) }}
            </el-descriptions-item>
            <el-descriptions-item label="内存">{{ projectStore.selectedNode.memoryUsage || '-' }}</el-descriptions-item>
          </el-descriptions>

          <div v-if="projectStore.selectedNode.type === 'pointcloud'" class="property-block">
            <h4>渲染参数</h4>
            <el-form label-width="90px" size="small">
              <el-form-item label="点大小">
                <el-slider v-model="pointSize" :min="0.1" :max="10" :step="0.1" @change="updateRenderParams" />
              </el-form-item>
              <el-form-item label="透明度">
                <el-slider v-model="opacity" :min="0" :max="100" :step="1" @change="updateRenderParams" />
              </el-form-item>
              <el-form-item label="着色模式">
                <el-select v-model="shadingMode" @change="updateRenderParams">
                  <el-option label="高程" value="elevation" />
                  <el-option label="强度" value="intensity" />
                  <el-option label="RGB" value="rgb" />
                  <el-option label="分类" value="classification" />
                  <el-option label="标量场" value="scalar" />
                </el-select>
              </el-form-item>
              <el-form-item label="色阶范围">
                <el-slider v-model="colorRange" range :min="0" :max="100" @change="updateRenderParams" />
              </el-form-item>
            </el-form>
          </div>

          <div class="property-block">
            <h4>变换参数</h4>
            <el-form label-width="90px" size="small">
              <el-form-item label="位置 X">
                <el-input-number v-model="position.x" :step="0.1" @change="updateTransform" />
              </el-form-item>
              <el-form-item label="位置 Y">
                <el-input-number v-model="position.y" :step="0.1" @change="updateTransform" />
              </el-form-item>
              <el-form-item label="位置 Z">
                <el-input-number v-model="position.z" :step="0.1" @change="updateTransform" />
              </el-form-item>
              <el-form-item label="旋转表示">
                <el-radio-group v-model="rotationType" size="small">
                  <el-radio-button value="euler">欧拉角</el-radio-button>
                  <el-radio-button value="quat">四元数</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <el-form-item label="旋转 X">
                <el-input-number v-model="rotation.x" :step="rotationStep" :min="rotationInputMin" :max="rotationInputMax" @change="updateTransform" />
              </el-form-item>
              <el-form-item label="旋转 Y">
                <el-input-number v-model="rotation.y" :step="rotationStep" :min="rotationInputMin" :max="rotationInputMax" @change="updateTransform" />
              </el-form-item>
              <el-form-item label="旋转 Z">
                <el-input-number v-model="rotation.z" :step="rotationStep" :min="rotationInputMin" :max="rotationInputMax" @change="updateTransform" />
              </el-form-item>
              <el-form-item label="缩放 X">
                <el-input-number v-model="scale.x" :step="0.1" :min="0.01" @change="updateTransform" />
              </el-form-item>
              <el-form-item label="缩放 Y">
                <el-input-number v-model="scale.y" :step="0.1" :min="0.01" @change="updateTransform" />
              </el-form-item>
              <el-form-item label="缩放 Z">
                <el-input-number v-model="scale.z" :step="0.1" :min="0.01" @change="updateTransform" />
              </el-form-item>
            </el-form>
          </div>
        </div>
        <el-empty v-else description="未选择对象" />
      </el-tab-pane>

      <el-tab-pane label="日志" name="logs">
        <div class="log-filter">
          <el-select v-model="logLevelFilter" size="small">
            <el-option label="全部" value="all" />
            <el-option label="信息" value="info" />
            <el-option label="警告" value="warning" />
            <el-option label="错误" value="error" />
          </el-select>
        </div>
        <el-timeline>
          <el-timeline-item
            v-for="log in filteredLogs"
            :key="log.id"
            :type="log.level === 'error' ? 'danger' : log.level === 'warning' ? 'warning' : 'primary'"
            :timestamp="log.timestamp"
            placement="top"
          >
            {{ log.message }}
          </el-timeline-item>
        </el-timeline>
      </el-tab-pane>
      <el-tab-pane label="AI" name="ai">
        <div class="ai-chat">
          <div ref="chatScrollRef" class="ai-messages">
            <div v-for="message in chatMessages" :key="message.id" class="ai-message" :class="message.role">
              <div class="ai-bubble">
                <div class="ai-meta">
                  <span class="ai-role">{{ message.role === 'user' ? '我' : 'AI' }}</span>
                  <span class="ai-time">{{ message.timestamp }}</span>
                </div>
                <div class="ai-text">{{ message.content }}</div>
              </div>
            </div>
            <div v-if="aiSending" class="ai-message assistant">
              <div class="ai-bubble">
                <div class="ai-meta">
                  <span class="ai-role">AI</span>
                  <span class="ai-time">...</span>
                </div>
                <div class="ai-text">正在思考...</div>
              </div>
            </div>
          </div>

          <div class="ai-input">
            <el-input
              v-model="aiDraft"
              type="textarea"
              :autosize="{ minRows: 2, maxRows: 5 }"
              placeholder="请输入问题，Enter 发送，Shift+Enter 换行"
              :disabled="aiSending"
              @keydown.enter.exact.prevent="handleAiSend"
              @compositionstart="handleCompositionStart"
              @compositionend="handleCompositionEnd"
            />
            <div class="ai-actions">
              <div class="ai-hint">模型：DeepSeek V3.2</div>
              <div class="ai-buttons">
                <el-button size="small" @click="clearAiChat" :disabled="chatMessages.length <= 1">清空</el-button>
                <el-button type="primary" size="small" :disabled="!canSendAi" @click="handleAiSend">发送</el-button>
              </div>
            </div>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <div v-else class="collapsed-actions">
      <el-tooltip content="场景" placement="left">
        <el-button circle :type="activeTab === 'scene' ? 'primary' : 'default'" @click="openCollapsedTab('scene')">
          <el-icon><Grid /></el-icon>
        </el-button>
      </el-tooltip>
      <el-tooltip content="属性" placement="left">
        <el-button circle :type="activeTab === 'properties' ? 'primary' : 'default'" @click="openCollapsedTab('properties')">
          <el-icon><Setting /></el-icon>
        </el-button>
      </el-tooltip>
      <el-tooltip content="日志" placement="left">
        <el-button circle :type="activeTab === 'logs' ? 'primary' : 'default'" @click="openCollapsedTab('logs')">
          <el-icon><Document /></el-icon>
        </el-button>
      </el-tooltip>
      <el-tooltip content="AI" placement="left">
        <el-button circle :type="activeTab === 'ai' ? 'primary' : 'default'" @click="openCollapsedTab('ai')">
          <el-icon><ChatDotRound /></el-icon>
        </el-button>
      </el-tooltip>
    </div>
  </aside>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import { ChatDotRound, Document, Expand, Fold, Grid, Lock, Setting } from "@element-plus/icons-vue";
import { useProjectStore } from "@/stores/project";
import { useSettingsStore } from "@/stores/settings";
import { useTaskStore } from "@/stores/task";
import { subscribeTaskProgress } from "@/services/algorithms";
import { requestAiChatCompletion, type AiChatMessage } from "@/services/ai";
import type { RotationMode, SceneNode, TaskItem } from "@/types/domain";
import { formatPointCount } from "@/utils/number";

type RightTab = "scene" | "properties" | "logs" | "ai";
type ChatRole = "user" | "assistant";

interface ChatMessage {
  id: string;
  role: ChatRole;
  content: string;
  timestamp: string;
}

const settingsStore = useSettingsStore();
const projectStore = useProjectStore();
const taskStore = useTaskStore();
const activeTab = ref<RightTab>("scene");
const logLevelFilter = ref<"all" | "info" | "warning" | "error">("all");
const rotationType = ref<RotationMode>("euler");
const isCollapsed = computed(() => settingsStore.rightSidebarCollapsed);

const pointSize = ref(1);
const opacity = ref(100);
const shadingMode = ref<"elevation" | "intensity" | "rgb" | "classification" | "scalar">("rgb");
const colorRange = ref<[number, number]>([0, 100]);
const treeRef = ref<any>(null);
const sceneScrollRef = ref<HTMLElement | null>(null);
const chatScrollRef = ref<HTMLDivElement | null>(null);
let syncingCheckedKeys = false;
const sceneScrollPercent = ref(0);
const sceneScrollable = ref(false);
const aiDraft = ref("");
const aiSending = ref(false);
const aiComposing = ref(false);

const AI_GREETING = "你好，我是AI助手。你可以在这里询问点云处理或项目相关问题。";
const chatMessages = ref<ChatMessage[]>([createChatMessage("assistant", AI_GREETING)]);
const canSendAi = computed(() => aiDraft.value.trim().length > 0 && !aiSending.value);

const position = reactive({ x: 0, y: 0, z: 0 });
const rotation = reactive({ x: 0, y: 0, z: 0 });
const scale = reactive({ x: 1, y: 1, z: 1 });
const rotationStep = computed(() => (rotationType.value === "quat" ? 0.01 : 0.1));
const rotationInputMin = computed<number | undefined>(() => (rotationType.value === "quat" ? -1 : undefined));
const rotationInputMax = computed<number | undefined>(() => (rotationType.value === "quat" ? 1 : undefined));

let syncingRotationTypeFromNode = false;

function eulerDegToQuatVector(value: { x: number; y: number; z: number }): { x: number; y: number; z: number } {
  const rx = (Number(value.x) * Math.PI) / 180;
  const ry = (Number(value.y) * Math.PI) / 180;
  const rz = (Number(value.z) * Math.PI) / 180;

  const c1 = Math.cos(rx / 2);
  const c2 = Math.cos(ry / 2);
  const c3 = Math.cos(rz / 2);
  const s1 = Math.sin(rx / 2);
  const s2 = Math.sin(ry / 2);
  const s3 = Math.sin(rz / 2);

  const qx = s1 * c2 * c3 + c1 * s2 * s3;
  const qy = c1 * s2 * c3 - s1 * c2 * s3;
  const qz = c1 * c2 * s3 + s1 * s2 * c3;
  return {
    x: Number(qx.toFixed(6)),
    y: Number(qy.toFixed(6)),
    z: Number(qz.toFixed(6))
  };
}

function quatVectorToEulerDeg(value: { x: number; y: number; z: number }): { x: number; y: number; z: number } {
  const x = Number(value.x);
  const y = Number(value.y);
  const z = Number(value.z);
  const wSquared = Math.max(0, 1 - x * x - y * y - z * z);
  const w = Math.sqrt(wSquared);

  const sinrCosp = 2 * (w * x + y * z);
  const cosrCosp = 1 - 2 * (x * x + y * y);
  const roll = Math.atan2(sinrCosp, cosrCosp);

  const sinp = 2 * (w * y - z * x);
  const pitch = Math.abs(sinp) >= 1 ? Math.sign(sinp) * (Math.PI / 2) : Math.asin(sinp);

  const sinyCosp = 2 * (w * z + x * y);
  const cosyCosp = 1 - 2 * (y * y + z * z);
  const yaw = Math.atan2(sinyCosp, cosyCosp);

  return {
    x: Number(((roll * 180) / Math.PI).toFixed(3)),
    y: Number(((pitch * 180) / Math.PI).toFixed(3)),
    z: Number(((yaw * 180) / Math.PI).toFixed(3))
  };
}

const contextMenu = reactive({
  visible: false,
  x: 0,
  y: 0,
  nodeId: ""
});

const treeProps = {
  children: "children",
  label: "label"
};

const filteredLogs = computed(() => {
  if (logLevelFilter.value === "all") {
    return projectStore.logs;
  }
  return projectStore.logs.filter((log) => log.level === logLevelFilter.value);
});
const checkedNodeKeys = computed(() => projectStore.selectedDatasetIds.map((id) => `dataset-${id}`));

watch(
  () => projectStore.selectedNodeId,
  () => {
    const node = projectStore.selectedNode;
    if (!node) {
      return;
    }
    pointSize.value = node.render?.pointSize ?? 1;
    opacity.value = node.render?.opacity ?? 100;
    shadingMode.value = node.render?.shadingMode ?? "rgb";
    colorRange.value = node.render?.colorRange ?? [0, 100];
    syncingRotationTypeFromNode = true;
    rotationType.value = node.rotationMode ?? "euler";
    Promise.resolve().then(() => {
      syncingRotationTypeFromNode = false;
    });

    position.x = node.position?.x ?? 0;
    position.y = node.position?.y ?? 0;
    position.z = node.position?.z ?? 0;

    rotation.x = node.rotation?.x ?? 0;
    rotation.y = node.rotation?.y ?? 0;
    rotation.z = node.rotation?.z ?? 0;

    scale.x = node.scale?.x ?? 1;
    scale.y = node.scale?.y ?? 1;
    scale.z = node.scale?.z ?? 1;
  },
  { immediate: true }
);

watch(
  () => rotationType.value,
  (value, oldValue) => {
    if (syncingRotationTypeFromNode || value === oldValue || !projectStore.selectedNode) {
      return;
    }

    if (value === "quat" && oldValue === "euler") {
      const quat = eulerDegToQuatVector(rotation);
      rotation.x = quat.x;
      rotation.y = quat.y;
      rotation.z = quat.z;
    } else if (value === "euler" && oldValue === "quat") {
      const euler = quatVectorToEulerDeg(rotation);
      rotation.x = euler.x;
      rotation.y = euler.y;
      rotation.z = euler.z;
    }

    updateTransform();
  }
);

watch(
  () => [projectStore.selectedDatasetIds.slice(), projectStore.sceneTree],
  () => {
    syncTreeCheckedState();
    void nextTick(() => {
      refreshSceneScrollState();
    });
  },
  { immediate: true }
);

watch(
  () => activeTab.value,
  (value) => {
    if (value === "scene") {
      void nextTick(() => {
        refreshSceneScrollState();
      });
      return;
    }
    if (value === "ai") {
      void nextTick(() => {
        scrollAiToBottom();
      });
    }
  }
);

watch(
  () => isCollapsed.value,
  (collapsed) => {
    if (collapsed || activeTab.value !== "scene") {
      return;
    }
    void nextTick(() => {
      refreshSceneScrollState();
    });
  }
);

function onNodeClick(data: { id: string }): void {
  projectStore.selectNode(data.id);
}

function openCollapsedTab(tab: RightTab): void {
  activeTab.value = tab;
  settingsStore.rightSidebarCollapsed = false;
}

function createChatMessage(role: ChatRole, content: string): ChatMessage {
  return {
    id: crypto.randomUUID(),
    role,
    content,
    timestamp: new Date().toLocaleTimeString("zh-CN", { hour12: false })
  };
}

function scrollAiToBottom(): void {
  const el = chatScrollRef.value;
  if (!el) {
    return;
  }
  el.scrollTop = el.scrollHeight;
}

function handleCompositionStart(): void {
  aiComposing.value = true;
}

function handleCompositionEnd(): void {
  aiComposing.value = false;
}

function clearAiChat(): void {
  chatMessages.value = [createChatMessage("assistant", AI_GREETING)];
  void nextTick(() => {
    scrollAiToBottom();
  });
}

async function handleAiSend(): Promise<void> {
  if (aiComposing.value || !canSendAi.value) {
    return;
  }
  const content = aiDraft.value.trim();
  if (!content) {
    return;
  }
  chatMessages.value.push(createChatMessage("user", content));
  aiDraft.value = "";
  await nextTick();
  scrollAiToBottom();

  aiSending.value = true;
  try {
    const payload: AiChatMessage[] = chatMessages.value.map((item) => ({
      role: item.role,
      content: item.content
    }));
    const reply = await requestAiChatCompletion(payload);
    chatMessages.value.push(createChatMessage("assistant", reply || "AI 返回为空"));
  } catch (error) {
    const message = error instanceof Error ? error.message : "AI 请求失败";
    chatMessages.value.push(createChatMessage("assistant", `AI 请求失败：${message}`));
    ElMessage.error(message);
  } finally {
    aiSending.value = false;
    await nextTick();
    scrollAiToBottom();
  }
}

function syncTreeCheckedState(): void {
  if (!treeRef.value || typeof treeRef.value.setCheckedKeys !== "function") {
    return;
  }
  syncingCheckedKeys = true;
  treeRef.value.setCheckedKeys(checkedNodeKeys.value, false);
  Promise.resolve().then(() => {
    syncingCheckedKeys = false;
  });
}

function onNodeCheckChange(data: SceneNode, checked: boolean): void {
  if (syncingCheckedKeys) {
    return;
  }
  if (data.type !== "pointcloud" || !data.datasetId) {
    syncTreeCheckedState();
    return;
  }

  if (checked) {
    const ok = projectStore.tryAddSelectedDatasetId(data.datasetId);
    if (!ok) {
      ElMessage.warning("最多只能选择 2 个数据源");
      syncTreeCheckedState();
      return;
    }
    projectStore.selectDatasetById(data.datasetId);
    syncTreeCheckedState();
    return;
  }

  projectStore.removeSelectedDatasetId(data.datasetId);
  syncTreeCheckedState();
}

function onNodeContextmenu(event: MouseEvent, data: { id: string }): void {
  event.preventDefault();
  contextMenu.visible = true;
  contextMenu.x = event.clientX - 20;
  contextMenu.y = event.clientY - 100;
  contextMenu.nodeId = data.id;
}

async function handleContextAction(action: "rename" | "copy" | "delete" | "export" | "props" | "focus"): Promise<void> {
  const nodeId = contextMenu.nodeId;
  contextMenu.visible = false;
  if (!nodeId) {
    return;
  }

  projectStore.selectNode(nodeId);
  const node = projectStore.selectedNode;
  if (!node) {
    return;
  }

  if (action === "rename") {
    const result = await ElMessageBox.prompt("输入新名称", "重命名", {
      inputValue: node.label,
      confirmButtonText: "确认",
      cancelButtonText: "取消"
    }).catch(() => null);

    const nextName =
      result && typeof result === "object" && "value" in result && typeof result.value === "string"
        ? result.value.trim()
        : "";
    if (nextName) {
      await projectStore.renameDatasetByNodeId(node.id, nextName);
      ElMessage.success("重命名成功");
    }
    return;
  }

  if (action === "copy") {
    try {
      const createdTaskId = await projectStore.copyDatasetByNodeId(node.id);
      if (!createdTaskId) {
        ElMessage.warning("当前节点不可复制");
        return;
      }
      const task: TaskItem = {
        id: String(createdTaskId),
        type: "cloudcompare_copy",
        name: `复制 ${node.label}`,
        status: "running",
        progress: 0,
        startedAt: new Date().toISOString()
      };
      taskStore.upsertTask(task);
      projectStore.pushLog("info", `复制任务已创建: #${createdTaskId}`);
      const unsubscribe = subscribeTaskProgress(String(createdTaskId), (event) => {
        if (event.type === "TASK_PROGRESS") {
          taskStore.updateTaskProgress(event.taskId, event.progress, event.message);
          return;
        }
        if (event.type === "TASK_COMPLETED") {
          taskStore.updateTaskProgress(event.taskId, 100, event.message ?? "任务完成");
          void projectStore.refreshDatasets();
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
          unsubscribe();
        }
      });
      ElMessage.success("复制任务已提交");
    } catch (error) {
      ElMessage.error(error instanceof Error ? error.message : "复制失败");
    }
    return;
  }

  if (action === "delete") {
    const confirmed = await ElMessageBox.confirm(`确定删除 ${node.label} 吗？`, "删除确认", {
      confirmButtonText: "删除",
      cancelButtonText: "取消",
      type: "warning"
    }).then(() => true).catch(() => false);

    if (!confirmed) {
      return;
    }

    try {
      await projectStore.deleteDatasetByNodeId(node.id);
      ElMessage.success("删除成功");
    } catch (error) {
      ElMessage.error(error instanceof Error ? error.message : "删除失败");
    }
    return;
  }

  if (action === "export") {
    projectStore.downloadDatasetByNodeId(node.id);
    projectStore.pushLog("info", `开始导出: ${node.label}`);
    ElMessage.success("已开始下载");
    return;
  }

  if (action === "props") {
    activeTab.value = "properties";
    return;
  }

  if (action === "focus") {
    window.dispatchEvent(new CustomEvent("ccw:focus-node", { detail: node.id }));
  }
}

function updateRenderParams(): void {
  projectStore.updateSelectedRender({
    pointSize: pointSize.value,
    opacity: opacity.value,
    shadingMode: shadingMode.value,
    colorRange: colorRange.value
  });
}

function updateTransform(): void {
  projectStore.updateSelectedTransform({
    position: { ...position },
    rotation: { ...rotation },
    rotationMode: rotationType.value,
    scale: { ...scale }
  });
}

function typeText(type: string): string {
  const map: Record<string, string> = {
    root: "项目根节点",
    group: "分组",
    pointcloud: "点云",
    mesh: "网格",
    annotation: "标注",
    measurement: "测量"
  };
  return map[type] || type;
}

function rangeText(
  range:
    | {
        x: [number, number];
        y: [number, number];
        z: [number, number];
      }
    | undefined
): string {
  if (!range) {
    return "-";
  }
  return `X[${range.x[0]}, ${range.x[1]}] Y[${range.y[0]}, ${range.y[1]}] Z[${range.z[0]}, ${range.z[1]}]`;
}

function handleBodyClick(): void {
  contextMenu.visible = false;
}

function refreshSceneScrollState(): void {
  const el = sceneScrollRef.value;
  if (!el) {
    sceneScrollable.value = false;
    sceneScrollPercent.value = 0;
    return;
  }
  const maxScrollLeft = Math.max(0, el.scrollWidth - el.clientWidth);
  sceneScrollable.value = maxScrollLeft > 0;
  if (!sceneScrollable.value) {
    sceneScrollPercent.value = 0;
    return;
  }
  sceneScrollPercent.value = Math.round((el.scrollLeft / maxScrollLeft) * 100);
}

function onSceneScroll(): void {
  refreshSceneScrollState();
}

function onSceneSliderInput(value: number): void {
  const el = sceneScrollRef.value;
  if (!el) {
    return;
  }
  const maxScrollLeft = Math.max(0, el.scrollWidth - el.clientWidth);
  if (maxScrollLeft <= 0) {
    sceneScrollPercent.value = 0;
    return;
  }
  const percent = Math.max(0, Math.min(100, Number(value)));
  el.scrollLeft = (percent / 100) * maxScrollLeft;
  sceneScrollPercent.value = Math.round(percent);
}

function handleWindowResize(): void {
  refreshSceneScrollState();
}

onMounted(() => {
  window.addEventListener("click", handleBodyClick);
  window.addEventListener("resize", handleWindowResize);
  syncTreeCheckedState();
  void nextTick(() => {
    refreshSceneScrollState();
  });
});

onBeforeUnmount(() => {
  window.removeEventListener("click", handleBodyClick);
  window.removeEventListener("resize", handleWindowResize);
});
</script>

<style scoped>
.right-sidebar {
  height: 100%;
  min-height: 0;
  overflow: hidden;
  border-left: 1px solid var(--ccw-color-panel-border);
  background: var(--ccw-color-panel);
  color: var(--ccw-color-text);
  display: flex;
  flex-direction: column;
  padding: 8px 10px 10px;
  gap: 8px;
}

.right-sidebar.collapsed {
  padding: 8px;
}

.sidebar-top-actions {
  display: flex;
  justify-content: flex-start;
}

.info-tabs {
  flex: 1;
  min-height: 0;
}

.info-tabs :deep(.el-tabs__content) {
  height: calc(100% - 44px);
  overflow: auto;
}

.info-tabs :deep(.el-tab-pane) {
  height: 100%;
}

.scene-tab-layout {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 0;
}

.tree-wrap {
  position: relative;
  overflow-x: auto;
  overflow-y: visible;
  padding-bottom: 2px;
}

.scene-horizontal-slider {
  padding: 0 2px;
}

.selection-tip {
  margin-top: 8px;
  font-size: 12px;
  color: var(--ccw-color-muted);
}

.tree-node {
  display: flex;
  align-items: center;
  gap: 6px;
  width: max-content;
  min-width: 100%;
}

.type-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.type-pointcloud {
  background: #38bdf8;
}

.type-mesh {
  background: #a78bfa;
}

.type-annotation {
  background: #fb7185;
}

.type-measurement {
  background: #facc15;
}

.type-group,
.type-root {
  background: #94a3b8;
}

.node-label {
  flex: 0 0 auto;
  font-size: 12px;
  white-space: nowrap;
}

.color-preview {
  width: 12px;
  height: 12px;
  border-radius: 3px;
  border: 1px solid rgba(255, 255, 255, 0.3);
}

.context-menu {
  position: fixed;
  min-width: 120px;
  background: #0f172a;
  border: 1px solid #334155;
  border-radius: 8px;
  box-shadow: 0 8px 20px rgba(15, 23, 42, 0.5);
  z-index: 30;
  overflow: hidden;
}

.context-menu button {
  width: 100%;
  text-align: left;
  padding: 8px 10px;
  background: transparent;
  color: #e2e8f0;
  border: 0;
  cursor: pointer;
  font-size: 12px;
}

.context-menu button:hover {
  background: rgba(64, 158, 255, 0.2);
}

.properties-wrap {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.property-block {
  border: 1px solid var(--ccw-color-panel-border);
  border-radius: 8px;
  padding: 10px;
}

.property-block h4 {
  margin: 0 0 8px;
  color: #93c5fd;
  font-size: 13px;
}

.log-filter {
  margin-bottom: 10px;
}

.ai-chat {
  display: flex;
  flex-direction: column;
  gap: 10px;
  height: 100%;
  min-height: 0;
}

.ai-messages {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 4px;
}

.ai-message {
  display: flex;
}

.ai-message.user {
  justify-content: flex-end;
}

.ai-message.assistant {
  justify-content: flex-start;
}

.ai-bubble {
  max-width: 85%;
  padding: 8px 10px;
  border-radius: 10px;
  background: rgba(30, 41, 59, 0.8);
  border: 1px solid rgba(148, 163, 184, 0.2);
  color: #e2e8f0;
  box-shadow: 0 6px 16px rgba(15, 23, 42, 0.3);
}

.ai-message.user .ai-bubble {
  background: rgba(59, 130, 246, 0.2);
  border-color: rgba(59, 130, 246, 0.35);
}

.ai-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  color: var(--ccw-color-muted);
  margin-bottom: 4px;
}

.ai-role {
  font-weight: 600;
  color: #cbd5f5;
}

.ai-text {
  white-space: pre-wrap;
  line-height: 1.5;
  font-size: 12px;
}

.ai-input {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ai-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.ai-hint {
  font-size: 11px;
  color: var(--ccw-color-muted);
}

.ai-buttons {
  display: flex;
  gap: 8px;
}

.collapsed-actions {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}
</style>
