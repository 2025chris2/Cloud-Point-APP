import { defineStore } from "pinia";
import { computed, ref, watch } from "vue";
import type { AuthResponse, UserProfile } from "@/services/auth";
import { clearAuthToken, readAuthToken } from "@/utils/authToken";
import { readStorage, safeLocalStorage, writeStorage } from "@/utils/storage";

interface UserState {
  id: number | null;
  username: string;
  email: string;
  name: string;
  avatar: string;
  role: string;
  loggedIn: boolean;
  notificationCount: number;
  currentView: "workspace" | "change-password";
}

const USER_STORAGE_KEY = "ccw:user-store";
const defaultState: UserState = {
  id: null,
  username: "",
  email: "",
  name: "Cloud Operator",
  avatar: "",
  role: "USER",
  loggedIn: false,
  notificationCount: 0,
  currentView: "workspace"
};

export const useUserStore = defineStore("user", () => {
  const local = safeLocalStorage();
  const initial = readStorage<UserState>(local, USER_STORAGE_KEY, defaultState);

  const id = ref<number | null>(initial.id ?? null);
  const username = ref(initial.username || "");
  const email = ref(initial.email || "");
  const name = ref(initial.name || "Cloud Operator");
  const avatar = ref(initial.avatar || "");
  const role = ref(initial.role || "USER");
  const loggedIn = ref(Boolean(initial.loggedIn && readAuthToken()));
  const notificationCount = ref(initial.notificationCount ?? 0);
  const currentView = ref<UserState["currentView"]>(initial.currentView ?? "workspace");

  watch(
    [id, username, email, name, avatar, role, loggedIn, notificationCount, currentView],
    () => {
      writeStorage(local, USER_STORAGE_KEY, {
        id: id.value,
        username: username.value,
        email: email.value,
        name: name.value,
        avatar: avatar.value,
        role: role.value,
        loggedIn: loggedIn.value,
        notificationCount: notificationCount.value,
        currentView: currentView.value
      });
    },
    { immediate: true }
  );

  const displayName = computed(() => name.value || username.value || "Cloud Operator");

  function applyAuth(payload: AuthResponse): void {
    id.value = payload.id;
    username.value = payload.username;
    email.value = payload.email;
    name.value = payload.displayName || payload.username;
    role.value = payload.role || "USER";
    loggedIn.value = true;
    currentView.value = "workspace";
  }

  function applyProfile(profile: UserProfile): void {
    id.value = profile.id;
    username.value = profile.username;
    email.value = profile.email;
    name.value = profile.displayName || profile.username;
    role.value = profile.role || "USER";
    loggedIn.value = true;
  }

  function setNotificationCount(count: number): void {
    notificationCount.value = Math.max(0, count);
  }

  function markNotificationsRead(): void {
    notificationCount.value = 0;
  }

  function openChangePasswordPage(): void {
    if (!loggedIn.value) {
      return;
    }
    currentView.value = "change-password";
  }

  function backToWorkspace(): void {
    currentView.value = "workspace";
  }

  function clearUserState(): void {
    id.value = null;
    username.value = "";
    email.value = "";
    name.value = "Cloud Operator";
    avatar.value = "";
    role.value = "USER";
    loggedIn.value = false;
    notificationCount.value = 0;
    currentView.value = "workspace";
    clearAuthToken();
  }

  function logout(): void {
    clearUserState();
  }

  return {
    id,
    username,
    email,
    name,
    displayName,
    avatar,
    role,
    loggedIn,
    notificationCount,
    currentView,
    applyAuth,
    applyProfile,
    setNotificationCount,
    markNotificationsRead,
    openChangePasswordPage,
    backToWorkspace,
    clearUserState,
    logout
  };
});
