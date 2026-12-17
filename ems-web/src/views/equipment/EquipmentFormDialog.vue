<template>
  <el-dialog
    v-model="visible"
    :title="isEdit ? '编辑设备' : '新增设备'"
    width="580px"
    destroy-on-close
  >
    <el-form ref="formRef" v-loading="optionsLoading" :model="form" :rules="rules" label-width="90px">
      <el-form-item label="设备名称" prop="name">
        <el-input v-model="form.name" maxlength="64" placeholder="如：400T 冲压机" />
      </el-form-item>
      <el-form-item label="设备分类" prop="categoryId">
        <el-select v-model="form.categoryId" placeholder="请选择设备分类" style="width: 100%">
          <el-option v-for="opt in categoryOptions" :key="opt.id" :label="opt.label" :value="opt.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="安装位置" prop="locationId">
        <el-cascader
          v-model="form.locationId"
          :options="locationTree"
          :props="cascaderProps"
          placeholder="请选择产线（厂区 / 车间 / 产线）"
          clearable
          style="width: 100%"
        />
        <div class="form-tip">设备只能挂在三级产线节点下，所属车间由产线父级自动带出</div>
      </el-form-item>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="型号" prop="model">
            <el-input v-model="form.model" maxlength="64" placeholder="如：JH21-400" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="制造商" prop="manufacturer">
            <el-input v-model="form.manufacturer" maxlength="64" placeholder="如：扬锻" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item label="购置日期" prop="purchaseDate">
        <el-date-picker
          v-model="form.purchaseDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="选择购置日期"
          style="width: 220px"
        />
      </el-form-item>
      <el-form-item label="备注" prop="remark">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" show-word-limit />
      </el-form-item>
      <el-alert
        v-if="isEdit"
        type="info"
        :closable="false"
        show-icon
        title="设备状态不在编辑表单中修改，请通过详情页的状态操作（停用 / 报废 / 恢复运行）调整。"
      />
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="onSubmit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { createEquipment, fetchCategoryTree, fetchLocationTree, updateEquipment } from '@/api/equipment'
import type { CategoryNode, Equipment, EquipmentPayload, LocationNode } from '@/types'

const props = defineProps<{
  modelValue: boolean
  equipment?: Equipment | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'saved', equipment: Equipment): void
}>()

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value)
})
const isEdit = computed(() => Boolean(props.equipment?.id))

interface CategoryOption {
  id: number
  label: string
}

const optionsLoading = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const categoryOptions = ref<CategoryOption[]>([])
const locationTree = ref<LocationNode[]>([])
const cascaderProps = {
  value: 'id',
  label: 'name',
  children: 'children',
  emitPath: false,
  checkStrictly: false
} as const

const form = reactive({
  name: '',
  categoryId: null as number | null,
  locationId: null as number | null,
  model: '',
  manufacturer: '',
  purchaseDate: '',
  remark: ''
})

const rules: FormRules = {
  name: [{ required: true, message: '请输入设备名称', trigger: 'blur' }],
  categoryId: [{ required: true, message: '请选择设备分类', trigger: 'change' }],
  locationId: [{ required: true, message: '请选择安装位置（产线）', trigger: 'change' }]
}

function flattenCategories(nodes: CategoryNode[], prefix: string[] = [], out: CategoryOption[] = []): CategoryOption[] {
  for (const node of nodes) {
    const path = [...prefix, node.name]
    out.push({ id: node.id, label: path.join(' / ') })
    if (node.children && node.children.length) {
      flattenCategories(node.children, path, out)
    }
  }
  return out
}

async function loadOptions() {
  optionsLoading.value = true
  try {
    const [categories, locations] = await Promise.all([fetchCategoryTree(), fetchLocationTree()])
    categoryOptions.value = flattenCategories(categories)
    locationTree.value = locations
  } catch {
    // 拦截器已提示
  } finally {
    optionsLoading.value = false
  }
}

function fillForm() {
  const eq = props.equipment
  form.name = eq?.name ?? ''
  form.categoryId = eq?.categoryId ?? null
  form.locationId = eq?.locationId ?? null
  form.model = eq?.model ?? ''
  form.manufacturer = eq?.manufacturer ?? ''
  form.purchaseDate = eq?.purchaseDate ?? ''
  form.remark = eq?.remark ?? ''
}

watch(
  () => props.modelValue,
  async (open) => {
    if (!open) {
      return
    }
    fillForm()
    await loadOptions()
    nextTick(() => formRef.value?.clearValidate())
  }
)

async function onSubmit() {
  if (!formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  submitting.value = true
  try {
    const payload: EquipmentPayload = {
      name: form.name.trim(),
      categoryId: form.categoryId,
      locationId: form.locationId,
      model: form.model.trim(),
      manufacturer: form.manufacturer.trim(),
      purchaseDate: form.purchaseDate || '',
      remark: form.remark.trim()
    }
    const saved = isEdit.value && props.equipment
      ? await updateEquipment(props.equipment.id, payload)
      : await createEquipment(payload)
    ElMessage.success(isEdit.value ? '设备信息已更新' : `设备创建成功，编码 ${saved.code}`)
    emit('saved', saved)
    visible.value = false
  } catch {
    // 保留弹窗与输入
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.form-tip {
  font-size: 12px;
  color: var(--ems-text-muted);
  line-height: 1.6;
}
</style>
