<template>
  <div class="welcome-shell">
    <section class="left-panel">
      <div class="welcome-title">
        <div class="title-main">欢迎来到点云工作台</div>
        <div class="title-sub">CloudCompare + Potree + Spring Boot</div>
        <div class="title-sub">登录后可进行点云上传、处理、配准与可视化</div>
      </div>
    </section>

    <section class="right-card">
      <div v-if="activeTab === 'login'" class="form-wrap">
        <div class="panel-head">
          <div class="panel-title">登录</div>
          <div class="panel-desc">请输入账号和密码</div>
        </div>

        <el-form ref="loginFormRef" :model="loginForm" :rules="loginRules" :validate-on-rule-change="false">
          <el-form-item prop="account">
            <el-input v-model="loginForm.account" maxlength="64" :validate-event="false" placeholder="输入用户名或邮箱">
              <template #prefix>
                <el-icon><User /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item prop="password">
            <el-input v-model="loginForm.password" maxlength="64" type="password" show-password :validate-event="false" placeholder="输入密码">
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-row>
            <el-col :span="12" class="login-left">
              <el-checkbox v-model="loginForm.remember" label="记住我" />
            </el-col>
            <el-col :span="12" class="login-right">
              <el-link type="primary" @click="activeTab = 'register'">立即注册</el-link>
            </el-col>
          </el-row>
        </el-form>

        <div class="action-row">
          <el-button type="success" plain :loading="submitting" @click="submitLogin">立即登录</el-button>
        </div>
      </div>

      <div v-else class="form-wrap">
        <div class="panel-head">
          <div class="panel-title">注册新用户</div>
          <div class="panel-desc">欢迎注册，请填写以下信息</div>
        </div>

        <el-form ref="registerFormRef" :model="registerForm" :rules="registerRules" :validate-on-rule-change="false">
          <el-form-item prop="username">
            <el-input v-model="registerForm.username" maxlength="32" :validate-event="false" placeholder="用户名">
              <template #prefix>
                <el-icon><User /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item prop="displayName">
            <el-input v-model="registerForm.displayName" maxlength="64" :validate-event="false" placeholder="显示名称（可选）">
              <template #prefix>
                <el-icon><EditPen /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item prop="email">
            <el-input v-model="registerForm.email" maxlength="128" :validate-event="false" placeholder="邮箱">
              <template #prefix>
                <el-icon><Message /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item prop="emailCode">
            <el-row :gutter="10" class="code-row">
              <el-col :span="15">
                <el-input v-model="registerForm.emailCode" maxlength="6" :validate-event="false" placeholder="邮箱验证码">
                  <template #prefix>
                    <el-icon><EditPen /></el-icon>
                  </template>
                </el-input>
              </el-col>
              <el-col :span="9">
                <el-button
                  class="code-btn"
                  type="primary"
                  plain
                  :disabled="!registerEmailValid || registerCodeCooldown > 0 || submitting"
                  @click="requestRegisterCode"
                >
                  {{ registerCodeCooldown > 0 ? `${registerCodeCooldown}s后重试` : "获取验证码" }}
                </el-button>
              </el-col>
            </el-row>
          </el-form-item>

          <el-form-item prop="password">
            <el-input v-model="registerForm.password" maxlength="64" type="password" show-password :validate-event="false" placeholder="密码">
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item prop="passwordRepeat">
            <el-input
              v-model="registerForm.passwordRepeat"
              maxlength="64"
              type="password"
              show-password
              :validate-event="false"
              placeholder="请再次输入密码"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>
        </el-form>

        <div class="action-row">
          <el-button type="warning" plain :loading="submitting" @click="submitRegister">立即注册</el-button>
        </div>

        <div class="switch-row">
          <span>已有账号？</span>
          <el-link type="primary" @click="activeTab = 'login'">立即登录</el-link>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref } from "vue";
import type { FormInstance, FormRules } from "element-plus";
import { ElMessage } from "element-plus";
import { EditPen, Lock, Message, User } from "@element-plus/icons-vue";
import { askVerifyCode, login, register } from "@/services/auth";
import { useUserStore } from "@/stores/user";

const userStore = useUserStore();
const activeTab = ref<"login" | "register">("login");
const submitting = ref(false);
const loginFormRef = ref<FormInstance>();
const registerFormRef = ref<FormInstance>();

const loginForm = reactive({
  account: "",
  password: "",
  remember: true
});

const registerForm = reactive({
  username: "",
  displayName: "",
  email: "",
  emailCode: "",
  password: "",
  passwordRepeat: ""
});
const registerCodeCooldown = ref(0);
let registerCodeTimer: number | null = null;

const registerEmailValid = computed(() => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(registerForm.email));

const loginRules: FormRules = {
  account: [{ required: true, message: "请输入账号", trigger: "blur" }],
  password: [{ required: true, message: "请输入密码", trigger: "blur" }]
};

const registerRules: FormRules = {
  username: [
    { required: true, message: "请输入用户名", trigger: "blur" },
    { min: 3, max: 32, message: "用户名长度需在 3-32 位之间", trigger: "blur" }
  ],
  email: [
    { required: true, message: "请输入邮箱", trigger: "blur" },
    { type: "email", message: "邮箱格式不正确", trigger: "blur" }
  ],
  emailCode: [
    { required: true, message: "请输入验证码", trigger: "blur" },
    { min: 6, max: 6, message: "验证码应为 6 位", trigger: "blur" }
  ],
  password: [
    { required: true, message: "请输入密码", trigger: "blur" },
    { min: 6, max: 64, message: "密码长度需在 6-64 位之间", trigger: "blur" }
  ],
  passwordRepeat: [
    { required: true, message: "请再次输入密码", trigger: "blur" },
    {
      validator: (_rule, value: string, callback) => {
        if (value !== registerForm.password) {
          callback(new Error("两次密码输入不一致"));
          return;
        }
        callback();
      },
      trigger: "blur"
    }
  ]
};

function extractFirstFormError(error: unknown): string {
  if (!error || typeof error !== "object") {
    return "";
  }
  const entries = Object.values(error as Record<string, Array<{ message?: string }> | undefined>);
  for (const fieldErrors of entries) {
    if (!Array.isArray(fieldErrors) || fieldErrors.length === 0) {
      continue;
    }
    const message = fieldErrors[0]?.message;
    if (typeof message === "string" && message.trim().length > 0) {
      return message.trim();
    }
  }
  return "";
}

async function validateFormWithMessage(formRef: FormInstance | undefined): Promise<boolean> {
  if (!formRef) {
    return false;
  }
  try {
    await formRef.validate();
    return true;
  } catch (error) {
    const firstError = extractFirstFormError(error);
    if (firstError) {
      ElMessage.warning(firstError);
    }
    return false;
  }
}

function clearRegisterCodeTimer(): void {
  if (registerCodeTimer !== null) {
    window.clearInterval(registerCodeTimer);
    registerCodeTimer = null;
  }
}

function startRegisterCodeCooldown(seconds = 60): void {
  clearRegisterCodeTimer();
  registerCodeCooldown.value = seconds;
  registerCodeTimer = window.setInterval(() => {
    registerCodeCooldown.value = Math.max(0, registerCodeCooldown.value - 1);
    if (registerCodeCooldown.value <= 0) {
      clearRegisterCodeTimer();
    }
  }, 1000);
}

async function requestRegisterCode(): Promise<void> {
  if (!registerEmailValid.value) {
    ElMessage.warning("请先输入有效邮箱");
    return;
  }
  try {
    const result = await askVerifyCode("register", registerForm.email);
    ElMessage.success(result.message || "验证码已发送");
    startRegisterCodeCooldown(60);
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : "验证码发送失败");
  }
}

async function submitLogin(): Promise<void> {
  const valid = await validateFormWithMessage(loginFormRef.value);
  if (!valid) {
    return;
  }

  submitting.value = true;
  try {
    const auth = await login({
      account: loginForm.account,
      password: loginForm.password
    });
    userStore.applyAuth(auth);
    ElMessage.success(`欢迎 ${auth.displayName || auth.username} 登录`);
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : "登录失败");
  } finally {
    submitting.value = false;
  }
}

async function submitRegister(): Promise<void> {
  const valid = await validateFormWithMessage(registerFormRef.value);
  if (!valid) {
    return;
  }

  submitting.value = true;
  try {
    await register({
      username: registerForm.username,
      displayName: registerForm.displayName || registerForm.username,
      email: registerForm.email,
      emailCode: registerForm.emailCode,
      password: registerForm.password
    });
    ElMessage.success("注册成功，请登录");

    activeTab.value = "login";
    loginForm.account = registerForm.username;
    loginForm.password = "";

    registerForm.password = "";
    registerForm.passwordRepeat = "";
    registerForm.emailCode = "";
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : "注册失败");
  } finally {
    submitting.value = false;
  }
}

onBeforeUnmount(() => {
  clearRegisterCodeTimer();
});
</script>

<style scoped>
.welcome-shell {
  width: 100vw;
  height: 100vh;
  display: flex;
  overflow: hidden;
}

.left-panel {
  flex: 1;
  position: relative;
  background: radial-gradient(circle at 20% 20%, #1d4ed8 0%, #0f172a 45%, #000000 100%);
}

.left-panel::after {
  content: "";
  position: absolute;
  inset: 0;
  background:
    linear-gradient(120deg, rgba(255, 255, 255, 0.03) 25%, transparent 25%, transparent 50%, rgba(255, 255, 255, 0.03) 50%, rgba(255, 255, 255, 0.03) 75%, transparent 75%, transparent);
  background-size: 26px 26px;
  opacity: 0.35;
}

.welcome-title {
  position: absolute;
  left: 40px;
  bottom: 50px;
  z-index: 1;
  color: #ffffff;
  text-shadow: 0 0 10px rgba(0, 0, 0, 0.65);
}

.title-main {
  font-size: 52px;
  font-weight: 700;
}

.title-sub {
  margin-top: 10px;
  font-size: 16px;
}

.right-card {
  width: 600px;
  background: var(--ccw-color-panel);
  color: var(--ccw-color-text);
  border-left: 1px solid var(--ccw-color-panel-border);
}

.form-wrap {
  margin: 100px 20px 0;
  text-align: center;
}

.panel-head {
  margin-bottom: 50px;
}

.panel-title {
  font-size: 25px;
  font-weight: 700;
}

.panel-desc {
  margin-top: 8px;
  font-size: 14px;
  color: #94a3b8;
}

.login-left {
  text-align: left;
}

.login-right {
  text-align: right;
}

.action-row {
  margin-top: 18px;
}

.action-row :deep(.el-button) {
  width: 270px;
}

.switch-row {
  margin-top: 18px;
  display: flex;
  justify-content: center;
  gap: 8px;
  color: #94a3b8;
  font-size: 14px;
}

.code-row {
  width: 100%;
}

.code-btn {
  width: 100%;
}

@media (max-width: 1024px) {
  .left-panel {
    display: none;
  }

  .right-card {
    width: 100%;
  }
}
</style>
