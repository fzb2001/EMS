import axios, { AxiosError, type AxiosRequestConfig, type AxiosResponse } from 'axios'
import { ElMessage } from 'element-plus'
import { getToken } from '@/utils/auth'

export interface ApiResult<T> {
  code: number
  message: string
  data: T
}

export class ApiError extends Error {
  code: number
  data?: unknown

  constructor(code: number, message: string, data?: unknown) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.data = data
  }
}

type UnauthorizedHandler = (message?: string) => void
let unauthorizedHandler: UnauthorizedHandler | null = null

/** 由 main.ts 注入：清除登录态并跳转登录页（避免 http 模块与 router/store 循环依赖） */
export function setUnauthorizedHandler(handler: UnauthorizedHandler | null): void {
  unauthorizedHandler = handler
}

export const service = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 15000
})

service.interceptors.request.use((config) => {
  const token = getToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

service.interceptors.response.use(
  (response: AxiosResponse<ApiResult<unknown>>) => {
    const body = response.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) {
        return body.data as never
      }
      if (body.code === 401) {
        unauthorizedHandler?.(body.message)
        return Promise.reject(new ApiError(401, body.message || '未登录或登录已过期', body.data))
      }
      ElMessage.error(body.message || '请求失败')
      return Promise.reject(new ApiError(body.code, body.message || '请求失败', body.data))
    }
    return body as never
  },
  (error: AxiosError<ApiResult<unknown>>) => {
    const status = error.response?.status ?? 0
    const body = error.response?.data
    const message =
      body?.message || (status === 401 ? '未登录或登录已过期' : error.message || '网络异常，请稍后重试')
    if (status === 401) {
      unauthorizedHandler?.(body?.message)
      return Promise.reject(new ApiError(401, message, body?.data))
    }
    ElMessage.error(message)
    return Promise.reject(new ApiError(status, message, body?.data))
  }
)

/**
 * 统一请求入口：响应拦截器已把 { code, message, data } 解包为 data，
 * 业务代码直接拿到 data 或捕获 ApiError（code/data 可用于 409 冲突分支）。
 */
export const http = {
  get<T>(url: string, params?: Record<string, unknown>, config?: AxiosRequestConfig): Promise<T> {
    return service.get(url, { params, ...config }) as unknown as Promise<T>
  },
  post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return service.post(url, data, config) as unknown as Promise<T>
  },
  put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return service.put(url, data, config) as unknown as Promise<T>
  },
  delete<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
    return service.delete(url, config) as unknown as Promise<T>
  }
}
