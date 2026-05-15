import { requestJson } from "@/services/api";
import { createCloudCompareTask, createPoissonTask, createProcessTask } from "@/services/backend";

export interface AlgorithmMetadata {
  type: string;
  title: string;
  description?: string;
  schema: unknown;
}

export interface ExecuteAlgorithmResponse {
  taskId: string;
  statusUrl: string;
}

export interface TaskProgressEvent {
  taskId: string;
  type: "TASK_PROGRESS" | "TASK_COMPLETED" | "TASK_FAILED";
  progress: number;
  message?: string;
  resultPointCloudId?: string;
  transformMatrix?: number[];
  reportUrl?: string;
}

export async function fetchAlgorithmsMetadata(): Promise<AlgorithmMetadata[]> {
  return requestJson<AlgorithmMetadata[]>("/api/algorithms");
}

function parseDatasetIdFromObjectId(value: unknown): number {
  if (typeof value === "number" && Number.isFinite(value)) {
    return value;
  }
  if (typeof value === "string") {
    if (value.startsWith("dataset-")) {
      const parsed = Number(value.slice("dataset-".length));
      if (Number.isFinite(parsed)) {
        return parsed;
      }
    }
    const parsed = Number(value);
    if (Number.isFinite(parsed)) {
      return parsed;
    }
  }
  throw new Error("No valid dataset selected");
}

function numberParam(params: Record<string, unknown>, key: string, fallback: number): number {
  const value = params[key];
  if (typeof value === "number" && Number.isFinite(value)) {
    return value;
  }
  if (typeof value === "string") {
    const parsed = Number(value);
    if (Number.isFinite(parsed)) {
      return parsed;
    }
  }
  return fallback;
}

export async function executeAlgorithm(type: string, payload: Record<string, unknown>): Promise<ExecuteAlgorithmResponse> {
  const objectId = payload.objectId;
  const datasetId = parseDatasetIdFromObjectId(objectId);
  const params = (payload.params as Record<string, unknown> | undefined) ?? {};
  const extraDatasetIdRaw = payload.extraDatasetId;
  const extraDatasetId = typeof extraDatasetIdRaw === "number" && Number.isFinite(extraDatasetIdRaw) ? extraDatasetIdRaw : null;

  let taskId = 0;

  if (type === "statistical_filter") {
    const meanK = Math.max(1, Math.round(numberParam(params, "meanK", 16)));
    const stddev = Math.max(0.01, numberParam(params, "stddev", 1));
    const task = await createCloudCompareTask(datasetId, {
      commands: ["-SOR", String(meanK), String(stddev)],
      cloudFormat: "LAS",
      saveClouds: true,
      saveMeshes: false
    });
    taskId = task.id;
  } else if (type === "voxel_downsample") {
    const leafSize = Math.max(0.0001, numberParam(params, "leafSize", 0.05));
    const task = await createCloudCompareTask(datasetId, {
      commands: ["-SS", "SPATIAL", String(leafSize)],
      cloudFormat: "LAS",
      saveClouds: true,
      saveMeshes: false
    });
    taskId = task.id;
  } else if (type === "radius_filter") {
    const minNeighbors = Math.max(1, Math.round(numberParam(params, "minNeighbors", 16)));
    const radius = Math.max(0.01, numberParam(params, "radius", 1.0));
    const task = await createCloudCompareTask(datasetId, {
      commands: ["-NOISE", "KNN", String(minNeighbors), "REL", String(radius)],
      cloudFormat: "LAS",
      saveClouds: true,
      saveMeshes: false
    });
    taskId = task.id;
  } else if (type === "region_growing") {
    const smoothThreshold = Math.max(0, numberParam(params, "smoothThreshold", 15));
    const curvatureThreshold = Math.max(0.01, numberParam(params, "curvatureThreshold", 1.2));
    const octreeLevel = Math.min(12, Math.max(5, Math.round(12 - smoothThreshold / 6)));
    const minPoints = Math.max(1, Math.round(curvatureThreshold * 50));
    const task = await createCloudCompareTask(datasetId, {
      commands: ["-EXTRACT_CC", String(octreeLevel), String(minPoints)],
      cloudFormat: "LAS",
      saveClouds: true,
      saveMeshes: false
    });
    taskId = task.id;
  } else if (type === "euclidean_cluster") {
    const tolerance = Math.max(0.001, numberParam(params, "tolerance", 0.12));
    const minSize = Math.max(1, Math.round(numberParam(params, "minSize", 200)));
    const octreeLevel = Math.min(12, Math.max(5, Math.round(8 - Math.log10(tolerance))));
    const task = await createCloudCompareTask(datasetId, {
      commands: ["-EXTRACT_CC", String(octreeLevel), String(minSize)],
      cloudFormat: "LAS",
      saveClouds: true,
      saveMeshes: false
    });
    taskId = task.id;
  } else if (type === "plane_detect") {
    const task = await createCloudCompareTask(datasetId, {
      commands: ["-RANSAC"],
      cloudFormat: "LAS",
      saveClouds: true,
      saveMeshes: false
    });
    taskId = task.id;
  } else if (type === "icp_registration") {
    if (!extraDatasetId) {
      throw new Error("ICP requires a secondary dataset");
    }
    const task = await createCloudCompareTask(datasetId, {
      commands: ["-MATCH_CENTERS", "-ICP"],
      cloudFormat: "LAS",
      extraDatasetId,
      saveClouds: true,
      saveMeshes: false
    });
    taskId = task.id;
  } else if (type === "feature_registration" || type === "global_registration") {
    if (!extraDatasetId) {
      throw new Error("Registration requires a secondary dataset");
    }
    const task = await createCloudCompareTask(datasetId, {
      commands: ["-MATCH_CENTERS", "-ICP"],
      cloudFormat: "LAS",
      extraDatasetId,
      saveClouds: true,
      saveMeshes: false
    });
    taskId = task.id;
  } else if (type === "poisson_reconstruction") {
    const task = await createPoissonTask(datasetId, {
      outputName: null,
      extraArgs: typeof params.extraArgs === "string" ? params.extraArgs : null,
      saveClouds: false,
      saveMeshes: true
    });
    taskId = task.id;
  } else {
    const task = await createProcessTask(datasetId, type);
    taskId = task.id;
  }

  return {
    taskId: String(taskId),
    statusUrl: `/api/tasks/${taskId}/status`
  };
}

export function subscribeTaskProgress(
  taskId: string,
  onEvent: (event: TaskProgressEvent) => void,
  onError?: (error: unknown) => void
): () => void {
  if (typeof window === "undefined") {
    return () => undefined;
  }

  const wsProtocol = window.location.protocol === "https:" ? "wss" : "ws";
  const compatWsUrl = `${wsProtocol}://${window.location.host}/ws/tasks/${taskId}`;
  const backendHost = window.location.port === "5173" ? `${window.location.hostname}:8081` : window.location.host;
  const broadcastWsUrl = `${wsProtocol}://${backendHost}/ws`;

  let compatWs: WebSocket | null = null;
  let broadcastWs: WebSocket | null = null;
  let stopped = false;
  let lastSignature = "";

  const emit = (event: TaskProgressEvent): void => {
    const signature = `${event.type}|${event.progress}|${event.message ?? ""}|${event.resultPointCloudId ?? ""}`;
    if (signature === lastSignature) {
      return;
    }
    lastSignature = signature;
    onEvent(event);
    if (event.type === "TASK_COMPLETED" || event.type === "TASK_FAILED") {
      cleanup();
    }
  };

  const pollTimer = window.setInterval(async () => {
    if (stopped) {
      return;
    }
    try {
      const status = await requestJson<TaskProgressEvent>(`/api/tasks/${taskId}/status`);
      emit(status);
    } catch (error) {
      onError?.(error);
    }
  }, 1200);

  const cleanup = (): void => {
    if (stopped) {
      return;
    }
    stopped = true;
    window.clearInterval(pollTimer);
    if (compatWs && compatWs.readyState === WebSocket.OPEN) {
      compatWs.close();
    }
    if (broadcastWs && broadcastWs.readyState === WebSocket.OPEN) {
      broadcastWs.close();
    }
  };

  const parseCompatEvent = (raw: unknown): TaskProgressEvent | null => {
    if (!raw || typeof raw !== "object") {
      return null;
    }
    const data = raw as Partial<TaskProgressEvent>;
    if (!data.taskId || String(data.taskId) !== taskId) {
      return null;
    }
    if (!data.type || !["TASK_PROGRESS", "TASK_COMPLETED", "TASK_FAILED"].includes(data.type)) {
      return null;
    }
    return {
      taskId: String(data.taskId),
      type: data.type,
      progress: typeof data.progress === "number" ? data.progress : 0,
      message: data.message,
      resultPointCloudId: data.resultPointCloudId,
      transformMatrix: data.transformMatrix,
      reportUrl: data.reportUrl
    };
  };

  const parseBroadcastEvent = (raw: unknown): TaskProgressEvent | null => {
    if (!raw || typeof raw !== "object") {
      return null;
    }
    const data = raw as {
      type?: string;
      taskId?: string | number;
      progress?: number;
      status?: string;
      message?: string;
    };
    if (data.type !== "taskProgress") {
      return null;
    }
    if (data.taskId === undefined || String(data.taskId) !== taskId) {
      return null;
    }
    const status = (data.status || "").toUpperCase();
    const mappedType: TaskProgressEvent["type"] =
      status === "COMPLETED" ? "TASK_COMPLETED" : status === "FAILED" || status === "CANCELLED" ? "TASK_FAILED" : "TASK_PROGRESS";
    return {
      taskId: String(data.taskId),
      type: mappedType,
      progress: typeof data.progress === "number" ? data.progress : 0,
      message: data.message
    };
  };

  try {
    compatWs = new WebSocket(compatWsUrl);
    compatWs.onmessage = (event) => {
      try {
        const parsed = parseCompatEvent(JSON.parse(event.data));
        if (parsed) {
          emit(parsed);
        }
      } catch (error) {
        onError?.(error);
      }
    };
    compatWs.onerror = (error) => {
      onError?.(error);
    };
  } catch (error) {
    onError?.(error);
  }

  try {
    broadcastWs = new WebSocket(broadcastWsUrl);
    broadcastWs.onmessage = (event) => {
      try {
        const parsed = parseBroadcastEvent(JSON.parse(event.data));
        if (parsed) {
          emit(parsed);
        }
      } catch (error) {
        onError?.(error);
      }
    };
    broadcastWs.onerror = (error) => {
      onError?.(error);
    };
  } catch (error) {
    onError?.(error);
  }

  return cleanup;
}
