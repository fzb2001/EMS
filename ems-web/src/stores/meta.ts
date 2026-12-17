import { ref } from 'vue'
import { defineStore } from 'pinia'
import { fetchEnums } from '@/api/system'
import type { EnumMap, EnumOption } from '@/types'

let loadingPromise: Promise<EnumMap> | null = null

/**
 * 枚举缓存：统一走 GET /api/meta/enums，避免在前端模板硬编码状态中文。
 */
export const useMetaStore = defineStore('meta', () => {
  const enums = ref<EnumMap>({})

  async function loadEnums(force = false): Promise<EnumMap> {
    if (!force && Object.keys(enums.value).length > 0) {
      return enums.value
    }
    if (!loadingPromise) {
      loadingPromise = fetchEnums()
        .then((data) => {
          enums.value = data
          return data
        })
        .finally(() => {
          loadingPromise = null
        })
    }
    return loadingPromise
  }

  function options(key: string): EnumOption[] {
    return enums.value[key] ?? []
  }

  function labelOf(key: string, value: string | null | undefined): string {
    if (!value) {
      return '—'
    }
    return options(key).find((item) => item.value === value)?.label ?? value
  }

  function reset(): void {
    enums.value = {}
  }

  return { enums, loadEnums, options, labelOf, reset }
})
