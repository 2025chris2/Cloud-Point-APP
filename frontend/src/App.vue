<template>
  <div v-if="!bootstrapped" class="booting">正在验证登录状态...</div>
  <WelcomeAuthPage v-else-if="!userStore.loggedIn" />
  <ChangePasswordPage v-else-if="userStore.currentView === 'change-password'" />
  <WorkspaceLayout v-else />
</template>

<script setup lang="ts">
import { ElMessage } from "element-plus";
import { defineAsyncComponent, onBeforeUnmount, onMounted, ref } from "vue";
import { fetchMe } from "@/services/auth";
import { useUserStore } from "@/stores/user";
import { readAuthToken } from "@/utils/authToken";

const WorkspaceLayout = defineAsyncComponent(() => import("@/layout/WorkspaceLayout.vue"));
const WelcomeAuthPage = defineAsyncComponent(() => import("@/components/auth/WelcomeAuthPage.vue"));
const ChangePasswordPage = defineAsyncComponent(() => import("@/components/auth/ChangePasswordPage.vue"));

const userStore = useUserStore();
const bootstrapped = ref(false);

function onUnauthorized(): void {
  if (userStore.loggedIn) {
    ElMessage.warning("登录状态已失效，请重新登录");
  }
  userStore.logout();
}

onMounted(async () => {
  window.addEventListener("ccw:auth-unauthorized", onUnauthorized as EventListener);
  const token = readAuthToken();
  if (!token) {
    userStore.clearUserState();
    bootstrapped.value = true;
    return;
  }
  try {
    const profile = await fetchMe();
    userStore.applyProfile(profile);
  } catch {
    userStore.logout();
  } finally {
    bootstrapped.value = true;
  }
});

onBeforeUnmount(() => {
  window.removeEventListener("ccw:auth-unauthorized", onUnauthorized as EventListener);
});
</script>

<style scoped>
.booting {
  width: 100%;
  height: 100%;
  display: grid;
  place-items: center;
  color: #cbd5e1;
  background: radial-gradient(circle at 20% 20%, #1e293b 0%, #0f172a 55%, #020617 100%);
  font-size: 16px;
}
</style>
