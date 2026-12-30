<template>
  <el-dialog v-model="visible" :title="book ? '发布转卖' : '添加自购书'" width="min(94vw, 560px)"
    destroy-on-close :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy">
    <el-form label-position="top" :model="form" @submit.prevent="save">
      <template v-if="!book">
        <el-form-item label="ISBN" required>
          <el-input v-model.trim="form.isbn" data-testid="isbn" placeholder="输入 ISBN，可从学校书目带入信息" maxlength="20">
            <template #append><el-button :loading="looking" @click="lookup">匹配书目</el-button></template>
          </el-input>
        </el-form-item>
        <el-form-item label="书名" required><el-input v-model.trim="form.title" data-testid="title" maxlength="150" /></el-form-item>
        <div class="pair">
          <el-form-item label="版次"><el-input v-model.trim="form.edition" data-testid="edition" maxlength="20" placeholder="如第 3 版" /></el-form-item>
          <el-form-item label="出版社"><el-input v-model.trim="form.publisher" data-testid="publisher" maxlength="100" /></el-form-item>
        </div>
        <el-form-item label="课程"><el-input v-model.trim="form.course" data-testid="course" maxlength="150" /></el-form-item>
        <small>一册实物只登记一次。手填信息仅用于个人书架，请勿填写联系方式。</small>
      </template>
      <template v-else>
        <p>《{{ book.title }}》 {{ book.edition }} · {{ book.isbn }}</p>
        <div class="pair">
          <el-form-item label="转卖价（元）" required><el-input v-model.trim="form.price" data-testid="price" inputmode="decimal" placeholder="最多两位小数" /></el-form-item>
          <el-form-item label="成色" required>
            <el-select v-model="form.quality"><el-option v-for="item in qualities" :key="item" :value="item" /></el-select>
          </el-form-item>
        </div>
        <el-form-item label="划线与缺页情况" required>
          <el-input v-model.trim="form.notes" data-testid="notes" type="textarea" maxlength="160" show-word-limit placeholder="请如实描述笔记、缺页和破损" />
        </el-form-item>
        <el-form-item label="实拍图（选填）">
          <input type="file" accept="image/jpeg,image/png,image/webp" :disabled="compressing" @change="choosePhoto" />
          <img v-if="form.photo" :src="form.photo" alt="实拍预览" />
        </el-form-item>
        <div class="pair">
          <el-form-item label="校区" required><el-input v-model.trim="form.campus" data-testid="campus" maxlength="30" /></el-form-item>
          <el-form-item label="面交区域" required>
            <el-select v-model="form.area"><el-option v-for="item in ['图书馆','教学楼','食堂','体育馆','校门']" :key="item" :value="item" /></el-select>
          </el-form-item>
          <el-form-item label="可面交时段" required>
            <el-select v-model="form.slot"><el-option v-for="item in ['上午','中午','下午','晚上']" :key="item" :value="item" /></el-select>
          </el-form-item>
          <el-form-item label="具体约定（预约后可见）" required>
            <el-input v-model.trim="form.meeting" data-testid="meeting" maxlength="120" placeholder="如每天 15:00 东门台阶" />
          </el-form-item>
        </div>
        <small>请在公共场所面交。图片和公开信息中请勿包含学号、联系方式、宿舍等隐私。</small>
      </template>
    </el-form>
    <template #footer>
      <el-button :disabled="busy" @click="visible=false">取消</el-button>
      <el-button type="primary" :loading="busy" :disabled="compressing || looking" :data-testid="book ? 'save-listing' : 'save-copy'"
        @click="save">{{ book ? '确认发布' : '加入书架' }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import { isbnKey, market, qualities } from '@/utils/market'

const emit = defineEmits(['saved'])
const visible = ref(false)
const busy = ref(false)
const looking = ref(false)
const compressing = ref(false)
const book = ref(null)
const form = ref({})

function open(copy = null) {
  book.value = copy
  form.value = copy
    ? { copyId: copy.id, quality: '八成新', area: '图书馆', slot: '下午' }
    : {}
  visible.value = true
}
defineExpose({ open })

async function lookup() {
  const target = form.value
  const keyword = isbnKey(target.isbn)
  if (!keyword) return ElMessage.warning('请先输入 ISBN')
  looking.value = true
  try {
    const books = await request.get('/student/recycles/books', { params: { keyword } })
    if (target !== form.value || keyword !== isbnKey(target.isbn)) return
    const match = books.find(item => isbnKey(item.isbn) === keyword)
    if (!match) return ElMessage.info('暂未匹配到学校书目，可手动填写')
    const { title, edition, publisher } = match
    Object.assign(target, { title, edition, publisher })
  } catch { /* 请求拦截器提示 */ }
  finally { looking.value = false }
}

async function choosePhoto(event) {
  const input = event.target
  const file = input.files[0]
  const target = form.value
  delete target.photo
  if (!file) return
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type) || file.size > 10 * 1024 * 1024) {
    input.value = ''
    return ElMessage.warning('请选用 10 MB 以内的 JPG、PNG 或 WebP 图片')
  }
  compressing.value = true
  const url = URL.createObjectURL(file)
  try {
    const image = new Image()
    image.src = url
    await image.decode()
    const scale = Math.min(1, 960 / Math.max(image.width, image.height))
    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(image.width * scale))
    canvas.height = Math.max(1, Math.round(image.height * scale))
    canvas.getContext('2d').drawImage(image, 0, 0, canvas.width, canvas.height)
    for (const quality of [0.84, 0.66, 0.45]) {
      const photo = canvas.toDataURL('image/jpeg', quality)
      if (photo.length <= 400000) {
        target.photo = photo
        return
      }
    }
    throw new Error()
  } catch {
    input.value = ''
    ElMessage.warning('图片太大或无法读取，请更换图片')
  } finally {
    URL.revokeObjectURL(url)
    compressing.value = false
  }
}

async function save() {
  if (busy.value || looking.value || compressing.value) return
  const f = form.value
  if (book.value) {
    if (!f.campus || !f.meeting || !f.notes) return ElMessage.warning('请填写书况、校区和面交约定')
    if (!/^\d{1,6}(\.\d{1,2})?$/.test(f.price) || Number(f.price) <= 0) return ElMessage.warning('请输入有效转卖价，最多两位小数')
  } else if (!f.isbn || !f.title) return ElMessage.warning('请填写 ISBN 和书名')
  busy.value = true
  try {
    await request.post(market + (book.value ? '/listings' : '/copies'), f)
    visible.value = false
    ElMessage.success(book.value ? '已上架，可在书市查看' : '已加入个人书架')
    emit('saved')
  } catch { /* 保留表单以便修正 */ }
  finally { busy.value = false }
}
</script>

<style scoped>
.pair { display: grid; grid-template-columns: 1fr 1fr; gap: 0 14px; }
p { margin: 0 0 16px; line-height: 1.7; color: #234667; overflow-wrap: anywhere; }
small { color: #636f80; font-size: 13px; line-height: 1.6; }
input { max-width: 100%; }
img { max-width: 104px; max-height: 96px; }
@media(max-width: 480px) { .pair { grid-template-columns: 1fr; } }
</style>
