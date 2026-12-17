import axios, { type AxiosRequestConfig } from 'axios'

export class ApiError extends Error {
  code: string
  constructor(code: string, message: string) {
    super(message)
    this.code = code
  }
}

interface ApiEnvelope<T> {
  code: string
  message: string
  data: T
}

const TOKEN_KEY = 'hi_token'
const DEVICE_KEY = 'hi_device_id'

export function getDeviceId(): string {
  let id = localStorage.getItem(DEVICE_KEY)
  if (!id) {
    id = 'dev-' + Math.random().toString(36).slice(2, 10) + '-' + Date.now().toString(36)
    localStorage.setItem(DEVICE_KEY, id)
  }
  return id
}

const http = axios.create({ baseURL: '/api', timeout: 15000 })

/** 供测试替换 adapter 使用；业务代码请统一走 api 封装。 */
export { http }

http.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) config.headers['X-Auth-Token'] = token
  config.headers['X-Device-Id'] = getDeviceId()
  return config
})

http.interceptors.response.use(
  (resp) => {
    const body = resp.data as ApiEnvelope<unknown>
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === '0') return body.data as never
      return Promise.reject(new ApiError(body.code, body.message || '请求失败'))
    }
    return resp.data as never
  },
  (error) => {
    const status = error?.response?.status
    const body = error?.response?.data as ApiEnvelope<unknown> | undefined
    if (status === 401) {
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem('hi_user')
      if (!location.hash.startsWith('#/login')) {
        location.hash = '#/login'
      }
    }
    const code = body?.code || (status === 401 ? 'E4010' : 'E5000')
    const message = body?.message || error?.message || '网络异常'
    return Promise.reject(new ApiError(code, message))
  }
)

export const api = {
  get: <T>(url: string, params?: Record<string, unknown>) =>
    http.get(url, { params }) as unknown as Promise<T>,
  post: <T>(url: string, data?: unknown, config?: AxiosRequestConfig) =>
    http.post(url, data, config) as unknown as Promise<T>,
  patch: <T>(url: string, data?: unknown) =>
    http.patch(url, data) as unknown as Promise<T>,
  put: <T>(url: string, data?: unknown) =>
    http.put(url, data) as unknown as Promise<T>,
  del: <T>(url: string) =>
    http.delete(url) as unknown as Promise<T>,
  raw: <T>(config: AxiosRequestConfig) =>
    http.request(config) as unknown as Promise<T>
}

export const TOKEN_STORAGE_KEY = TOKEN_KEY
