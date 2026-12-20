import { afterEach, describe, expect, it } from 'vitest'
import { createApp, h } from 'vue'
import { Stepper } from 'vant'
import { ensureFormFieldsA11y, fillFormControlA11y, observeFormA11y } from '@/utils/formA11y'

/** 每个用例结束后清理挂载到 body 的节点，避免污染后续 DOM */
afterEach(() => {
  document.body.innerHTML = ''
})

describe('表单控件无障碍补全', () => {
  it('为缺少属性的 input 补齐 id、name 与 autocomplete=off', () => {
    const input = document.createElement('input')
    input.type = 'text'
    const changed = fillFormControlA11y(input)
    expect(changed).toBe(true)
    expect(input.id).not.toBe('')
    expect(input.name).toBe(input.id)
    expect(input.autocomplete).toBe('off')
  })

  it('密码框默认补全为 current-password，保留已有 name/id/autocomplete', () => {
    const input = document.createElement('input')
    input.type = 'password'
    fillFormControlA11y(input)
    expect(input.autocomplete).toBe('current-password')

    const custom = document.createElement('input')
    custom.id = 'login-user'
    custom.name = 'username'
    custom.autocomplete = 'username'
    expect(fillFormControlA11y(custom)).toBe(false)
    expect(custom.id).toBe('login-user')
    expect(custom.name).toBe('username')
    expect(custom.autocomplete).toBe('username')
  })

  it('扫描容器时为 select、textarea 补齐属性并跳过 hidden input', () => {
    const root = document.createElement('div')
    root.innerHTML = '<select><option>a</option></select><textarea></textarea><input type="hidden"><input type="file">'
    const count = ensureFormFieldsA11y(root)
    expect(count).toBe(2)
    const select = root.querySelector('select')!
    const textarea = root.querySelector('textarea')!
    expect(select.id).not.toBe('')
    expect(select.name).toBe(select.id)
    expect(select.getAttribute('autocomplete')).toBe('off')
    expect(textarea.id).not.toBe('')
    expect(textarea.getAttribute('autocomplete')).toBe('off')
    const hidden = root.querySelector('input[type="hidden"]')!
    expect(hidden.hasAttribute('id')).toBe(false)
  })

  it('能修复 van-stepper 内部渲染出的无 id/name 输入框', () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({ render: () => h(Stepper, { modelValue: 1 }) })
    app.mount(host)
    const inner = host.querySelector('input')!
    expect(inner.hasAttribute('id')).toBe(false)
    const count = ensureFormFieldsA11y(host)
    expect(count).toBe(1)
    expect(inner.id).not.toBe('')
    expect(inner.name).toBe(inner.id)
    expect(inner.autocomplete).toBe('off')
    app.unmount()
  })

  it('MutationObserver 自动补齐后插入 DOM 的弹窗表单控件', async () => {
    const stop = observeFormA11y()
    const popup = document.createElement('div')
    popup.innerHTML = '<input type="text" placeholder="动态输入框">'
    document.body.appendChild(popup)
    // MutationObserver 回调在微任务中执行，等待一轮宏任务确保已处理
    await new Promise((resolve) => setTimeout(resolve, 0))
    const input = popup.querySelector('input')!
    expect(input.id).not.toBe('')
    expect(input.name).toBe(input.id)
    expect(input.autocomplete).toBe('off')
    stop()
  })
})
