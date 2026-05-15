import { requestJson } from "@/services/api";

export type AiChatRole = "user" | "assistant" | "system";

export interface AiChatMessage {
  role: AiChatRole;
  content: string;
}

interface AiChatResponse {
  content: string;
}

export async function requestAiChatCompletion(messages: AiChatMessage[]): Promise<string> {
  const payload = await requestJson<AiChatResponse>("/api/ai/chat", {
    method: "POST",
    body: JSON.stringify({ messages })
  });
  return payload?.content?.trim?.() ?? "";
}
