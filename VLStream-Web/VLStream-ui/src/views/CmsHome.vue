<template>
  <div class="cms-home" :class="{ 'is-guest': guest }" data-assistant-ui>
    <header v-if="guest" class="cms-header">
      <CmsBrand />
      <LocaleSwitcher />
      <button class="cms-login" type="button" @click="login">{{ tp('登录') }}</button>
    </header>
    <main class="cms-stage">
      <svg class="signal" aria-hidden="true" viewBox="0 0 1440 168" preserveAspectRatio="none" fill="none">
        <path v-for="(line, i) in signal" :key="i" :d="line" stroke="currentColor"
          stroke-linecap="round" :stroke-width="1.4 + .12 * i" :stroke-dasharray="`0.1 ${8 + .65 * i}`" />
      </svg>
      <section v-show="!assistant?.visible.value" class="cms-prompt">
        <div class="cms-pearl" aria-hidden="true">
          <AssistantPearl :state="pending ? 'thinking' : 'idle'" />
        </div>
        <h1>{{ tp('今天想查看什么？') }}</h1>
        <form class="cms-composer" @submit.prevent="send">
          <textarea ref="field" v-model="draft" :disabled="!ready" :aria-label="tp('输入业务问题')"
            maxlength="1000" rows="3" autocomplete="off" enterkeyhint="send"
            :placeholder="tp('询问设备、视频或事件，或直接描述任务…')" @keydown.enter="handleEnter" />
          <div class="cms-controls">
            <span class="assistant-label">
              <svg width="19" height="19" viewBox="0 0 20 20" fill="currentColor" aria-hidden="true">
                <path d="M10 0C12 7 13 8 20 10C13 12 12 13 10 20C8 13 7 12 0 10C7 8 8 7 10 0Z" />
              </svg>
              {{ tp('业务助手') }}
            </span>
            <button v-if="!guest" class="cms-history" type="button" :disabled="!ready"
              :aria-label="tp('展开对话')" :title="tp('展开对话')" @click="home.open">
              <el-icon><ChatDotRound /></el-icon>
            </button>
            <button type="submit" class="cms-send" :disabled="!draft.trim() || !ready || pending"
              :aria-label="sendLabel" :title="sendLabel">
              <el-icon><Top /></el-icon>
            </button>
          </div>
        </form>
        <div class="cms-suggestions">
          <button v-for="item in suggestions" :key="item.label" type="button" :disabled="!ready || pending"
            :title="tp(item.question)" @click="choose(item)">
            <el-icon :style="{ color: item.color }"><component :is="item.icon" /></el-icon>
            {{ tp(item.label) }}
          </button>
        </div>
      </section>
    </main>
  </div>
</template>

<script setup>
import { computed, inject, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Bell, ChatDotRound, Tickets, Top, VideoCamera, VideoPlay } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { translatePhrase as tp } from '@/i18n'
import { assistantKey } from '@/utils/assistantConversation.mjs'
import { guestReturnPath, takeGuestDraft } from '@/utils/cmsHome.mjs'
import CmsBrand from '@/layout/CmsBrand.vue'
import LocaleSwitcher from '@/layout/LocaleSwitcher.vue'
import AssistantPearl from '@/layout/AssistantPearl.vue'

const route = useRoute()
const router = useRouter()
const assistant = inject(assistantKey, null)
const home = assistant?.home
const guest = !home
const guestText = ref('')
const field = ref(null)
const pending = computed(() => Boolean(home?.pending.value))
const ready = computed(() => guest || home.ready.value)
const sendLabel = computed(() => tp(guest ? '登录后发送' : '发送问题'))
const draft = computed({
  get: () => guest ? guestText.value : home.draft.value,
  set: text => {
    if (guest) guestText.value = text
    else home.edit(text)
  }
})

const starters = [
  { path: '/video-square', icon: VideoCamera, color: '#2478f4', label: '查看设备', question: '现在有多少台设备在线？' },
  { path: '/video-square', icon: VideoPlay, color: '#079669', label: '打开视频', question: '打开视频广场' },
  { path: '/event-management', icon: Bell, color: '#e67c15', label: '查询事件', question: '今天有多少条事件？' },
  { path: '/active-safety/work-orders/my', icon: Tickets, color: '#8552e4', label: '我的工单', question: '打开我的工单' }
]
const suggestions = computed(() => starters.filter(item => guest || home.canSee(item.path)))
const signal = Array.from({ length: 17 }, (_, i) =>
  `M-20 ${36 + 9 * i} C130 ${-38 + 15 * i} 210 ${162 - 5 * i} 340 ${104 + 3 * i} S565 193 720 182 S940 ${82 + 10 * i} 1100 ${102 + 4 * i} S1320 ${-20 + 14 * i} 1460 ${30 + 9 * i}`)

function choose(item) {
  draft.value = tp(item.question)
  field.value?.focus()
}
function login() {
  let redirect = '/ai'
  try {
    redirect = guestReturnPath(guestText.value, sessionStorage)
  } catch {
    if (guestText.value.trim()) return ElMessage.warning(tp('请启用浏览器会话存储以保留草稿，或清空输入后登录。'))
  }
  router.push({ path: '/login', query: { redirect } })
}
function handleEnter(event) {
  if (event.shiftKey || event.isComposing || event.keyCode === 229) return
  event.preventDefault()
  send()
}
function send() {
  if (!ready.value || !draft.value.trim() || pending.value) return
  if (guest) login()
  else home.submit()
}
if (!guest) {
  watch(ready, isReady => {
    if (!isReady || !route.meta.cmsHome) return
    const text = takeGuestDraft(route.query.resume, sessionStorage)
    if (text) {
      home.edit(text)
      nextTick(() => field.value?.focus())
    }
    if (route.query.resume) {
      const { resume, ...query } = route.query
      router.replace({ path: route.path, query, hash: route.hash })
    }
  }, { immediate: true })
}
</script>

<style scoped>
.cms-home {
  --ink: #172138;
  --surface: #fff;
  --edge: #d7deec;
  --accent: #1467f6;
  --muted: #68758a;
  background: var(--surface);
  color: var(--ink);
  height: 100%;
  min-height: 440px;
  display: flex;
  flex-direction: column;
  overflow: auto;
}
.cms-home.is-guest { height: 100dvh; }
.cms-header {
  display: flex;
  align-items: center;
  gap: 22px;
  padding: 0 clamp(24px, 3vw, 58px);
  min-height: 68px;
  flex-wrap: wrap;
}
.cms-header .cms-brand { margin-inline-end: auto; }
.cms-home button {
  font: inherit;
  cursor: pointer;
  border: none;
  transition: background-color .16s ease, border-color .16s ease, box-shadow .16s ease;
}
.cms-home button:focus-visible { outline: 3px solid #6ba5fc; outline-offset: 3px; }
.cms-home button:disabled { cursor: default; }
.cms-home .cms-login {
  font-size: 15px;
  font-weight: 500;
  color: white;
  background: var(--accent);
  padding: 9px 22px;
  border-radius: 9px;
}
.cms-stage {
  flex: 1;
  position: relative;
  display: grid;
  place-items: center;
  padding: 30px 24px clamp(80px, 15vh, 165px);
  isolation: isolate;
}
.signal {
  position: absolute;
  inset: auto 0 0;
  width: 100%;
  height: min(18vh, 195px);
  z-index: -1;
  pointer-events: none;
  color: #52a6ff;
  opacity: .75;
  mask-image: linear-gradient(to right, #000, transparent 44%, transparent 56%, #000);
}
.cms-prompt {
  width: min(100%, clamp(740px, 66vw, 1070px));
  min-width: 0;
  text-align: center;
}
.cms-pearl {
  position: relative;
  display: inline-flex;
  margin-bottom: clamp(22px, 3.5vh, 38px);
}
.cms-pearl::before {
  content: '';
  position: absolute;
  inset: 96% 0 -12%;
  background: linear-gradient(90deg,#bab3ff,#63bdff);
  filter: blur(8px);
  border-radius: 50%;
  opacity: .68;
}
.cms-pearl .vls-assistant-pearl {
  --pearl-size: clamp(80px, 14.2vh, 136px);
  background: linear-gradient(145deg,#e5fdff 10%,#a8caff 35%,#81f5ff 50%,#7d95ff 61%,#f2bdff 76%,#ceffff 84%);
  box-shadow: inset 0 0 0 2px #b4ceff, inset 0 0 9px 4px white, inset 0 -9px 18px #c0faff;
}
.cms-pearl :deep(.vls-pearl-sheen) {
  background: radial-gradient(ellipse 20% 7% at 42% 9%, #fff 30%, #ffffffb5 73%, transparent),
    radial-gradient(circle at 53% 35%, transparent 51%, #ffffff72 64%, #dceffe 70%);
  transform: rotate(-29deg);
}
.cms-prompt h1 {
  margin: 0 0 clamp(27px, 4.7vh, 48px);
  font-weight: 650;
  font-size: clamp(32px, 3.3vw, 52px);
  line-height: 1.26;
  letter-spacing: -.025em;
  color: var(--ink);
}
.cms-composer {
  display: flex;
  flex-direction: column;
  padding: 22px 23px 17px;
  gap: 12px;
  background: var(--surface);
  border-radius: 25px;
  border: 1px solid #b2d3ff;
  box-shadow: 0 8px 22px rgb(58 131 213 / 12%), 0 2px 6px rgb(58 131 213 / 4%);
}
.cms-composer:focus-within {
  border-color: #5797fb;
  box-shadow: 0 10px 28px rgb(58 131 213 / 16%), 0 0 0 3px rgb(58 131 213 / 7%);
}
.cms-composer textarea {
  width: 100%;
  min-height: clamp(76px, 9vh, 92px);
  background: transparent;
  color: var(--ink);
  font: inherit;
  font-size: clamp(16px, 1.2vw, 19px);
  line-height: 1.5;
  padding: 0 2px;
  border: 0;
  outline: none;
  resize: none;
}
.cms-composer textarea::placeholder { color: var(--muted); }
.cms-controls, .assistant-label, .cms-suggestions, .cms-suggestions button {
  display: flex;
  align-items: center;
  gap: 9px;
}
.assistant-label { font-size: 15px; color: var(--accent); margin-inline-end: auto; }
.cms-controls button { border-radius: 50%; width: 39px; height: 39px; display: grid; place-items: center; font-size: 21px; }
.cms-history { background: transparent; color: var(--muted); }
.cms-history:hover { background: #2478f414; color: var(--accent); }
.cms-send { background: var(--accent); color: white; }
.cms-send:disabled { opacity: .78; }
.cms-login:hover, .cms-send:enabled:hover { background: #0053dc; }
.cms-suggestions { justify-content: center; gap: 12px; flex-wrap: wrap; margin-top: clamp(24px, 3.8vh, 42px); }
.cms-suggestions button {
  border: 1px solid var(--edge);
  border-radius: 40px;
  background: var(--surface);
  padding: 11px clamp(19px, 1.75vw, 28px);
  font-size: clamp(15px, 1.05vw, 17px);
  line-height: 21px;
  color: var(--ink);
}
.cms-suggestions .el-icon { font-size: 20px; }
.cms-suggestions button:enabled:hover { border-color: #82b2ff; box-shadow: 0 3px 10px #3272b518; color: var(--accent); }
:global(html.dark .cms-home) {
  --ink: #f0f5ff;
  --surface: #171b25;
  --edge: #425372;
  --accent: #467fea;
  --muted: #abb9ce;
}
@media (max-width: 700px) {
  .cms-header { padding: 0 16px; gap: 8px; }
  .cms-header .cms-brand { font-size: 17px; gap: 4px; }
  .cms-home .cms-login { padding: 7px 14px; }
  .cms-stage { padding: 24px 16px 64px; }
  .cms-prompt h1 { font-size: 28px; }
  .cms-composer { padding: 16px; }
  .cms-suggestions { gap: 8px; }
  .cms-suggestions button { padding: 8px 14px; font-size: 14px; }
}
</style>
