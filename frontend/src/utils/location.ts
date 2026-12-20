import type { LocationNode } from '@/types'

/** 扁平化后的位置节点：附带树深度与是否有子节点，便于树形渲染与选择器使用 */
export interface FlatLocation extends LocationNode {
  depth: number
  hasChildren: boolean
}

/**
 * 将五级位置树按先序展开为扁平数组。
 * 用于位置选择器、路径计算等需要全量节点的场景。
 */
export function flattenLocations(tree: LocationNode[]): FlatLocation[] {
  // 结果数组：按先序遍历顺序写入
  const out: FlatLocation[] = []
  // 递归遍历：记录当前深度
  const walk = (nodes: LocationNode[], depth: number) => {
    for (const n of nodes) {
      const children = n.children || []
      // 复制节点并补充 depth / hasChildren 渲染信息
      out.push({ ...n, depth, hasChildren: children.length > 0 })
      // 有子节点则继续向下展开
      if (children.length) walk(children, depth + 1)
    }
  }
  walk(tree, 0)
  return out
}

/**
 * 返回编码的所有祖先编码（由近到远，不含自身）。
 * 例：H01.R05.Z01 → ['H01.R05', 'H01']
 */
export function ancestorCodes(code: string): string[] {
  // 按 "." 逐级截断父编码
  const out: string[] = []
  let cur = code || ''
  while (cur.includes('.')) {
    cur = cur.slice(0, cur.lastIndexOf('.'))
    if (cur) out.push(cur)
  }
  return out
}

/**
 * 构建「位置编码 → 完整中文路径」映射。
 * 例：H01.R05.Z01 → "房屋 / 卧室 / 衣柜"；未在树中的编码不写入，由 locationPathOf 回退显示原编码。
 */
export function buildLocationPathMap(tree: LocationNode[]): Record<string, string> {
  // 先建立编码到节点的索引，便于按父编码回溯
  const byCode = new Map<string, LocationNode>()
  const walk = (nodes: LocationNode[]) => {
    for (const n of nodes) {
      byCode.set(n.code, n)
      if (n.children?.length) walk(n.children)
    }
  }
  walk(tree)

  // 路径缓存：避免重复回溯
  const cache: Record<string, string> = {}
  const resolve = (code: string): string => {
    if (cache[code]) return cache[code]
    const node = byCode.get(code)
    // 编码不在树中：保留编码本身
    if (!node) return code
    // 父编码：按最后一个点截断（编码规则 H.R.Z.C.S）
    const parentCode = code.includes('.') ? code.slice(0, code.lastIndexOf('.')) : ''
    const parentPath = parentCode ? resolve(parentCode) : ''
    // 父节点存在则拼接中文路径，否则直接使用自身名称
    const path = parentCode && byCode.has(parentCode) ? `${parentPath} / ${node.name}` : node.name
    cache[code] = path
    return path
  }
  // 预计算所有节点路径，返回给调用方复用
  for (const code of byCode.keys()) resolve(code)
  return cache
}

/** 取编码的展示路径：优先中文全路径，未命中回退编码本身；空编码返回空串 */
export function locationPathOf(code: string | undefined | null, map: Record<string, string>): string {
  if (!code) return ''
  return map[code] || code
}

/**
 * 把可能不存在的编码收敛到树中最近存在的节点编码。
 * 例：物品编码 H01.R05.Z01.C01.S01 若末级格位未建，则回退到 H01.R05.Z01.C01。
 * 全部不存在时返回空串。
 */
export function resolveExistingCode(code: string, existingCodes: Iterable<string>): string {
  // 转为集合便于 O(1) 判断
  const set = new Set(existingCodes)
  let cur = code || ''
  while (cur) {
    if (set.has(cur)) return cur
    // 已到顶层仍不存在则结束
    if (!cur.includes('.')) break
    cur = cur.slice(0, cur.lastIndexOf('.'))
  }
  return ''
}
