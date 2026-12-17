export type DeviceMode = 'desktop' | 'tablet' | 'mobile'

export interface SessionUser {
  token: string
  username: string
  displayName: string
  role: string
  expiresInHours?: number
}

export interface Category {
  id: number
  name: string
  defaultYears: number
  icon?: string
}

export interface Item {
  id: number
  name: string
  categoryId: number
  brand?: string
  model?: string
  qty: number
  unit: string
  locationCode: string
  price?: number
  purchaseDate?: string
  expiryDate?: string
  warrantyDate?: string
  useYears?: number
  lowStock?: number
  targetStock?: number
  barcode?: string
  note?: string
  status: string
  daysLeft?: number
  expiryStatus?: 'untracked' | 'expired' | 'urgent' | 'warn' | 'normal'
  stockStatus?: 'untracked' | 'low' | 'normal'
  suggestedQty?: number
  currentValue?: number
  warrantyStatus?: 'untracked' | 'due' | 'normal'
  updatedAt?: string
}

export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface LocationNode {
  id: number
  code: string
  name: string
  level: 'H' | 'R' | 'Z' | 'C' | 'S'
  parentId?: number
  sortOrder: number
  children?: LocationNode[]
}

export interface StockTxn {
  id: number
  itemId: number
  txnType: 'in' | 'out' | 'scrap' | 'return' | 'loan_out'
  qtyDelta: number
  qtyAfter: number
  note?: string
  createdAt: string
}

export interface ExpiryBoard {
  expired: Item[]
  urgent: Item[]
  warn: Item[]
  untrackedCount: number
  totalActive: number
}

export interface Forecast {
  itemId: number
  name: string
  qty: number
  unit: string
  locationCode: string
  sampleCount?: number
  totalConsumed?: number
  windowDays?: number
  dailyRate?: number
  daysLeft?: number
  predictedEmptyDate?: string
  suggestedQty?: number
  alertDays?: number
  status: 'normal' | 'predicted' | 'insufficient' | 'idle'
  reason?: string
}

export interface RestockItem {
  itemId: number
  name: string
  qty: number
  unit: string
  locationCode: string
  sources: Array<'threshold' | 'predicted'>
  suggestedQty?: number
  daysLeft?: number
  predictedEmptyDate?: string
  dailyRate?: number
}

export interface AssetSummary {
  totalValue: number
  originalValue: number
  itemCount: number
  byCategory: Array<{ category: string; value: number; count: number }>
}

export interface Reminder {
  id: number
  itemId: number
  type: string
  level: string
  dueDate?: string
  status: string
  createdAt?: string
}

export interface Feedback {
  id: number
  userId?: number
  category: string
  content: string
  contact?: string
  status: string
  createdAt?: string
}

export interface ItemCreatePayload {
  name: string
  categoryId: number | null
  brand?: string
  model?: string
  qty: number
  unit: string
  locationCode: string
  price?: number | null
  purchaseDate?: string
  expiryDate?: string
  warrantyDate?: string
  useYears?: number | null
  lowStock?: number | null
  targetStock?: number | null
  barcode?: string
  note?: string
}

export type ItemPatchPayload = Partial<ItemCreatePayload> & { status?: string }
