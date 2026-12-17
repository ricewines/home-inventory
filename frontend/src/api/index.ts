import { api } from './http'
import type {
  AssetSummary, Category, ExpiryBoard, Feedback, Forecast, Item, ItemCreatePayload,
  ItemPatchPayload, LocationNode, PageResult, Reminder, RestockItem, SessionUser, StockTxn
} from '@/types'

export const authApi = {
  login: (username: string, password: string, deviceId: string) =>
    api.post<SessionUser>('/auth/login', { username, password, deviceId }),
  register: (username: string, displayName: string, password: string) =>
    api.post<SessionUser>('/auth/register', { username, displayName, password }),
  deviceLogin: (deviceId: string) =>
    api.post<SessionUser>('/auth/device-login', { deviceId }),
  me: () => api.get<{ username: string }>('/auth/me'),
  logout: () => api.post<void>('/auth/logout'),
  trustDevice: (deviceId: string, deviceName?: string) =>
    api.post<void>('/auth/trust-device', { deviceId, deviceName }),
  untrustDevice: (deviceId: string) =>
    api.del<void>(`/auth/trust-device/${encodeURIComponent(deviceId)}`)
}

export const itemApi = {
  list: (params: Record<string, unknown>) => api.get<PageResult<Item>>('/items', params),
  create: (payload: ItemCreatePayload) => api.post<Item>('/items', payload),
  detail: (id: number) => api.get<Item>(`/items/${id}`),
  update: (id: number, payload: ItemPatchPayload) => api.patch<Item>(`/items/${id}`, payload),
  archive: (id: number) => api.del<void>(`/items/${id}`),
  adjustStock: (id: number, payload: { delta?: number; qtyAfter?: number; txnType?: string; note?: string }) =>
    api.post<void>(`/items/${id}/stock`, payload),
  txns: (id: number) => api.get<StockTxn[]>(`/items/${id}/txns`),
  recentTxns: (limit = 100) => api.get<StockTxn[]>('/txns', { limit }),
  purchase: (id: number, payload: { itemId?: number; qty: number; unitPrice?: number | null; note?: string }) =>
    api.post<{ itemId: number; qtyBefore: number; qtyAdded: number; qtyAfter: number }>(`/items/${id}/purchase`, payload),
  handleExpiry: (id: number, action: 'used' | 'discarded' | 'deferred', qty?: number) =>
    api.post<{ qtyAfter?: number }>(`/items/${id}/expiry-handle`, { action, qty }),
  search: (keyword: string) => api.get<Item[]>('/search', { keyword })
}

export const locationApi = {
  tree: () => api.get<LocationNode[]>('/locations/tree'),
  create: (parentCode: string, name: string) => api.post<LocationNode & { items: Item[] }>('/locations', { parentCode, name }),
  rename: (code: string, name: string) => api.patch<void>(`/locations/${encodeURIComponent(code)}`, { name }),
  remove: (code: string) => api.del<void>(`/locations/${encodeURIComponent(code)}`),
  items: (code: string) => api.get<Item[]>(`/locations/${encodeURIComponent(code)}/items`)
}

export const consumptionApi = {
  board: () => api.get<Forecast[]>('/consumption/forecast'),
  detail: (itemId: number) => api.get<Forecast>(`/consumption/${itemId}`),
  recalc: (trigger = 'manual') => api.post<{ updated: number; predicted: number; skippedDedup: number; scanDate: string }>(
    '/consumption/recalc', undefined, { params: { trigger } }),
  handle: (itemId: number, action: 'purchased' | 'ignored' | 'deferred') =>
    api.post<void>(`/consumption/${itemId}/handle`, { action }),
  setAlertDays: (itemId: number, days: number) =>
    api.patch<void>(`/consumption/${itemId}/alert-days`, { days })
}

export const restockApi = {
  merged: () => api.get<RestockItem[]>('/restock'),
  threshold: () => api.get<Item[]>('/restock/threshold')
}

export const systemApi = {
  expiryBoard: () => api.get<ExpiryBoard>('/expiry/board'),
  assets: () => api.get<AssetSummary>('/assets/summary'),
  categories: () => api.get<Category[]>('/categories'),
  reminders: () => api.get<Reminder[]>('/reminders'),
  config: () => api.get<Record<string, string>>('/config'),
  setConfig: (key: string, value: string) => api.put<void>(`/config/${key}`, { value }),
  feedbackList: () => api.get<Feedback[]>('/feedback'),
  addFeedback: (category: string, content: string, contact?: string) =>
    api.post<{ id: number }>('/feedback', { category, content, contact }),
  exportBackup: () => api.get<Record<string, unknown>>('/backup/export'),
  importBackup: (payload: Record<string, unknown>) =>
    api.post<{ importedLocations: number; importedItems: number; failed: number }>('/backup/import', payload)
}
