/**
 * 表单控件无障碍/浏览器审计补全工具。
 *
 * 背景：Chrome DevTools Issues 会报告
 * 1) A form field element should have an id or name attribute
 * 2) An element doesn't have an autocomplete attribute
 * 组件库（如 van-stepper）内部渲染的 input 无法通过模板属性直接控制，
 * 因此这里统一补齐缺失的 id / name / autocomplete，并用 MutationObserver
 * 覆盖弹窗、Teleport 等后插入 DOM 的表单控件。
 */

/** 这些类型的 input 不参与表单语义审计，跳过补全 */
const SKIPPED_INPUT_TYPES = new Set(['hidden', 'submit', 'button', 'reset', 'image', 'file'])

/** 自增序号：用于生成同一页面内唯一的控件 id/name */
let seq = 0

/**
 * 判断元素是否为需要补全的表单控件。
 * @param el 待判断元素
 */
function isTargetControl(el: Element): el is HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement {
  const tag = el.tagName
  if (tag === 'SELECT' || tag === 'TEXTAREA') return true
  if (tag !== 'INPUT') return false
  const type = ((el as HTMLInputElement).type || 'text').toLowerCase()
  return !SKIPPED_INPUT_TYPES.has(type)
}

/**
 * 为单个表单控件补齐 id / name / autocomplete 属性（已存在则不覆盖）。
 * @param el 表单控件
 * @returns 是否发生了属性修改
 */
export function fillFormControlA11y(el: HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement): boolean {
  let changed = false
  // 1) name：优先沿用已有 name，其次 id，最后按 tag+序号生成
  let name = el.getAttribute('name') || ''
  if (!name) {
    name = el.id || `${el.tagName.toLowerCase()}-${el.type || 'field'}-${++seq}`
    el.setAttribute('name', name)
    changed = true
  }
  // 2) id：缺失时用 name 补，若冲突则追加序号保证唯一
  if (!el.id) {
    let candidate = name
    if (document.getElementById(candidate)) candidate = `${candidate}-${++seq}`
    el.id = candidate
    changed = true
  }
  // 3) autocomplete：密码框给语义值，其余默认 off，避免浏览器误判为可自动填充字段
  if (!el.hasAttribute('autocomplete')) {
    const type = ((el as HTMLInputElement).type || '').toLowerCase()
    const auto = type === 'password' ? 'current-password' : 'off'
    el.setAttribute('autocomplete', auto)
    changed = true
  }
  return changed
}

/**
 * 扫描 root 下所有表单控件并补齐属性。
 * @param root 扫描根节点，默认整页 document
 * @returns 被修改的控件数量
 */
export function ensureFormFieldsA11y(root: ParentNode = document): number {
  const controls: Element[] = []
  // root 自身也可能是控件（如动态插入的 input 节点）
  if (root instanceof Element && isTargetControl(root)) controls.push(root)
  root.querySelectorAll('input, select, textarea').forEach((el) => {
    if (isTargetControl(el)) controls.push(el)
  })
  let count = 0
  controls.forEach((el) => {
    if (fillFormControlA11y(el as HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement)) count += 1
  })
  return count
}

/**
 * 启动全局表单控件补全监听：初始化扫描一次，并监听后续 DOM 变更。
 * @returns 停止监听函数（组件卸载时调用）
 */
export function observeFormA11y(): () => void {
  // 首次挂载先同步补齐已有控件
  ensureFormFieldsA11y(document)
  if (typeof MutationObserver === 'undefined' || !document.body) return () => {}
  // 合并同一轮微任务内的多次 DOM 变更，避免重复扫描整页
  let scheduled = false
  const pendingRoots = new Set<ParentNode>()
  const flush = () => {
    scheduled = false
    pendingRoots.forEach((root) => ensureFormFieldsA11y(root))
    pendingRoots.clear()
  }
  const observer = new MutationObserver((mutations) => {
    mutations.forEach((m) => {
      m.addedNodes.forEach((node) => {
        // 只处理元素节点，文本节点无需扫描
        if (node instanceof Element) pendingRoots.add(node)
      })
    })
    if (pendingRoots.size && !scheduled) {
      scheduled = true
      queueMicrotask(flush)
    }
  })
  observer.observe(document.body, { childList: true, subtree: true })
  return () => observer.disconnect()
}
