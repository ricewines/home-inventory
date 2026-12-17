import { describe, expect, it } from 'vitest'
import { calcDailyRate, calcUnitPrice, daysLeftFromRate, toNumberOrNull } from '@/utils/calc'

describe('录入计算器工具', () => {
  it('单价 = 总价 ÷ 数量', () => {
    expect(calcUnitPrice(25.5, 3)).toBeCloseTo(8.5, 6)
    expect(calcUnitPrice('100', '4')).toBe(25)
    expect(calcUnitPrice(10, '2.5')).toBe(4)
  })

  it('单价计算器对空值、0、负数与非数字返回 null', () => {
    expect(calcUnitPrice('', 3)).toBeNull()
    expect(calcUnitPrice(100, '')).toBeNull()
    expect(calcUnitPrice(0, 3)).toBeNull()
    expect(calcUnitPrice(100, -2)).toBeNull()
    expect(calcUnitPrice('abc', 2)).toBeNull()
  })

  it('消耗速率 R = 消耗量 ÷ 天数', () => {
    expect(calcDailyRate(6, 30)).toBeCloseTo(0.2, 6)
    expect(calcDailyRate('11', '30')).toBeCloseTo(0.3666667, 6)
    expect(calcDailyRate(1.5, '3')).toBe(0.5)
  })

  it('速率计算器对空值、0、负数与非数字返回 null', () => {
    expect(calcDailyRate('', 30)).toBeNull()
    expect(calcDailyRate(6, 0)).toBeNull()
    expect(calcDailyRate(-6, 30)).toBeNull()
    expect(calcDailyRate('x', 30)).toBeNull()
  })

  it('预计可用天数向下取整，速率无效时返回占位符', () => {
    expect(daysLeftFromRate(1, 0.367)).toBe(2)
    expect(daysLeftFromRate(5, 0.5)).toBe(10)
    expect(daysLeftFromRate(1, null)).toBe('-')
    expect(daysLeftFromRate(1, 0)).toBe('-')
    expect(daysLeftFromRate(1, -0.5)).toBe('-')
  })

  it('表单数值解析：空串与非法值转 null，0 保留', () => {
    expect(toNumberOrNull('3.5')).toBe(3.5)
    expect(toNumberOrNull(' 0 ')).toBe(0)
    expect(toNumberOrNull('')).toBeNull()
    expect(toNumberOrNull('   ')).toBeNull()
    expect(toNumberOrNull('abc')).toBeNull()
  })
})
