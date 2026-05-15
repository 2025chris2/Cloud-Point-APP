import SparkMD5 from "spark-md5";
import { readAuthToken } from "@/utils/authToken";

export const ACCEPTED_POINTCLOUD_EXTENSIONS = [".las", ".laz", ".ply", ".pcd", ".xyz", ".e57"];
export const CHUNK_SIZE = 5 * 1024 * 1024;

export interface UploadInitResponse {
  id: string;
  status: "pending" | "processing" | "completed" | "failed";
  progressUrl: string;
  estimatedTime: number;
  uploadUrl?: string;
  datasetId?: number | null;
}

export interface UploadProgressPayload {
  id: string;
  status: "pending" | "processing" | "completed" | "failed";
  progress: number;
  message?: string;
  datasetId?: number | null;
}

function withAuthHeaders(headers?: HeadersInit): Headers {
  const merged = new Headers(headers ?? {});
  if (!merged.has("Authorization")) {
    const token = readAuthToken();
    if (token) {
      merged.set("Authorization", `Bearer ${token}`);
    }
  }
  return merged;
}

async function fetchWithAuth(url: string, options: RequestInit = {}): Promise<Response> {
  const response = await fetch(url, {
    ...options,
    headers: withAuthHeaders(options.headers)
  });
  if (response.status === 401 && typeof window !== "undefined") {
    window.dispatchEvent(new CustomEvent("ccw:auth-unauthorized"));
  }
  return response;
}

function extensionOf(fileName: string): string {
  const index = fileName.lastIndexOf(".");
  return index > -1 ? fileName.slice(index).toLowerCase() : "";
}

export function isAcceptedPointCloud(file: File): boolean {
  return ACCEPTED_POINTCLOUD_EXTENSIONS.includes(extensionOf(file.name));
}

export async function calculateFileMD5(file: File): Promise<string> {
  const spark = new SparkMD5.ArrayBuffer();
  const chunkCount = Math.ceil(file.size / CHUNK_SIZE);
  for (let index = 0; index < chunkCount; index += 1) {
    const chunk = file.slice(index * CHUNK_SIZE, Math.min((index + 1) * CHUNK_SIZE, file.size));
    const chunkBuffer = await chunk.arrayBuffer();
    spark.append(chunkBuffer);
  }
  return spark.end();
}

async function uploadOneChunk(taskId: string, file: File, chunkIndex: number, chunkCount: number): Promise<void> {
  const begin = chunkIndex * CHUNK_SIZE;
  const end = Math.min(begin + CHUNK_SIZE, file.size);
  const chunk = file.slice(begin, end);

  const response = await fetchWithAuth(`/api/pointclouds/${taskId}/chunks`, {
    method: "PUT",
    headers: {
      "X-Chunk-Index": String(chunkIndex),
      "X-Chunk-Count": String(chunkCount),
      "X-Chunk-Size": String(chunk.size)
    },
    body: chunk
  });

  if (!response.ok) {
    throw new Error(`Chunk upload failed: chunk=${chunkIndex}, status=${response.status}`);
  }
}

export async function uploadPointCloudInChunks(
  file: File,
  onProgress?: (progress: number) => void,
  parallelism = 3,
  projectId?: number
): Promise<UploadInitResponse> {
  if (!isAcceptedPointCloud(file)) {
    throw new Error(`Unsupported file format: ${file.name}`);
  }

  const md5 = await calculateFileMD5(file);
  const initResponse = await fetchWithAuth("/api/pointclouds/init", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      fileName: file.name,
      fileSize: file.size,
      fileHash: md5,
      chunkSize: CHUNK_SIZE,
      projectId: projectId ?? null
    })
  });

  if (!initResponse.ok) {
    throw new Error(`Upload init failed: ${initResponse.status}`);
  }

  const initData = (await initResponse.json()) as UploadInitResponse;
  const chunkCount = Math.ceil(file.size / CHUNK_SIZE);
  const queue = Array.from({ length: chunkCount }, (_, index) => index);
  let completed = 0;
  const workerCount = Math.min(parallelism, chunkCount);

  async function worker(): Promise<void> {
    while (queue.length > 0) {
      const index = queue.shift();
      if (index === undefined) {
        return;
      }
      await uploadOneChunk(initData.id, file, index, chunkCount);
      completed += 1;
      onProgress?.(Math.round((completed / chunkCount) * 100));
    }
  }

  await Promise.all(Array.from({ length: workerCount }, () => worker()));

  const completeResponse = await fetchWithAuth(`/api/pointclouds/${initData.id}/complete`, {
    method: "POST"
  });
  if (!completeResponse.ok) {
    throw new Error(`Upload completion failed: ${completeResponse.status}`);
  }

  let completeData: UploadProgressPayload | null = null;
  try {
    completeData = (await completeResponse.json()) as UploadProgressPayload;
  } catch {
    completeData = null;
  }

  const datasetId = typeof completeData?.datasetId === "number" ? completeData.datasetId : null;
  const status = completeData?.status === "completed" ? "completed" : "processing";

  return {
    ...initData,
    status,
    progressUrl: initData.progressUrl || `/api/pointclouds/${initData.id}/status`,
    datasetId
  };
}

export function subscribeUploadProgress(
  id: string,
  onUpdate: (payload: UploadProgressPayload) => void,
  onError?: (error: unknown) => void
): () => void {
  if (typeof window === "undefined") {
    return () => undefined;
  }

  const token = readAuthToken();
  const useSse = typeof EventSource !== "undefined" && !token;
  const progressUrl = `/api/pointclouds/${id}/status/stream`;
  if (useSse) {
    const eventSource = new EventSource(progressUrl);
    eventSource.onmessage = (event) => {
      try {
        const data = JSON.parse(event.data) as UploadProgressPayload;
        onUpdate(data);
        if (data.status === "completed" || data.status === "failed") {
          eventSource.close();
        }
      } catch (error) {
        onError?.(error);
      }
    };
    eventSource.onerror = (error) => {
      onError?.(error);
      eventSource.close();
    };

    return () => eventSource.close();
  }

  const timer = window.setInterval(async () => {
    try {
      const response = await fetchWithAuth(`/api/pointclouds/${id}/status`);
      if (!response.ok) {
        throw new Error(`Upload status polling failed: ${response.status}`);
      }
      const payload = (await response.json()) as UploadProgressPayload;
      onUpdate(payload);
      if (payload.status === "completed" || payload.status === "failed") {
        window.clearInterval(timer);
      }
    } catch (error) {
      onError?.(error);
      window.clearInterval(timer);
    }
  }, 1500);

  return () => window.clearInterval(timer);
}
