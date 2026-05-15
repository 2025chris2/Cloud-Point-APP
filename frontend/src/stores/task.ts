import { computed, ref } from "vue";
import { defineStore } from "pinia";
import type { TaskItem } from "@/types/domain";
import { listTasks, type BackendTask } from "@/services/backend";

function toTaskItem(task: BackendTask): TaskItem {
  return {
    id: String(task.id),
    type: task.type,
    name: task.type,
    status: task.status === "COMPLETED" ? "completed" : task.status === "FAILED" || task.status === "CANCELLED" ? "failed" : task.status === "RUNNING" ? "running" : "pending",
    progress: task.progress ?? 0,
    message: task.message ?? undefined,
    startedAt: task.createdAt ?? new Date().toISOString(),
    finishedAt: task.status === "COMPLETED" || task.status === "FAILED" || task.status === "CANCELLED" ? task.updatedAt ?? new Date().toISOString() : undefined
  };
}

export const useTaskStore = defineStore("task", () => {
  const tasks = ref<TaskItem[]>([]);

  const runningTasks = computed(() => tasks.value.filter((task) => task.status === "running"));
  const historyTasks = computed(() => tasks.value.filter((task) => task.status !== "running"));

  function upsertTask(task: TaskItem): void {
    const index = tasks.value.findIndex((item) => item.id === task.id);
    if (index === -1) {
      tasks.value.unshift(task);
      return;
    }
    tasks.value[index] = { ...tasks.value[index], ...task };
  }

  function updateTaskProgress(taskId: string, progress: number, message?: string): void {
    const task = tasks.value.find((item) => item.id === taskId);
    if (!task) {
      return;
    }
    task.progress = Math.min(100, Math.max(0, progress));
    task.message = message ?? task.message;
    if (task.progress >= 100 && task.status === "running") {
      task.status = "completed";
      task.finishedAt = new Date().toISOString();
    }
  }

  function clearCompletedTasks(): void {
    tasks.value = tasks.value.filter((task) => task.status !== "completed");
  }

  async function refreshFromBackend(): Promise<void> {
    const backendTasks = await listTasks();
    tasks.value = backendTasks.map(toTaskItem);
  }

  return {
    tasks,
    runningTasks,
    historyTasks,
    upsertTask,
    updateTaskProgress,
    clearCompletedTasks,
    refreshFromBackend
  };
});
