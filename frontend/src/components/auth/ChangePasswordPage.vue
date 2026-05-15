<template>
  <div class="password-shell">
    <section class="left-panel">
      <div class="left-content">
        <div class="title">账户安全设置</div>
        <div class="subtitle">修改密码后，系统会为你签发新的登录令牌。</div>
        <div class="subtitle">请使用至少 6 位且不与旧密码相同的新密码。</div>
      </div>
    </section>

    <section class="right-card">
      <div class="form-wrap">
        <div class="panel-head">
          <div class="panel-title">修改密码</div>
          <div class="panel-desc">请输入当前密码和新密码</div>
          <div class="panel-email">当前收件邮箱：{{ maskedEmail || "未绑定邮箱" }}</div>
        </div>

        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" :validate-on-rule-change="false">
          <el-form-item label="当前密码" prop="oldPassword">
            <el-input
              v-model="form.oldPassword"
              maxlength="64"
              type="password"
              show-password
              :validate-event="false"
              placeholder="请输入当前密码"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item label="新密码" prop="newPassword">
            <el-input
              v-model="form.newPassword"
              maxlength="64"
              type="password"
              show-password
              :validate-event="false"
              placeholder="请输入新密码"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item label="确认新密码" prop="newPasswordRepeat">
            <el-input
              v-model="form.newPasswordRepeat"
              maxlength="64"
              type="password"
              show-password
              :validate-event="false"
              placeholder="请再次输入新密码"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item label="邮箱验证码" prop="emailCode">
            <el-row :gutter="10" class="code-row">
              <el-col :span="15">
                <el-input v-model="form.emailCode" maxlength="6" :validate-event="false" placeholder="请输入邮箱验证码">
                  <template #prefix>
                    <el-icon><Lock /></el-icon>
                  </template>
                </el-input>
              </el-col>
              <el-col :span="9">
                <el-button
                  class="code-btn"
                  type="primary"
                  plain
                  :disabled="!canRequestCode || codeCooldown > 0 || submitting"
                  @click="requestChangePasswordCode"
                >
                  {{ codeCooldown > 0 ? `${codeCooldown}s后重试` : "获取验证码" }}
                </el-button>
              </el-col>
            </el-row>
          </el-form-item>
        </el-form>

        <div class="actions">
          <el-button @click="userStore.backToWorkspace()">返回工作区</el-button>
          <el-button type="success" :loading="submitting" @click="submitChangePassword">确认修改</el-button>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref } from "vue";
import type { FormInstance, FormRules } from "element-plus";
import { ElMessage } from "element-plus";
import { Lock } from "@element-plus/icons-vue";
import { askVerifyCode, changePassword } from "@/services/auth";
import { useUserStore } from "@/stores/user";

const userStore = useUserStore();
const formRef = ref<FormInstance>();
const submitting = ref(false);
const codeCooldown = ref(0);
let codeTimer: number | null = null;
const canRequestCode = computed(() => Boolean(userStore.email));
const maskedEmail = computed(() => {
  const email = userStore.email?.trim();
  if (!email || !email.includes("@")) {
    return "";
  }
  const [local, domain] = email.split("@");
  if (!domain) {
    return "";
  }
  const localMasked = local.length <= 2 ? `${local.slice(0, 1)}*` : `${local.slice(0, 2)}***`;
  return `${localMasked}@${domain}`;
});

const form = reactive({
  oldPassword: "",
  newPassword: "",
  newPasswordRepeat: "",
  emailCode: ""
});

const rules: FormRules = {
  oldPassword: [{ required: true, message: "请输入当前密码", trigger: "blur" }],
  newPassword: [
    { required: true, message: "请输入新密码", trigger: "blur" },
    { min: 6, max: 64, message: "新密码长度需在 6-64 位之间", trigger: "blur" }
  ],
  newPasswordRepeat: [
    { required: true, message: "请再次输入新密码", trigger: "blur" },
    {
      validator: (_rule, value: string, callback) => {
        if (value !== form.newPassword) {
          callback(new Error("两次输入的新密码不一致"));
          return;
        }
        callback();
      },
      trigger: "blur"
    }
  ],
  emailCode: [
    { required: true, message: "请输入验证码", trigger: "blur" },
    { min: 6, max: 6, message: "验证码应为 6 位", trigger: "blur" }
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

async function validateFormWithMessage(form: FormInstance | undefined): Promise<boolean> {
  if (!form) {
    return false;
  }
  try {
    await form.validate();
    return true;
  } catch (error) {
    const firstError = extractFirstFormError(error);
    if (firstError) {
      ElMessage.warning(firstError);
    }
    return false;
  }
}

function clearCodeTimer(): void {
  if (codeTimer !== null) {
    window.clearInterval(codeTimer);
    codeTimer = null;
  }
}

function startCodeCooldown(seconds = 60): void {
  clearCodeTimer();
  codeCooldown.value = seconds;
  codeTimer = window.setInterval(() => {
    codeCooldown.value = Math.max(0, codeCooldown.value - 1);
    if (codeCooldown.value <= 0) {
      clearCodeTimer();
    }
  }, 1000);
}

async function requestChangePasswordCode(): Promise<void> {
  if (!userStore.email) {
    ElMessage.warning("当前账号未绑定邮箱");
    return;
  }
  try {
    const result = await askVerifyCode("change-password");
    ElMessage.success(result.message || "验证码已发送");
    startCodeCooldown(60);
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : "验证码发送失败");
  }
}

async function submitChangePassword(): Promise<void> {
  const valid = await validateFormWithMessage(formRef.value);
  if (!valid) {
    return;
  }
  if (form.oldPassword === form.newPassword) {
    ElMessage.warning("新密码不能与当前密码相同");
    return;
  }

  submitting.value = true;
  try {
    const auth = await changePassword({
      oldPassword: form.oldPassword,
      newPassword: form.newPassword,
      emailCode: form.emailCode
    });
    userStore.applyAuth(auth);
    userStore.backToWorkspace();
    ElMessage.success("密码修改成功");
    form.oldPassword = "";
    form.newPassword = "";
    form.newPasswordRepeat = "";
    form.emailCode = "";
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : "修改密码失败");
  } finally {
    submitting.value = false;
  }
}

onBeforeUnmount(() => {
  clearCodeTimer();
});
</script>

<style scoped>
.password-shell {
  width: 100vw;
  height: 100vh;
  display: flex;
  overflow: hidden;
}

.left-panel {
  flex: 1;
  position: relative;
  background: linear-gradient(150deg, #0f172a 0%, #1e293b 45%, #0b1120 100%);
}

.left-panel::after {
  content: "";
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(148, 163, 184, 0.22) 1px, transparent 1px);
  background-size: 18px 18px;
  opacity: 0.6;
}

.left-content {
  position: absolute;
  left: 42px;
  bottom: 56px;
  z-index: 1;
  color: #f8fafc;
  text-shadow: 0 0 12px rgba(0, 0, 0, 0.45);
}

.title {
  font-size: 48px;
  font-weight: 700;
}

.subtitle {
  margin-top: 12px;
  font-size: 16px;
}

.right-card {
  width: 600px;
  background: var(--ccw-color-panel);
  border-left: 1px solid var(--ccw-color-panel-border);
  color: var(--ccw-color-text);
}

.form-wrap {
  margin: 110px 24px 0;
}

.panel-head {
  margin-bottom: 28px;
  text-align: center;
}

.panel-title {
  font-size: 26px;
  font-weight: 700;
}

.panel-desc {
  margin-top: 8px;
  font-size: 14px;
  color: #94a3b8;
}

.panel-email {
  margin-top: 8px;
  font-size: 13px;
  color: #60a5fa;
}

.actions {
  margin-top: 10px;
  display: flex;
  justify-content: center;
  gap: 12px;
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
