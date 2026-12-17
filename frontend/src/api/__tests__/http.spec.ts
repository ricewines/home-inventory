import { beforeEach, describe, expect, it } from 'vitest'
import { AxiosError, type AxiosAdapter, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { api, ApiError, http, TOKEN_STORAGE_KEY } from '@/api/http'

function okResponse<T>(config: InternalAxiosRequestConfig, data: T): AxiosResponse<T> {
  return { data, status: 200, statusText: 'OK', headers: {}, config }
}

function setAdapter(adapter: AxiosAdapter) {
  http.defaults.adapter = adapter
}

describe('HTTP 封装', () => {
  beforeEach(() => {
    localStorage.clear()
    localStorage.setItem('hi_device_id', 'dev-unit-test-001')
    window.location.hash = '#/'
  })

  it('自动附带 Token 与设备号，并解包统一响应', async () => {
    localStorage.setItem(TOKEN_STORAGE_KEY, 'token-abc')
    let captured: InternalAxiosRequestConfig | undefined
    setAdapter(async (config) => {
      captured = config
      return okResponse(config, { code: '0', message: 'ok', data: { total: 3, items: [] } })
    })

    const data = await api.get<{ total: number }>('/items', { page: 1, size: 20 })

    expect(data.total).toBe(3)
    expect(captured?.baseURL).toBe('/api')
    expect(captured?.url).toBe('/items')
    expect(captured?.params).toEqual({ page: 1, size: 20 })
    expect(captured?.headers['X-Auth-Token']).toBe('token-abc')
    expect(captured?.headers['X-Device-Id']).toBe('dev-unit-test-001')
  })

  it('未登录时不附带 X-Auth-Token；未生成设备号时自动生成并持久化', async () => {
    localStorage.removeItem('hi_device_id')
    let captured: InternalAxiosRequestConfig | undefined
    setAdapter(async (config) => {
      captured = config
      return okResponse(config, { code: '0', message: 'ok', data: null })
    })

    await api.get('/locations/tree')

    expect(captured?.headers['X-Auth-Token']).toBeUndefined()
    const deviceId = captured?.headers['X-Device-Id'] as string
    expect(deviceId).toMatch(/^dev-/)
    expect(localStorage.getItem('hi_device_id')).toBe(deviceId)
  })

  it('业务码非 0 时抛出 ApiError（携带 code 与 message）', async () => {
    setAdapter(async (config) =>
      okResponse(config, { code: 'E1003', message: '库存不足，当前仅剩 1 提', data: null })
    )

    const err = (await api.post('/items/1/stock', { delta: -5 }).catch((e) => e)) as ApiError

    expect(err).toBeInstanceOf(ApiError)
    expect(err.code).toBe('E1003')
    expect(err.message).toBe('库存不足，当前仅剩 1 提')
  })

  it('401 时清理本地会话并跳转登录页', async () => {
    localStorage.setItem(TOKEN_STORAGE_KEY, 'expired-token')
    localStorage.setItem('hi_user', '{"username":"admin"}')
    window.location.hash = '#/items'

    setAdapter(async (config) => {
      const response = {
        data: { code: 'E4010', message: '未登录或登录已过期', data: null },
        status: 401,
        statusText: 'Unauthorized',
        headers: {},
        config
      } as AxiosResponse
      throw new AxiosError('Request failed with status code 401', 'ERR_BAD_REQUEST', config, null, response)
    })

    const err = (await api.get('/items').catch((e) => e)) as ApiError

    expect(err).toBeInstanceOf(ApiError)
    expect(err.code).toBe('E4010')
    expect(localStorage.getItem(TOKEN_STORAGE_KEY)).toBeNull()
    expect(localStorage.getItem('hi_user')).toBeNull()
    expect(window.location.hash).toBe('#/login')
  })

  it('网络异常且无响应体时映射为 E5000', async () => {
    setAdapter(async () => {
      throw new AxiosError('Network Error', 'ERR_NETWORK')
    })

    const err = (await api.get('/items').catch((e) => e)) as ApiError

    expect(err).toBeInstanceOf(ApiError)
    expect(err.code).toBe('E5000')
  })
})
