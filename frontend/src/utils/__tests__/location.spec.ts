import { describe, expect, it } from 'vitest'
import type { LocationNode } from '@/types'
import {
  ancestorCodes,
  buildLocationPathMap,
  flattenLocations,
  locationPathOf,
  resolveExistingCode
} from '@/utils/location'

// 构造一棵五级位置样本树：H01 房屋 → R05 主卧 → Z01 衣柜 → C01 抽屉 → S01 格位
const tree: LocationNode[] = [
  {
    id: 1, code: 'H01', name: '我家', level: 'H', sortOrder: 1,
    children: [
      {
        id: 2, code: 'H01.R05', name: '主卧', level: 'R', sortOrder: 1,
        children: [
          {
            id: 3, code: 'H01.R05.Z01', name: '衣柜', level: 'Z', sortOrder: 1,
            children: [
              {
                id: 4, code: 'H01.R05.Z01.C01', name: '上层抽屉', level: 'C', sortOrder: 1,
                children: [
                  { id: 5, code: 'H01.R05.Z01.C01.S01', name: '左侧格', level: 'S', sortOrder: 1 }
                ]
              }
            ]
          }
        ]
      },
      { id: 6, code: 'H01.R08', name: '厨房', level: 'R', sortOrder: 2 }
    ]
  }
]

describe('位置路径工具', () => {
  it('扁平化：按先序展开并带上深度与是否有子节点', () => {
    const flat = flattenLocations(tree)
    expect(flat.map((n) => n.code)).toEqual([
      'H01', 'H01.R05', 'H01.R05.Z01', 'H01.R05.Z01.C01', 'H01.R05.Z01.C01.S01', 'H01.R08'
    ])
    expect(flat[0].depth).toBe(0)
    expect(flat[0].hasChildren).toBe(true)
    expect(flat[4].depth).toBe(4)
    expect(flat[4].hasChildren).toBe(false)
  })

  it('祖先编码：由近到远逐级截断，不含自身', () => {
    expect(ancestorCodes('H01.R05.Z01.C01.S01')).toEqual([
      'H01.R05.Z01.C01', 'H01.R05.Z01', 'H01.R05', 'H01'
    ])
    expect(ancestorCodes('H01')).toEqual([])
    expect(ancestorCodes('')).toEqual([])
  })

  it('路径映射：编码转完整中文路径', () => {
    const map = buildLocationPathMap(tree)
    expect(map['H01']).toBe('我家')
    expect(map['H01.R05']).toBe('我家 / 主卧')
    expect(map['H01.R05.Z01']).toBe('我家 / 主卧 / 衣柜')
    expect(map['H01.R05.Z01.C01.S01']).toBe('我家 / 主卧 / 衣柜 / 上层抽屉 / 左侧格')
    expect(map['H01.R08']).toBe('我家 / 厨房')
  })

  it('展示路径：空值返回空串，未命中回退编码本身', () => {
    const map = buildLocationPathMap(tree)
    expect(locationPathOf('H01.R05', map)).toBe('我家 / 主卧')
    expect(locationPathOf('X99.Y01', map)).toBe('X99.Y01')
    expect(locationPathOf('', map)).toBe('')
    expect(locationPathOf(undefined, map)).toBe('')
    expect(locationPathOf(null, map)).toBe('')
  })

  it('收敛编码：末级不存在时回退到最近存在的祖先', () => {
    const codes = flattenLocations(tree).map((n) => n.code)
    expect(resolveExistingCode('H01.R05.Z01.C01.S01', codes)).toBe('H01.R05.Z01.C01.S01')
    // 末级格位未建：回退到容器
    expect(resolveExistingCode('H01.R05.Z01.C01.S02', codes)).toBe('H01.R05.Z01.C01')
    // 多级都不存在：逐级回退到房间
    expect(resolveExistingCode('H01.R05.Z09.C09.S09', codes)).toBe('H01.R05')
    // 完全不存在：返回空串
    expect(resolveExistingCode('X99.Y01', codes)).toBe('')
    expect(resolveExistingCode('', codes)).toBe('')
  })
})
