/** 提醒轮询与通知组合式函数：后端巡检落库 reminder，前端定时拉取并按免打扰配置弹通知。 */
import { onMounted, onUnmounted, ref, watch, type Ref } from 'vue'
import { showToast } from 'vant'
import { systemApi } from '@/api'
import type { Reminder } from '@/types'
import { isQuietHour, pickNewReminders, reminderBody, reminderTitle } from '@/utils/notify'

// 已通知过的提醒 id 持久化键，刷新页面后不重复弹窗
const NOTIFIED_KEY = 'hi_notified_reminders'
// 轮询间隔：60 秒拉取一次待处理提醒
const POLL_MS = 60_000

/** 读取已通知 id 集合：解析失败时返回空集合，避免脏数据阻断通知。 */
function loadNotified(): Set<number> {
  try {
    // 从本地存储读取 JSON 数组
    const raw = localStorage.getItem(NOTIFIED_KEY)
    const arr = raw ? (JSON.parse(raw) as unknown) : []
    // 只接受数字元素，过滤异常值
    return new Set(Array.isArray(arr) ? arr.filter((n): n is number => typeof n === 'number') : [])
  } catch {
    // 解析异常时从空集合重新开始
    return new Set()
  }
}

/** 保存已通知 id 集合，最多保留最近 200 条防止无限增长。 */
function saveNotified(ids: Set<number>) {
  // 截取尾部最近记录并写回 localStorage
  const arr = Array.from(ids).slice(-200)
  localStorage.setItem(NOTIFIED_KEY, JSON.stringify(arr))
}

/** 尝试发送浏览器桌面通知；未授权或不支持时返回 false，由调用方降级为页内提示。 */
function fireDesktop(title: string, body: string): boolean {
  // 浏览器不支持 Notification API 时直接降级
  if (typeof Notification === 'undefined') return false
  // 未获得授权时不弹窗，避免打扰
  if (Notification.permission !== 'granted') return false
  // 创建桌面通知（失败时静默降级）
  try {
    new Notification(title, { body })
    return true
  } catch {
    return false
  }
}

/** 提醒轮询器：传入登录 token 的 Ref，登录后自动开始轮询，退出登录后停止。 */
export function useReminderNotifier(token: Ref<string | undefined>) {
  // 待处理提醒数量，用于顶部铃铛角标展示
  const pendingCount = ref(0)
  // 轮询定时器句柄
  let timer: ReturnType<typeof setInterval> | null = null

  /** 立即刷新一次：并行拉取提醒与全局配置，筛选新提醒并触发通知。 */
  async function refresh() {
    // 未登录时不轮询，同时清零角标
    if (!token.value) {
      pendingCount.value = 0
      return
    }
    try {
      // 并行获取提醒列表与配置，配置失败时使用空对象兜底
      const [reminders, config] = await Promise.all([
        systemApi.reminders(),
        systemApi.config().catch(() => ({} as Record<string, string>))
      ])
      // 提醒列表可能为空，统一归一为数组
      const list: Reminder[] = reminders || []
      // 统计待处理数量用于角标
      pendingCount.value = list.filter((r) => r.status === 'pending').length
      // 读取历史已通知 id，结合免打扰时段计算本次新提醒
      const notified = loadNotified()
      const quiet = isQuietHour(config.notify_quiet_hours)
      const fresh = pickNewReminders(list, notified, quiet)
      // 无新提醒时直接结束本轮
      if (fresh.length === 0) return
      // 标记为新已通知并持久化，避免重复弹窗
      fresh.forEach((r) => notified.add(r.id))
      saveNotified(notified)
      // 组装通知标题与正文（多条时汇总数量）
      const first = fresh[0]
      const title = reminderTitle(first.type)
      const body = fresh.length === 1 ? reminderBody(first) : `有 ${fresh.length} 条待处理提醒，最新：${reminderBody(first)}`
      // 优先桌面通知，未授权则降级为页内轻提示
      if (!fireDesktop(title, body)) showToast(`${title}：${body}`)
    } catch {
      // 轮询失败（离线/未登录等）不影响页面使用，等待下个周期重试
    }
  }

  /** 启动轮询：先立即刷新一次，再按周期执行。 */
  function start() {
    // 防止重复启动造成多个定时器
    stop()
    void refresh()
    // 定时轮询后端提醒表
    timer = setInterval(() => void refresh(), POLL_MS)
  }

  /** 停止轮询并清理定时器。 */
  function stop() {
    // 存在定时器时清除并置空
    if (timer) {
      clearInterval(timer)
      timer = null
    }
  }

  /** 用户点击铃铛时申请桌面通知权限（需用户手势触发），随后立即刷新。 */
  async function requestPermission() {
    // 浏览器支持且尚未决定权限时发起申请
    if (typeof Notification !== 'undefined' && Notification.permission === 'default') {
      try {
        // 请求用户授权桌面通知
        await Notification.requestPermission()
      } catch {
        // 申请失败保持降级为页内提示
      }
    }
    // 权限变化后立即重新拉取并通知
    await refresh()
  }

  // 组件挂载时若已登录则启动轮询
  onMounted(() => {
    if (token.value) start()
  })

  // 监听登录态变化：登录启动、退出停止
  watch(token, (t) => {
    if (t) start()
    else stop()
  })

  // 组件卸载时清理定时器
  onUnmounted(stop)

  // 暴露给组件使用的方法与状态
  return { pendingCount, refresh, start, stop, requestPermission }
}
