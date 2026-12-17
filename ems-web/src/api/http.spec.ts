import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  AxiosError,
  AxiosHeaders,
  type AxiosAdapter,
  type AxiosResponse,
  type InternalAxiosRequestConfig
} from 'axios'
import { ApiError, http, service, setUnauthorizedHandler } from '@/api/http'
import { clearAuthStorage, getToken, setToken } from '@/utils/auth'

const storageData = new Map<string, string>()
const originalAdapter = service.defaults.adapter

function fakeResponse<T>(config: InternalAxiosRequestConfig, body: T, status = 200): AxiosResponse<T> {
  return {
    data: body,
    status,
    statusText: status === 200 ? 'OK' : 'Error',
    headers: new AxiosHeaders(),
    config
  }
}

beforeEach(() => {
  storageData.clear()
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => storageData.get(key) ?? null,
    setItem: (key: string, value: string) => {
      storageData.set(key, String(value))
    },
    removeItem: (key: string) => {
      storageData.delete(key)
    },
    clear: () => {
      storageData.clear()
    }
  })
  setUnauthorizedHandler(null)
})

afterEach(() => {
  service.defaults.adapter = originalAdapter
  setUnauthorizedHandler(null)
  vi.unstubAllGlobals()
})

describe('Axios 请求封装', () => {
  it('请求自动携带 Authorization: Bearer <token>，并解包统一响应为 data', async () => {
    setToken('jwt-token-123')
    let captured: InternalAxiosRequestConfig | null = null
    service.defaults.adapter = (async (config: InternalAxiosRequestConfig) => {
      captured = config
      return fakeResponse(config, { code: 0, message: 'ok', data: { id: 21 } })
    }) as AxiosAdapter

    const data = await http.get<{ id: number }>('/equipments/21')

    expect(data).toEqual({ id: 21 })
    expect(captured).not.toBeNull()
    expect(captured!.headers.get('Authorization')).toBe('Bearer jwt-token-123')
    expect(captured!.url).toBe('/equipments/21')
  })

  it('未登录时不携带 Authorization 头', async () => {
    clearAuthStorage()
    expect(getToken()).toBe('')
    let captured: InternalAxiosRequestConfig | null = null
    service.defaults.adapter = (async (config: InternalAxiosRequestConfig) => {
      captured = config
      return fakeResponse(config, { code: 0, message: 'ok', data: null })
    }) as AxiosAdapter

    await http.get('/meta/enums')
    expect(captured!.headers.get('Authorization')).toBeUndefined()
  })

  it('响应体 code=401 时触发未授权处理并抛出 ApiError(401)', async () => {
    const handler = vi.fn()
    setUnauthorizedHandler(handler)
    service.defaults.adapter = (async (config: InternalAxiosRequestConfig) =>
      fakeResponse(config, { code: 401, message: '账号已停用', data: null }, 200)) as AxiosAdapter

    await expect(http.get('/equipments')).rejects.toMatchObject({ code: 401, message: '账号已停用' })
    expect(handler).toHaveBeenCalledWith('账号已停用')
  })

  it('HTTP 401 错误响应触发未授权处理并抛出 ApiError(401)', async () => {
    const handler = vi.fn()
    setUnauthorizedHandler(handler)
    service.defaults.adapter = (async (config: InternalAxiosRequestConfig) => {
      const response = fakeResponse(config, { code: 401, message: '未登录或登录已过期', data: null }, 401)
      throw new AxiosError('Request failed with status code 401', AxiosError.ERR_BAD_REQUEST, config, null, response)
    }) as AxiosAdapter

    await expect(http.get('/equipments')).rejects.toBeInstanceOf(ApiError)
    expect(handler).toHaveBeenCalledWith('未登录或登录已过期')
  })
})
