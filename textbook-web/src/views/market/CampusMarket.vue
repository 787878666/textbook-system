<template>
  <main class="market">
    <div class="intro">
      <div>
        <h2>校园二手书市</h2>
        <p>校内面交，预约保留 24 小时。请当面核对教材并结算，学校不代收款。</p>
      </div>
      <el-button type="primary" data-testid="add-copy" @click="forms.open()">添加自购书</el-button>
    </div>
    <nav>
      <button v-for="(label,key) in tabs" :key="key" :class="{active: tab === key}" :disabled="busy" @click="go(key)">{{ label }}</button>
      <el-button v-if="tab !== 'reports'" text type="primary" :disabled="busy || loading" @click="load">刷新</el-button>
    </nav>

    <Reports v-if="tab === 'reports'" />
    <section v-else v-loading="loading" class="content">
      <template v-if="tab === 'browse'">
        <el-alert v-if="route.query.isbn" type="info" :closable="false" show-icon
          :title="'课程推荐 ' + route.query.isbn + ' ' + (route.query.edition || '') + '。请核对版次，预约不会退出学校征订。'" />
        <div class="filters">
          <el-input v-model="query.q" class="keyword" placeholder="搜索书名 / ISBN" clearable />
          <el-input v-model="query.course" placeholder="课程" clearable />
          <el-input v-model="query.edition" placeholder="版次" clearable />
          <el-input v-model="query.campus" placeholder="校区" clearable />
          <el-select v-model="query.quality" placeholder="全部成色" clearable>
            <el-option v-for="item in qualities" :key="item" :value="item" />
          </el-select>
          <el-input v-model="query.min" type="number" min="0" placeholder="最低价" />
          <el-input v-model="query.max" type="number" min="0" placeholder="最高价" />
          <el-button @click="query={}">清空筛选</el-button>
        </div>
      </template>
      <div v-if="tab === 'shelf'" class="row">
        <p>已领教材和自购书按册登记。未领订单请在“我的教材”查看进度。</p>
        <el-select v-model="term" clearable placeholder="全部学期" style="width: 180px">
          <el-option v-for="s in semesters" :key="s" :value="s" />
        </el-select>
      </div>
      <div v-if="tab === 'trades'" class="row">
        <el-radio-group v-model="side">
          <el-radio-button value="all">全部交易</el-radio-button>
          <el-radio-button value="buy">我的买入</el-radio-button>
          <el-radio-button value="sell">我的卖出</el-radio-button>
        </el-radio-group>
        <p>双方核对交易编号后再交书，交付后只能确认收到或申诉。</p>
      </div>
      <el-alert v-if="failed" title="加载失败，请刷新重试" type="error" show-icon :closable="false" />
      <el-empty v-else-if="!loading && !shown.length" :description="empty[tab]">
        <el-button v-if="tab==='browse'" type="primary" plain @click="go('shelf')">去书架，发布转卖</el-button>
      </el-empty>
      <div class="cards">
        <article v-for="item in shown" :key="item.id">
          <div class="summary">
            <div class="cover" :class="'tone'+item.id%4" aria-hidden="true">{{ item.title?.slice(0,2) }}</div>
            <div>
              <h3>{{ item.title }}</h3>
              <p>{{ [item.edition || '版次未填',item.publisher,item.course].filter(Boolean).join(' · ') }}</p>
              <p>ISBN {{ item.isbn }}</p>
            </div>
          </div>
          <template v-if="tab === 'browse'">
            <div class="row">
              <b>{{ formatYuan(item.price) }}</b>
              <el-tag v-if="versionWarning(item,route.query)" type="warning">与推荐版本不同</el-tag>
              <el-tag type="success">{{ item.quality }}</el-tag>
            </div>
            <p>{{ item.notes }}</p>
            <p>{{ item.campus }} · {{ item.area }} · {{ item.slot }}</p>
            <footer>
              <span>{{ item.mine ? '我发布的' : item.aliasName }}</span>
              <el-button type="primary" plain data-testid="detail" :disabled="busy" @click="show(item.id)">
                {{ item.hasPhoto ? '查看实拍与详情' : '查看详情' }}
              </el-button>
            </footer>
          </template>
          <template v-else-if="tab === 'shelf'">
            <div class="row">
              <span>{{ item.semester }} {{ sources[item.source] }} · 实物 #{{ item.id }}</span>
              <el-tag :type="item.frozen ? 'warning' : 'info'">{{ item.frozen ? '处理中' : statusText[item.status] }}</el-tag>
            </div>
            <p v-if="!item.textbookId">学校暂无对应书目，仅可转卖。</p>
            <footer>
              <template v-if="!item.frozen && item.status === 'AVAILABLE'">
                <el-button v-if="item.textbookId" :disabled="busy" @click="recycle(item)">申请回收 {{ formatYuan(item.recyclePrice) }}</el-button>
                <el-button data-testid="publish" type="primary" :disabled="busy" @click="forms.open(item)">发布转卖</el-button>
              </template>
              <el-button v-else-if="item.frozen" @click="go('reports')">查看处理进度</el-button>
              <el-button v-else-if="item.recycleOrderId" @click="router.push('/student/recycles')">查看回收记录</el-button>
              <template v-else-if="item.status === 'OPEN'">
                <el-button :disabled="busy" @click="show(item.listingId)">查看详情</el-button>
                <el-button type="danger" plain :disabled="busy" @click="remove(item.listingId)">下架</el-button>
              </template>
              <el-button v-else @click="go('trades')">查看交易</el-button>
            </footer>
          </template>
          <template v-else>
            <div class="row">
              <strong>{{ item.selling ? '卖出' : '买入' }} · 交易 #{{ item.id }}</strong>
              <el-tag>{{ item.frozen ? '申诉处理中' : statusText[item.status] }}</el-tag>
            </div>
            <b>{{ formatYuan(item.price) }}</b>
            <p v-if="item.status==='SOLD'">成交于 {{ formatDateTime(item.completedAt) }}</p>
            <p v-if="item.status==='RESERVED' && !item.frozen">保留至 {{ formatDateTime(item.expiresAt) }}</p>
            <p v-if="item.meeting">{{ item.campus }} · {{ item.area }} · {{ item.slot }}<br />{{ item.meeting }}</p>
            <footer>
              <el-button v-if="item.frozen" @click="go('reports')">查看处理进度</el-button>
              <el-button v-for="key in tradeActions(item)" :key="key" :data-testid="key" :disabled="busy"
                :type="['deliver','receive'].includes(key) ? 'primary' : 'default'" @click="act(item,key)">{{ actions[key] }}</el-button>
            </footer>
          </template>
        </article>
      </div>
    </section>
    <BookForms ref="forms" @saved="saved" />
    <el-dialog v-model="visible" title="教材详情" width="min(94vw, 520px)">
      <div v-if="detail" class="detail">
        <h3>{{ detail.title }} · {{ detail.edition || '版次未填' }}</h3>
        <p>ISBN {{ detail.isbn }} · {{ detail.publisher }} {{ detail.course }}</p>
        <el-alert v-if="versionWarning(detail,route.query)" title="与推荐版本不同，请先向教师核实" type="warning" :closable="false" />
        <img v-if="detail.photo" :src="detail.photo" alt="卖家实拍" />
        <b>{{ formatYuan(detail.price) }}</b>
        <p>{{ detail.quality }} · {{ detail.notes }}</p>
        <p>{{ detail.aliasName }} · {{ detail.campus }} · {{ detail.area }} · {{ detail.slot }}</p>
        <p>预约后可在“我的买卖”查看具体约定，面交前可取消。</p>
      </div>
      <template #footer>
        <el-button v-if="detail?.mine" type="danger" plain :disabled="busy" @click="remove(detail.id)">下架</el-button>
        <template v-else-if="detail">
          <el-button data-testid="report" :disabled="busy" @click="report('/listings/'+detail.id+'/report','举报商品')">举报</el-button>
          <el-button data-testid="reserve" type="primary" :disabled="busy" @click="reserve(detail)">预约面交</el-button>
        </template>
      </template>
    </el-dialog>
  </main>
</template>

<script setup>
import { ref, computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import { formatYuan } from '@/utils/decimal'
import { formatDateTime } from '@/utils/phase2'
import { actions, filterBooks, market, qualities, statusText, tradeActions, versionWarning } from '@/utils/market'
import BookForms from './BookForms.vue'
import Reports from './Reports.vue'

const tabs = { browse: '逛书市', shelf: '个人书架', trades: '我的买卖', reports: '举报与申诉' }
const empty = { browse: '暂无符合条件的在售教材', shelf: '暂无教材，可添加自购书', trades: '暂无交易记录' }
const sources = { MANUAL: '自购', ORDER: '已领', SUPPLEMENT: '补订已领' }
const route = useRoute()
const router = useRouter()
const tab = computed(() => Object.hasOwn(tabs,route.query.tab) ? route.query.tab : 'browse')
const forms = ref(null)
const visible = ref(false)
const detail = ref(null)
const rows = ref([])
const busy = ref(false)
const loading = ref(false)
const failed = ref(false)
const side = ref('all')
const term = ref('')
const query = ref({})
const semesters = computed(() => [...new Set(rows.value.map(item => item.semester || '自购'))])
const shown = computed(() => {
  if (tab.value === 'browse') return filterBooks(rows.value, query.value)
  if (tab.value === 'shelf' && term.value) return rows.value.filter(i => (i.semester || '自购') === term.value)
  if (tab.value === 'trades' && side.value !== 'all') return rows.value.filter(i => Boolean(i.selling) === (side.value === 'sell'))
  return rows.value
})

let sequence = 0
async function load() {
  const current = ++sequence
  rows.value = []
  failed.value = false
  if (tab.value === 'reports') return
  loading.value = true
  try {
    const data = tab.value === 'shelf' ? await request.post(market + '/shelf')
      : await request.get(market + (tab.value === 'browse' ? '/listings' : '/trades'))
    if (sequence === current) rows.value = data
  } catch {
    if (sequence === current) failed.value = true
  } finally {
    if (sequence === current) loading.value = false
  }
}

watch(() => route.fullPath, () => {
  visible.value = false
  query.value = { q: route.query.isbn || '' }
  term.value = ''
  side.value = 'all'
  load()
}, { immediate: true })

function go(next) {
  if (tab.value === next) return load()
  return router.push({ name: 'CampusMarket', query: next === 'browse' ? {} : { tab: next } })
}

function saved() {
  term.value = ''
  go('shelf')
}

async function show(id) {
  const current = sequence
  busy.value = true
  try {
    const data = await request.get(market + '/listings/' + id)
    if (sequence !== current) return
    detail.value = data
    visible.value = true
  } catch { await load() }
  finally { busy.value = false }
}

async function submit(path, label, message, next, reason = false) {
  if (busy.value) return
  busy.value = true
  const current = sequence
  const options = { confirmButtonText: '确定', cancelButtonText: '取消' }
  try {
    let body
    if (reason) {
      const { value } = await ElMessageBox.prompt(message, label, {
        ...options, inputType: 'textarea', inputValidator: v => (v?.trim() && v.trim().length <= 200) || '请填写 1 至 200 字'
      })
      body = { reason: value.trim() }
    } else {
      await ElMessageBox.confirm(message, label, options)
    }
    await request.post(market + path, body)
    ElMessage.success(label + '成功')
    if (current === sequence) {
      visible.value = false
      await go(next || tab.value)
    }
  } catch (error) {
    if (error !== 'cancel' && error !== 'close' && current === sequence) {
      visible.value = false
      await load()
    }
  } finally { busy.value = false }
}

function reserve(book) {
  return submit('/listings/' + book.id + '/reserve', '预约面交',
    '以 ' + formatYuan(book.price) + ' 预约《' + book.title + '》？请在 24 小时内面交，线下结算。', 'trades')
}
function remove(id) {
  return submit('/listings/' + id + '/remove', '下架', '下架后可重新发布或申请校方回收。')
}
function recycle(book) {
  return submit('/copies/' + book.id + '/recycle', '申请回收',
    '《' + book.title + '》预计回收价 ' + formatYuan(book.recyclePrice) + '，以教务验收结果为准。待验收期间不能转卖。')
}
function report(path,label) {
  return submit(path, label, '请说明具体原因，提交后将暂停相关交易，等待教务处理。', 'reports', true)
}
function act(item,key) {
  const path = '/trades/' + item.id + '/' + key
  if (key === 'dispute') return report(path,actions[key])
  const prompts = {
    deliver: '请确认已当面交书并结清款项。确认后无法取消。',
    receive: '请确认已核对实物、收到教材并结清款项。确认后交易完成。',
    cancel: '取消后该书将重新开放预约。'
  }
  return submit(path, actions[key], '交易 #' + item.id + ' · ' + formatYuan(item.price) + '。' + prompts[key])
}
</script>

<style scoped>
.market { color: #253d55; max-width: 1450px; margin: auto; }
.intro, .row, footer, nav, .summary { display: flex; align-items: center; gap: 10px; }
.intro, .row, footer { justify-content: space-between; flex-wrap: wrap; }
.intro { background: linear-gradient(110deg,#e3f0fd,#eef8f6); border:1px solid #d9e7f4; padding:24px; border-radius:14px; }
h2,h3,p { margin:0; line-height:1.55; }
h2 { font-size:23px; margin-bottom:5px; letter-spacing:1px; }
h3 { font-size:17px; }
p,span { font-size:13px; color:#596c81; }
nav { margin:10px 0 16px; border-bottom:1px solid #dbe3ea; overflow-x:auto; }
nav button { flex-shrink:0; }
nav button:not(.el-button) { color:#596c81; padding:14px 8px; background:none; border:none; border-bottom:3px solid transparent; font: inherit; font-size:15px; cursor:pointer; }
nav button.active, nav button:hover { color:#1669be; border-color:#2986e1; }
nav .el-button { margin-left:auto; }
.content { min-height:180px; }
.filters { display:grid; grid-template-columns:repeat(auto-fit,minmax(114px,1fr)); gap:10px; margin-top:14px; }
.keyword { grid-column:span 2; }
.cards { display:grid; grid-template-columns:repeat(auto-fill,minmax(min(100%,310px),1fr)); gap:16px; margin-top:16px; }
article, .detail { display:flex; flex-direction:column; gap:12px; overflow-wrap:anywhere; }
article { padding:20px; border-radius:12px; border:1px solid #e1e7ef; background:white; }
.cover { display:grid; place-content:center; border-radius:4px 8px 8px 4px; color:white; font:600 20px serif; letter-spacing:4px; writing-mode:vertical-rl; flex:none; width:62px; height:82px; box-shadow: inset 6px 0 #0001, inset 7px 0 #fff4; }
.tone0 { background:#3267a2; }
.tone1 { background:#197568; }
.tone2 { background:#786096; }
.tone3 { background:#9c603d; }
b { font-size:21px; color:#b74718; }
footer { margin-top:auto; padding-top:12px; border-top:1px solid #edf1f5; gap:6px; }
footer .el-button { margin-left:0; }
img { max-width:100%; align-self:center; max-height:360px; }
@media(max-width:520px) {
  .intro,article { padding:14px; }
  .filters { grid-template-columns:1fr 1fr; }
  nav { gap:4px; }
}
</style>
