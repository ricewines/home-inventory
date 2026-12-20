<template>
  <div class="login-wrap">
    <div class="login-card">
      <div class="login-brand">
        <div class="brand-mark" style="width: 46px; height: 46px; font-size: 21px">库</div>
        <div>
          <h1>家庭全屋库存</h1>
          <p>找得到 · 用不掉 · 不缺货</p>
        </div>
      </div>

      <div class="login-tabs">
        <button type="button" :class="{ on: mode === 'login' }" @click="mode = 'login'">登录</button>
        <button type="button" :class="{ on: mode === 'register' }" @click="mode = 'register'">注册</button>
      </div>

      <van-form @submit="onSubmit">
        <van-cell-group inset>
          <!-- 账号字段声明 autocomplete="username"，密码按登录/注册模式区分语义，避免浏览器误填充 -->
          <van-field
            v-model="form.username"
            name="username"
            id="login-username"
            autocomplete="username"
            label="账号"
            placeholder="请输入账号"
            :rules="[{ required: true, message: '请输入账号' }]"
          />
          <van-field
            v-if="mode === 'register'"
            v-model="form.displayName"
            name="displayName"
            id="login-display-name"
            autocomplete="nickname"
            label="显示名"
            placeholder="家人看到的名字，如：爸爸"
          />
          <van-field
            v-model="form.password"
            type="password"
            name="password"
            id="login-password"
            :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
            label="密码"
            placeholder="请输入密码"
            :rules="[{ required: true, message: '请输入密码' }]"
          />
        </van-cell-group>

        <div v-if="mode === 'login'" class="trust-row">
          <van-checkbox v-model="trustChecked" icon-size="16px">
            信任本机，下次免密码登录
          </van-checkbox>
        </div>

        <div style="padding: 16px 16px 0">
          <van-button round block type="primary" native-type="submit" :loading="loading">
            {{ mode === 'login' ? '登录' : '注册并登录' }}
          </van-button>
        </div>
      </van-form>

      <div class="login-hint">
        演示账号：<b>admin / 123456</b>　<b>池老师 / 8888</b>
      </div>
      <div v-if="deviceTrying" class="muted" style="text-align: center; margin-top: 8px">正在识别已信任的设备…</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import { useAuthStore } from '@/stores/auth'
import { getDeviceId } from '@/api/http'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const mode = ref<'login' | 'register'>('login')
const loading = ref(false)
const trustChecked = ref<boolean>(localStorage.getItem('hi_device_trusted') === '1')
const deviceTrying = ref(false)
const form = reactive({ username: '', password: '', displayName: '' })

onMounted(async () => {
  // 本机若已绑定账号，自动免登录
  if (auth.token) {
    router.replace('/')
    return
  }
  if (!getDeviceId()) return
  deviceTrying.value = true
  try {
    await auth.deviceLogin()
    router.replace((route.query.redirect as string) || '/')
  } catch {
    // 未绑定设备，停留在登录页
  } finally {
    deviceTrying.value = false
  }
})

async function onSubmit() {
  loading.value = true
  try {
    if (mode.value === 'login') {
      await auth.login(form.username.trim(), form.password)
      if (trustChecked.value) {
        await auth.trustThisDevice('本机')
      }
    } else {
      await auth.register(form.username.trim(), form.displayName.trim() || form.username.trim(), form.password)
    }
    showToast('欢迎回来')
    router.replace((route.query.redirect as string) || '/')
  } catch (e) {
    showToast((e as Error).message || '登录失败')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-wrap {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 24px 16px;
  background:
    radial-gradient(1200px 600px at 10% 0%, #dff0e8 0%, transparent 55%),
    radial-gradient(900px 500px at 100% 100%, #e8f0fb 0%, transparent 50%),
    var(--bg);
}

.login-card {
  width: min(420px, 100%);
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 22px;
  box-shadow: var(--shadow);
  padding: 28px 20px 22px;
}

.login-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0 8px 18px;
}

.login-brand h1 {
  margin: 0;
  font-size: 20px;
  letter-spacing: 0.5px;
}

.login-brand p {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: var(--muted);
}

.login-tabs {
  display: flex;
  gap: 6px;
  background: #f1f5f3;
  border-radius: 12px;
  padding: 4px;
  margin-bottom: 16px;
}

.login-tabs button {
  flex: 1;
  border: none;
  background: transparent;
  padding: 8px 0;
  border-radius: 9px;
  font-size: 14px;
  color: var(--muted);
  cursor: pointer;
}

.login-tabs button.on {
  background: #fff;
  color: var(--brand-dark);
  font-weight: 650;
  box-shadow: var(--shadow-soft);
}

.trust-row {
  padding: 12px 20px 0;
  font-size: 13px;
  color: #40564c;
}

.login-hint {
  margin-top: 16px;
  text-align: center;
  font-size: 12px;
  color: var(--muted);
}
</style>
