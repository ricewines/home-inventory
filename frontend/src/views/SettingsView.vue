<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2 class="page-title">设置与反馈</h2>
        <div class="page-sub">账号、设备形态、业务阈值与使用反馈</div>
      </div>
    </div>

    <div class="grid" :class="app.device === 'mobile' ? 'one-col' : 'two-col'">
      <!-- 账号 -->
      <div class="card">
        <div class="card-title">账号与本机</div>
        <div class="row-between" style="margin-bottom: 12px">
          <div class="row">
            <span class="avatar" style="background: var(--brand)">{{ (auth.displayName || '访').slice(0, 1) }}</span>
            <div>
              <b>{{ auth.displayName || auth.user?.username }}</b>
              <div class="muted">{{ auth.user?.username }} · {{ auth.user?.role === 'admin' ? '管理员' : '成员' }}</div>
            </div>
          </div>
          <span class="pill" :class="auth.deviceTrusted ? 'pill-ok' : 'pill-muted'">
            {{ auth.deviceTrusted ? '本机已信任' : '未信任' }}
          </span>
        </div>
        <div class="row wrap" style="gap: 8px">
          <van-button size="small" type="primary" plain @click="toggleTrust">
            {{ auth.deviceTrusted ? '取消本机信任' : '信任本机免登录' }}
          </van-button>
          <van-button size="small" type="danger" plain @click="logout">退出登录</van-button>
        </div>
        <div class="muted" style="margin-top: 10px">
          可信设备：下次打开自动进入，无需输入密码；公共设备请勿开启。
        </div>
      </div>

      <!-- 设备形态 -->
      <div class="card">
        <div class="card-title">设备形态预览</div>
        <div class="row wrap" style="gap: 8px">
          <van-button
            v-for="m in devices"
            :key="m.value"
            size="small"
            :type="app.device === m.value ? 'primary' : 'default'"
            @click="app.setDevice(m.value)"
          >{{ m.label }}</van-button>
        </div>
        <div class="muted" style="margin-top: 10px">
          也可按 <b>D</b> 键打开隐藏设置面板快速切换设备形态。
        </div>
      </div>
    </div>

    <!-- 阈值设置 -->
    <div class="card" style="margin-top: 14px">
      <div class="card-title">
        <span>业务阈值（全局）</span>
        <van-button size="mini" type="primary" plain :loading="savingCfg" @click="saveConfig">保存阈值</van-button>
      </div>
      <div class="form-grid">
        <div>
          <label class="field-label">临期阈值（天）</label>
          <van-field v-model="cfgForm.expiry_warn_days" type="number" name="cfg-form-expiry-warn-days" id="cfg-form-expiry-warn-days" autocomplete="off" />
        </div>
        <div>
          <label class="field-label">紧急阈值（天）</label>
          <van-field v-model="cfgForm.expiry_urgent_days" type="number" name="cfg-form-expiry-urgent-days" id="cfg-form-expiry-urgent-days" autocomplete="off" />
        </div>
        <div>
          <label class="field-label">消耗预测提前量 L（天）</label>
          <van-field v-model="cfgForm.consumption_alert_days" type="number" name="cfg-form-consumption-alert-days" id="cfg-form-consumption-alert-days" autocomplete="off" />
        </div>
        <div>
          <label class="field-label">消耗统计窗口 W（天）</label>
          <van-field v-model="cfgForm.consumption_window_days" type="number" name="cfg-form-consumption-window-days" id="cfg-form-consumption-window-days" autocomplete="off" />
        </div>
        <div>
          <label class="field-label">巡检周期 T_scan（天，须 ≤ L/2）</label>
          <van-field v-model="cfgForm.scan_interval_days" type="number" name="cfg-form-scan-interval-days" id="cfg-form-scan-interval-days" autocomplete="off" />
        </div>
        <div>
          <label class="field-label">最小样本数 N_min</label>
          <van-field v-model="cfgForm.consumption_min_samples" type="number" name="cfg-form-consumption-min-samples" id="cfg-form-consumption-min-samples" autocomplete="off" />
        </div>
      </div>
    </div>

    <!-- 反馈 -->
    <div class="card" style="margin-top: 14px">
      <div class="card-title">用户反馈</div>
      <div class="form-grid">
        <div>
          <label class="field-label">反馈类型</label>
          <select v-model="fb.category" class="select" name="fb-category" id="fb-category" autocomplete="off">
            <option value="bug">问题反馈</option>
            <option value="feature">功能建议</option>
            <option value="other">其他</option>
          </select>
        </div>
        <div>
          <label class="field-label">联系方式（选填）</label>
          <van-field v-model="fb.contact" placeholder="手机号 / 微信" name="fb-contact" id="fb-contact" autocomplete="off" />
        </div>
        <div class="full">
          <label class="field-label">反馈内容</label>
          <van-field v-model="fb.content" type="textarea" rows="3" placeholder="描述遇到的问题或希望新增的功能" name="fb-content" id="fb-content" autocomplete="off" />
        </div>
      </div>
      <div class="row" style="justify-content: flex-end; margin-top: 12px">
        <van-button size="small" type="primary" :loading="sendingFb" @click="submitFeedback">提交反馈</van-button>
      </div>

      <div class="card-title" style="margin-top: 18px">最近反馈</div>
      <div v-if="fbList.length === 0" class="empty">还没有反馈记录</div>
      <div v-for="f in fbList" :key="f.id" style="padding: 10px 0; border-bottom: 1px solid var(--line)">
        <div class="row-between">
          <span class="pill" :class="fbClass(f.category)">{{ fbLabel(f.category) }}</span>
          <span class="muted">{{ (f.createdAt || '').replace('T', ' ').slice(0, 16) }}</span>
        </div>
        <div style="margin-top: 6px; font-size: 13.5px">{{ f.content }}</div>
      </div>
    </div>

    <!-- 备份 -->
    <div class="card" style="margin-top: 14px">
      <div class="card-title">数据备份</div>
      <div class="row wrap" style="gap: 8px">
        <van-button size="small" plain type="primary" @click="exportBackup">导出 JSON</van-button>
        <label class="upload-btn">
          导入合并
          <input type="file" accept="application/json,.json" hidden @change="onImportFile" name="import-file" id="import-file" autocomplete="off" />
        </label>
      </div>
      <div class="muted" style="margin-top: 8px">导出包含位置树、物品与库存流水；导入按位置编码/物品信息合并。</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { systemApi } from '@/api'
import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'
import type { DeviceMode, Feedback } from '@/types'

const app = useAppStore()
const auth = useAuthStore()
const router = useRouter()

const devices: Array<{ label: string; value: DeviceMode }> = [
  { label: '电脑', value: 'desktop' },
  { label: '平板', value: 'tablet' },
  { label: '手机', value: 'mobile' }
]

const cfgForm = reactive<Record<string, string>>({
  expiry_warn_days: '30',
  expiry_urgent_days: '7',
  consumption_alert_days: '7',
  consumption_window_days: '90',
  scan_interval_days: '1',
  consumption_min_samples: '3'
})
const savingCfg = ref(false)

const fb = reactive({ category: 'bug', content: '', contact: '' })
const sendingFb = ref(false)
const fbList = ref<Feedback[]>([])

function fbLabel(c: string) {
  return ({ bug: '问题', feature: '建议', other: '其他' } as Record<string, string>)[c] || c
}
function fbClass(c: string) {
  return c === 'bug' ? 'pill-danger' : c === 'feature' ? 'pill-info' : 'pill-muted'
}

async function toggleTrust() {
  try {
    if (auth.deviceTrusted) {
      await auth.untrustThisDevice()
      showToast('已取消本机信任')
    } else {
      await auth.trustThisDevice('本机')
      showToast('已信任本机')
    }
  } catch (e) {
    showToast((e as Error).message)
  }
}

async function logout() {
  await auth.logout()
  router.replace('/login')
}

async function loadConfig() {
  try {
    const cfg = await systemApi.config()
    for (const k of Object.keys(cfgForm)) {
      if (cfg[k] != null) cfgForm[k] = cfg[k]
    }
  } catch (e) {
    showToast((e as Error).message)
  }
}

async function saveConfig() {
  savingCfg.value = true
  try {
    for (const [k, v] of Object.entries(cfgForm)) {
      await systemApi.setConfig(k, String(v))
    }
    showToast('阈值已保存')
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    savingCfg.value = false
  }
}

async function loadFeedback() {
  try {
    fbList.value = await systemApi.feedbackList()
  } catch {
    // 反馈列表失败不阻断
  }
}

async function submitFeedback() {
  if (!fb.content.trim()) {
    showToast('请填写反馈内容')
    return
  }
  sendingFb.value = true
  try {
    await systemApi.addFeedback(fb.category, fb.content.trim(), fb.contact.trim() || undefined)
    fb.content = ''
    fb.contact = ''
    showToast('反馈已提交，感谢')
    await loadFeedback()
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    sendingFb.value = false
  }
}

async function exportBackup() {
  try {
    const data = await systemApi.exportBackup()
    const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `home-inventory-backup-${new Date().toISOString().slice(0, 10)}.json`
    a.click()
    URL.revokeObjectURL(url)
    showToast('已下载备份')
  } catch (e) {
    showToast((e as Error).message)
  }
}

async function onImportFile(ev: Event) {
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  try {
    const text = await file.text()
    const payload = JSON.parse(text) as Record<string, unknown>
    const res = await systemApi.importBackup(payload)
    showToast(`导入完成：位置 ${res.importedLocations}，物品 ${res.importedItems}，失败 ${res.failed}`)
  } catch (e) {
    showToast(e instanceof Error ? e.message : '导入失败')
  }
}

onMounted(() => {
  loadConfig()
  loadFeedback()
})
</script>

<style scoped>
.two-col {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.one-col {
  grid-template-columns: minmax(0, 1fr);
}
.select {
  width: 100%;
  height: 40px;
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 0 10px;
  font-size: 14px;
  background: #fff;
  outline: none;
}
.upload-btn {
  display: inline-flex;
  align-items: center;
  padding: 0 14px;
  height: 30px;
  border: 1px solid var(--line);
  border-radius: 999px;
  font-size: 12px;
  color: var(--brand-dark);
  cursor: pointer;
  background: #fff;
}
</style>
