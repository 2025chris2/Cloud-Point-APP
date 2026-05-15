import { requestJson } from "@/services/api";
import { clearAuthToken, writeAuthToken } from "@/utils/authToken";

export interface AuthResponse {
  id: number;
  username: string;
  email: string;
  displayName: string;
  role: string;
  token: string;
  tokenType: string;
  expiresAt: string;
}

export interface UserProfile {
  id: number;
  username: string;
  email: string;
  displayName: string;
  role: string;
  createdAt: string;
  updatedAt: string;
}

export interface LoginPayload {
  account: string;
  password: string;
}

export interface RegisterPayload {
  username: string;
  email: string;
  password: string;
  emailCode: string;
  displayName?: string;
}

export interface ChangePasswordPayload {
  oldPassword: string;
  newPassword: string;
  emailCode: string;
}

export type VerifyCodeType = "register" | "change-password";

export async function login(payload: LoginPayload): Promise<AuthResponse> {
  const auth = await requestJson<AuthResponse>("/api/auth/login", {
    method: "POST",
    body: JSON.stringify(payload)
  });
  writeAuthToken(auth.token);
  return auth;
}

export async function register(payload: RegisterPayload): Promise<AuthResponse> {
  return requestJson<AuthResponse>("/api/auth/register", {
    method: "POST",
    body: JSON.stringify(payload)
  });
}

export async function changePassword(payload: ChangePasswordPayload): Promise<AuthResponse> {
  const auth = await requestJson<AuthResponse>("/api/auth/change-password", {
    method: "POST",
    body: JSON.stringify(payload)
  });
  writeAuthToken(auth.token);
  return auth;
}

export async function fetchMe(): Promise<UserProfile> {
  return requestJson<UserProfile>("/api/auth/me");
}

export async function askVerifyCode(type: VerifyCodeType, email?: string): Promise<{ message: string }> {
  const params = new URLSearchParams();
  params.set("type", type);
  if (email && email.trim()) {
    params.set("email", email.trim());
  }
  return requestJson<{ message: string }>(`/api/auth/ask-code?${params.toString()}`);
}

export async function logout(): Promise<void> {
  try {
    await requestJson<{ message: string }>("/api/auth/logout", { method: "POST" });
  } finally {
    clearAuthToken();
  }
}
