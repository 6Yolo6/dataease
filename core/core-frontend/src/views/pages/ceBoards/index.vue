<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router_2'
import { ElMessage, ElMessageBox } from 'element-plus-secondary'
import { Search, Plus, Refresh, Monitor, DataBoard } from '@element-plus/icons-vue'
import { getResources, resourceNames, type Resource } from '@/api/ce'
import { deleteLogic } from '@/api/visualization/dataVisualization'

const route = useRoute()
const manage = computed(() => route.path === '/pages/index')
const keyword = ref('')
const loading = ref(false)
const boards = ref<Resource[]>([])
const filtered = computed(() =>
  boards.value.filter(board =>
    board.name.toLowerCase().includes(keyword.value.trim().toLowerCase())
  )
)
let revision = 0
const refresh = async () => {
  const current = ++revision
  loading.value = true
  try {
    const resources = await getResources(!manage.value)
    if (current === revision) boards.value = resources.filter(item => item.type !== 'dataset')
  } finally {
    if (current === revision) loading.value = false
  }
}
watch(
  manage,
  () => {
    keyword.value = ''
    boards.value = []
    refresh()
  },
  { immediate: true }
)

const preview = (board: Resource) =>
  '#/preview?dvId=' + board.id + '&dvType=' + board.type + '&ignoreParams=true'
const editor = (board: Resource) =>
  (board.type === 'dataV' ? '#/dvCanvas?dvId=' : '#/dashboard?resourceId=') + board.id
const remove = async (board: Resource) => {
  const confirmed = await ElMessageBox.confirm('将“' + board.name + '”移入回收站？', '删除页面', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消'
  }).catch(() => false)
  if (!confirmed) return
  await deleteLogic({ id: board.id, busiFlag: board.type })
  ElMessage.success('已移入回收站')
  await refresh()
}
</script>

<template>
  <main class="boards">
    <header>
      <h1>{{ manage ? '页面管理' : '我的看板' }}</h1>
      <el-input
        v-model="keyword"
        :prefix-icon="Search"
        placeholder="搜索名称"
        clearable
        aria-label="搜索名称"
      />
      <el-button :icon="Refresh" aria-label="刷新" @click="refresh" />
      <template v-if="manage">
        <a href="#/dashboard?opt=create" target="_blank" rel="noopener"
          ><el-button :icon="Plus">新建仪表板</el-button></a
        >
        <a href="#/dvCanvas?opt=create" target="_blank" rel="noopener"
          ><el-button type="primary" :icon="Plus">新建大屏</el-button></a
        >
      </template>
    </header>
    <section v-loading="loading">
      <el-empty
        v-if="!loading && !filtered.length"
        :description="
          keyword ? '未找到匹配的看板' : manage ? '暂无可管理的页面' : '暂无可查看的已发布看板'
        "
      />
      <ul v-else>
        <li v-for="board of filtered" :key="board.id">
          <el-icon :size="22"
            ><Monitor v-if="board.type === 'dataV'" /><DataBoard v-else
          /></el-icon>
          <div class="name">
            <a
              v-if="board.status && board.actions.includes('VIEW')"
              :href="preview(board)"
              target="_blank"
              rel="noopener"
              >{{ board.name }}</a
            >
            <strong v-else>{{ board.name }}</strong>
            <small
              >{{ resourceNames[board.type]
              }}<template v-if="manage">
                · {{ ['草稿', '已发布', '已发布，有未发布的修改'][board.status] }}</template
              ></small
            >
          </div>
          <template v-if="manage">
            <a
              v-if="board.actions.includes('EDIT')"
              :href="editor(board)"
              target="_blank"
              rel="noopener"
              >编辑</a
            >
            <el-button
              v-if="board.actions.includes('DELETE')"
              text
              type="danger"
              @click="remove(board)"
              >删除</el-button
            >
          </template>
          <a
            v-if="board.status && board.actions.includes('VIEW')"
            :href="preview(board)"
            target="_blank"
            rel="noopener"
            >打开看板</a
          >
        </li>
      </ul>
    </section>
  </main>
</template>

<style lang="less" scoped>
.boards {
  height: 100%;
  overflow: auto;
  background: #f5f6f8;
  padding: 34px max(4vw, 32px);
  color: #1f2329;
}
header,
li {
  display: flex;
  align-items: center;
  gap: 14px;
}
h1 {
  margin: 0 auto 0 0;
  font-size: 22px;
  font-weight: 600;
}
header :deep(.ed-input) {
  width: 256px;
}
section {
  background: white;
  border: 1px solid #e7e9ed;
  margin-top: 24px;
  border-radius: 8px;
  min-height: 220px;
}
ul {
  margin: 0;
  padding: 0 24px;
  list-style: none;
}
li {
  padding: 20px 0;
  color: #3370ff;
}
li + li {
  border-top: 1px solid #eff0f1;
}
.name {
  flex: 1;
  overflow-wrap: anywhere;
  color: #1f2329;
  font-weight: 500;
  font-size: 16px;
}
a {
  text-decoration: none;
  color: inherit;
}
a:hover {
  color: #245bdb;
  text-decoration: underline;
}
small {
  display: block;
  color: #646a73;
  margin-top: 6px;
  font-weight: normal;
  font-size: 13px;
}
</style>
