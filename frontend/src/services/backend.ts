import { requestJson } from "@/services/api";

export interface BackendProject {
  id: number;
  name: string;
  description?: string | null;
  createdAt?: string;
  updatedAt?: string;
}

export interface BackendDataset {
  id: number;
  projectId: number;
  name: string;
  format?: string | null;
  fileSize?: number | null;
  pointCount?: number | null;
  status?: string | null;
  storageKey?: string | null;
  previewKey?: string | null;
  createdAt?: string;
  updatedAt?: string;
}

export interface BackendTask {
  id: number;
  datasetId: number;
  type: string;
  status: "QUEUED" | "RUNNING" | "COMPLETED" | "FAILED" | "CANCELLED";
  progress: number;
  message?: string | null;
  resultDatasetId?: number | null;
  createdAt?: string;
  updatedAt?: string;
}

export interface CloudCompareTaskPayload {
  commands: string[];
  outputName?: string | null;
  cloudFormat?: string | null;
  meshFormat?: string | null;
  saveClouds?: boolean;
  saveMeshes?: boolean;
  extraDatasetId?: number | null;
}

export interface PoissonTaskPayload {
  outputName?: string | null;
  cloudFormat?: string | null;
  meshFormat?: string | null;
  saveClouds?: boolean;
  saveMeshes?: boolean;
  extraArgs?: string | null;
}

export async function listProjects(): Promise<BackendProject[]> {
  return requestJson<BackendProject[]>("/api/v1/projects");
}

export async function createProject(name: string, description = ""): Promise<BackendProject> {
  return requestJson<BackendProject>("/api/v1/projects", {
    method: "POST",
    body: JSON.stringify({ name, description })
  });
}

export async function listDatasets(projectId: number): Promise<BackendDataset[]> {
  return requestJson<BackendDataset[]>(`/api/v1/projects/${projectId}/datasets`);
}

export async function getDataset(id: number): Promise<BackendDataset> {
  return requestJson<BackendDataset>(`/api/v1/datasets/${id}`);
}

export async function deleteDataset(id: number): Promise<void> {
  await requestJson<void>(`/api/v1/datasets/${id}`, {
    method: "DELETE"
  });
}

export async function renameDataset(id: number, name: string): Promise<BackendDataset> {
  return requestJson<BackendDataset>(`/api/v1/datasets/${id}`, {
    method: "PATCH",
    body: JSON.stringify({ name })
  });
}

export async function createPotreeTask(datasetId: number): Promise<BackendTask> {
  return requestJson<BackendTask>(`/api/v1/datasets/${datasetId}/potree`, {
    method: "POST"
  });
}

export async function createProcessTask(datasetId: number, type: string): Promise<BackendTask> {
  return requestJson<BackendTask>(`/api/v1/datasets/${datasetId}/process`, {
    method: "POST",
    body: JSON.stringify({ type })
  });
}

export async function createCloudCompareTask(datasetId: number, payload: CloudCompareTaskPayload): Promise<BackendTask> {
  return requestJson<BackendTask>(`/api/v1/datasets/${datasetId}/cloudcompare`, {
    method: "POST",
    body: JSON.stringify({
      commands: payload.commands,
      outputName: payload.outputName ?? null,
      cloudFormat: payload.cloudFormat ?? null,
      meshFormat: payload.meshFormat ?? null,
      saveClouds: payload.saveClouds ?? true,
      saveMeshes: payload.saveMeshes ?? false,
      extraDatasetId: payload.extraDatasetId ?? null
    })
  });
}

export async function createPoissonTask(datasetId: number, payload: PoissonTaskPayload): Promise<BackendTask> {
  return requestJson<BackendTask>(`/api/v1/datasets/${datasetId}/poisson`, {
    method: "POST",
    body: JSON.stringify({
      outputName: payload.outputName ?? null,
      cloudFormat: payload.cloudFormat ?? null,
      meshFormat: payload.meshFormat ?? null,
      saveClouds: payload.saveClouds ?? false,
      saveMeshes: payload.saveMeshes ?? true,
      extraArgs: payload.extraArgs ?? null
    })
  });
}

export async function listTasks(): Promise<BackendTask[]> {
  return requestJson<BackendTask[]>("/api/v1/tasks");
}

export async function getTask(id: number): Promise<BackendTask> {
  return requestJson<BackendTask>(`/api/v1/tasks/${id}`);
}

export function resolveDatasetDownloadUrl(datasetId: number): string {
  return `/api/v1/datasets/${datasetId}/download`;
}

export function resolvePreviewUrl(dataset: BackendDataset): string | null {
  if (!dataset.previewKey || !dataset.previewKey.trim()) {
    return null;
  }
  return dataset.previewKey;
}

export async function waitTaskCompleted(taskId: number, timeoutMs = 15 * 60 * 1000): Promise<BackendTask> {
  const startedAt = Date.now();
  let lastTask: BackendTask | null = null;

  while (Date.now() - startedAt < timeoutMs) {
    const task = await getTask(taskId);
    lastTask = task;
    if (task.status === "COMPLETED" || task.status === "FAILED" || task.status === "CANCELLED") {
      return task;
    }
    await new Promise((resolve) => window.setTimeout(resolve, 1200));
  }

  if (lastTask) {
    return lastTask;
  }
  throw new Error(`Task ${taskId} timeout`);
}
