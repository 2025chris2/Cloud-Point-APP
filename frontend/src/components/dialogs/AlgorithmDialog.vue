<template>
  <el-dialog
    :model-value="modelValue"
    :title="schema?.title || '算法参数'"
    width="520px"
    @close="emit('update:modelValue', false)"
  >
    <el-form label-width="120px" class="algorithm-form">
      <template v-for="field in schema?.fields || []" :key="field.key">
        <el-form-item :label="field.label">
          <el-input-number
            v-if="field.type === 'number'"
            v-model="formModel[field.key]"
            :min="field.min"
            :max="field.max"
            :step="field.step || 1"
            controls-position="right"
            style="width: 100%"
          />

          <el-select v-else-if="field.type === 'select'" v-model="formModel[field.key]" style="width: 100%">
            <el-option
              v-for="option in field.options || []"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>

          <el-switch v-else-if="field.type === 'switch'" v-model="formModel[field.key]" />
        </el-form-item>
      </template>
    </el-form>

    <template #footer>
      <div class="dialog-footer">
        <el-button @click="emit('update:modelValue', false)">取消</el-button>
        <el-button type="primary" @click="handleSubmit">执行算法</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { reactive, watch } from "vue";
import type { AlgorithmSchema } from "@/mock/algorithms";

const props = defineProps<{
  modelValue: boolean;
  schema: AlgorithmSchema | null;
}>();

const emit = defineEmits<{
  (event: "update:modelValue", value: boolean): void;
  (event: "submit", payload: Record<string, string | number | boolean>): void;
}>();

const formModel = reactive<Record<string, string | number | boolean>>({});

watch(
  () => props.schema,
  (schema) => {
    for (const key of Object.keys(formModel)) {
      delete formModel[key];
    }
    if (!schema) {
      return;
    }
    for (const field of schema.fields) {
      formModel[field.key] = field.defaultValue;
    }
  },
  { immediate: true }
);

function handleSubmit(): void {
  emit("submit", { ...formModel });
  emit("update:modelValue", false);
}
</script>

<style scoped>
.algorithm-form {
  padding-top: 6px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>
