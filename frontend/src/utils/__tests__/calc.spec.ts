import { describe, expect, it } from 'vitest'
import {
  calcBinary, calcDailyRate, calcUnitPrice, daysLeftFromRate, formatCalcResult, toNumberOrNull
} from '@/utils/calc'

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

  it('简易计算器四则运算', () => {
    expect(calcBinary(6, '+', 3)).toBe(9)
    expect(calcBinary(6, '-', 3)).toBe(3)
    expect(calcBinary(6, '*', 3)).toBe(18)
    expect(calcBinary(6, '/', 3)).toBe(2)
  })

  it('简易计算器：除数为 0 或非有限数返回 null', () => {
    expect(calcBinary(6, '/', 0)).toBeNull()
    expect(calcBinary(Number.NaN, '+', 1)).toBeNull()
  })

  it('计算结果格式化：整数不带小数点，小数去尾零，错误值提示', () => {
    expect(formatCalcResult(9)).toBe('9')
    expect(formatCalcResult(2.5)).toBe('2.5')
    expect(formatCalcResult(1 / 3)).toBe('0.333333')
    expect(formatCalcResult(null)).toBe('错误')
  })
})
