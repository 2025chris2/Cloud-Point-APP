interface RequestOptions extends RequestInit {
  baseUrl?: string;
}

export async function requestJson<T>(url: string, options: RequestOptions = {}): Promise<T> {
  const { baseUrl = "", headers, ...rest } = options;
  const mergedHeaders = new Headers(headers ?? {});
  const hasContentType = mergedHeaders.has("Content-Type");
  const bodyIsFormData = typeof FormData !== "undefined" && rest.body instanceof FormData;
  if (!hasContentType && !bodyIsFormData) {
    mergedHeaders.set("Content-Type", "application/json");
  }

  if (!mergedHeaders.has("Authorization")) {
    const { readAuthToken } = await import("@/utils/authToken");
    const token = readAuthToken();
    if (token) {
      mergedHeaders.set("Authorization", `Bearer ${token}`);
    }
  }

  const response = await fetch(`${baseUrl}${url}`, {
    ...rest,
    headers: mergedHeaders
  });

  if (!response.ok) {
    let errorMessage = "";
    try {
      const payload = await response.json() as { message?: string; error?: string };
      errorMessage = payload.message || payload.error || "";
    } catch {
      errorMessage = await response.text();
    }
    if (response.status === 401 && typeof window !== "undefined") {
      window.dispatchEvent(new CustomEvent("ccw:auth-unauthorized"));
    }
    throw new Error(errorMessage || `Request failed with status ${response.status}`);
  }

  if (response.status === 204) {
    return undefined as T;
  }

  const rawText = await response.text();
  if (!rawText) {
    return undefined as T;
  }

  return JSON.parse(rawText) as T;
}
