<script lang="ts" setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus-secondary'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import { useUserStoreWithOut } from '@/store/modules/user'
import {
  actionNames,
  roleNames,
  resourceNames,
  getAccounts,
  getGrants,
  getResources,
  getAudit,
  saveAccount,
  saveGrant,
  type Account,
  type Grant,
  type Resource,
  type Audit,
  type Action
} from '@/api/ce'

const user = useUserStoreWithOut()
const tab = ref('accounts')
const search = ref('')
const accounts = ref<Account[]>([])
const resources = ref<Resource[]>([])
const grants = ref<Grant[]>([])
const audit = ref<Audit[]>([])
const loading = ref(false)
const saving = ref(false)
const target = ref('ROLE:VIEWER')
const initial = (): Account => ({ account: '', name: '', role: 'VIEWER', enabled: true })
const form = ref<Account>(initial())
const password = ref('')
const visible = ref(false)
const ordinary = computed(() => accounts.value.filter(item => item.role !== 'ADMIN'))
const subject = computed(() => {
  const [kind, id] = target.value.split(':')
  return {
    subjectType: kind as Grant['subjectType'],
    subjectId: id,
    role: kind === 'USER' ? ordinary.value.find(item => item.id === id)?.role : id
  }
})
const match = (text: string) => text.toLowerCase().includes(search.value.trim().toLowerCase())
const users = computed(() => accounts.value.filter(item => match(item.name + ' ' + item.account)))
const available = computed(() =>
  resources.value.filter(
    item => (subject.value.role === 'DEVELOPER' || item.type !== 'dataset') && match(item.name)
  )
)
const rights = ref<Record<string, Action[]>>({})
const actionsFor = (resource: Resource): Action[] => {
  if (resource.type === 'dataset') return ['VIEW']
  if (subject.value.role === 'VIEWER') return ['VIEW', 'EXPORT']
  return ['VIEW', 'EDIT', 'PUBLISH', 'DELETE', 'EXPORT']
}
const assigned = (kind: Grant['subjectType'], id: string) => {
  const entries = grants.value.filter(item => item.subjectType === kind && item.subjectId === id)
  return new Map(entries.map(item => [item.resourceId, item.actions]))
}
const inherited = computed(() => assigned('ROLE', subject.value.role))
const saved = computed(() => assigned(subject.value.subjectType, subject.value.subjectId))
const changed = (id: string) => {
  const previous = saved.value.get(id) || []
  const next = rights.value[id] || []
  return previous.length !== next.length || previous.some(value => !next.includes(value))
}
watch(
  [saved, resources, subject],
  () => {
    const next = {}
    for (const resource of resources.value) {
      const allowed = actionsFor(resource)
      next[resource.id] = (saved.value.get(resource.id) || []).filter(action =>
        allowed.includes(action)
      )
    }
    rights.value = next
  },
  { immediate: true }
)

let revision = 0
const refresh = async () => {
  const current = ++revision
  loading.value = true
  try {
    if (tab.value === 'audit') {
      const records = await getAudit()
      if (current === revision) audit.value = records
    } else if (tab.value === 'permissions') {
      const data = await Promise.all([getAccounts(), getResources(), getGrants()])
      if (current !== revision) return
      accounts.value = data[0]
      resources.value = data[1]
      grants.value = data[2]
      if (!subject.value.role) target.value = 'ROLE:VIEWER'
    } else {
      const data = await getAccounts()
      if (current === revision) accounts.value = data
    }
  } finally {
    if (current === revision) loading.value = false
  }
}
onMounted(refresh)
watch(tab, () => {
  search.value = ''
  refresh()
})
const edit = (account?: Account) => {
  form.value = account ? { ...account } : initial()
  password.value = ''
  visible.value = true
}
const submit = async () => {
  if (saving.value) return
  const data = { ...form.value, account: form.value.account.trim(), name: form.value.name.trim() }
  if (!/^[a-zA-Z0-9_.-]{1,64}$/.test(data.account) || !data.name) {
    ElMessage.warning('请填写姓名，账号仅支持字母、数字、下划线、点和短横线')
    return
  }
  if ((!data.id || password.value) && (password.value.length < 8 || !password.value.trim())) {
    ElMessage.warning('密码须为 8 至 72 个字符')
    return
  }
  saving.value = true
  try {
    await saveAccount(data, password.value)
    visible.value = false
    ElMessage.success('账号已保存')
    await refresh()
  } finally {
    saving.value = false
  }
}
const revoke = (resource: Resource) => {
  rights.value[resource.id] = []
  return apply(resource)
}
const apply = async (resource: Resource) => {
  if (saving.value) return
  const { subjectType, subjectId } = subject.value
  const grant: Grant = {
    subjectType,
    subjectId,
    resourceType: resource.type === 'dataset' ? 'DATASET' : 'PAGE',
    resourceId: resource.id,
    actions: [...rights.value[resource.id]]
  }
  saving.value = true
  try {
    await saveGrant(grant)
    const remaining = grants.value.filter(
      item =>
        item.subjectType !== subjectType ||
        item.subjectId !== subjectId ||
        item.resourceId !== grant.resourceId
    )
    const pending = rights.value
    grants.value = grant.actions.length ? [...remaining, grant] : remaining
    // Saving one row must preserve pending changes to other resources.
    await nextTick()
    rights.value = pending
    ElMessage.success(grant.actions.length ? '授权已保存' : '直接授权已撤销')
  } finally {
    saving.value = false
  }
}
const events = {
  CREATE_USER: '创建账号',
  UPDATE_USER: '更新账号',
  RESET_PASSWORD: '重置密码',
  GRANT: '授权',
  REVOKE: '撤权',
  PUBLISH: '发布',
  UNPUBLISH: '下线',
  EXPORT: '导出',
  DELETE: '删除'
}
</script>

<template>
  <main class="access">
    <header>
      <h1>用户和授权</h1>
      <el-button aria-label="刷新" :icon="Refresh" :disabled="saving" @click="refresh" />
    </header>
    <section v-loading="loading">
      <el-tabs v-model="tab">
        <el-tab-pane label="用户管理" name="accounts" />
        <el-tab-pane label="资源授权" name="permissions" />
        <el-tab-pane label="操作记录" name="audit" />
      </el-tabs>
      <div class="tools" v-if="tab !== 'audit'">
        <el-select
          v-if="tab === 'permissions'"
          v-model="target"
          filterable
          aria-label="授权对象"
          :disabled="saving"
        >
          <el-option-group label="角色">
            <el-option label="角色 · 访问者" value="ROLE:VIEWER" />
            <el-option label="角色 · 开发者" value="ROLE:DEVELOPER" />
          </el-option-group>
          <el-option-group label="用户">
            <el-option
              v-for="item in ordinary"
              :key="item.id"
              :label="item.name + ' · ' + item.account"
              :value="'USER:' + item.id"
            />
          </el-option-group>
        </el-select>
        <el-input
          v-model="search"
          clearable
          :prefix-icon="Search"
          :placeholder="tab === 'accounts' ? '搜索账号或姓名' : '搜索资源名称'"
        />
        <el-button v-if="tab === 'accounts'" type="primary" :icon="Plus" @click="edit()"
          >新建用户</el-button
        >
      </div>
      <el-table v-if="tab === 'accounts'" :data="users" row-key="id" empty-text="未找到用户">
        <el-table-column prop="account" label="账号" />
        <el-table-column prop="name" label="姓名" />
        <el-table-column label="角色"
          ><template #default="{ row }">{{ roleNames[row.role] }}</template></el-table-column
        >
        <el-table-column label="状态"
          ><template #default="{ row }"
            ><el-tag :type="row.enabled ? 'success' : 'info'">{{
              row.enabled ? '启用' : '停用'
            }}</el-tag></template
          ></el-table-column
        >
        <el-table-column label="操作" width="175"
          ><template #default="{ row }">
            <span v-if="row.id === '1'">内置管理员</span>
            <span v-else-if="row.id === user.uid">当前账号</span>
            <el-button v-else link type="primary" @click="edit(row)">编辑 / 重置密码</el-button>
          </template></el-table-column
        >
      </el-table>
      <template v-else-if="tab === 'permissions'">
        <p v-if="subject.subjectType === 'USER'">
          用户权限与角色权限合并生效。撤销直接授权后，角色授予的权限仍然有效。
        </p>
        <el-table :data="available" row-key="id" empty-text="未找到资源">
          <el-table-column label="资源" min-width="220"
            ><template #default="{ row }">
              {{ row.name }}<small>{{ resourceNames[row.type] }} · {{ row.id }}</small>
            </template></el-table-column
          >
          <el-table-column label="直接授权" min-width="420"
            ><template #default="{ row }">
              <el-checkbox-group v-if="rights[row.id]" v-model="rights[row.id]" :disabled="saving">
                <el-checkbox
                  v-for="action in actionsFor(row)"
                  :key="action"
                  :label="action"
                  :value="action"
                  >{{ row.type === 'dataset' ? '使用数据集' : actionNames[action] }}</el-checkbox
                >
              </el-checkbox-group>
              <small v-if="subject.subjectType === 'USER' && inherited.has(row.id)"
                >来自角色 ·
                {{
                  inherited
                    .get(row.id)
                    .map(action => actionNames[action])
                    .join('、')
                }}</small
              >
            </template></el-table-column
          >
          <el-table-column label="操作" width="150"
            ><template #default="{ row }">
              <el-button
                link
                type="primary"
                :disabled="saving || !changed(row.id)"
                @click="apply(row)"
                >保存</el-button
              >
              <el-button
                link
                type="danger"
                :disabled="saving || !saved.has(row.id)"
                @click="revoke(row)"
                >撤销</el-button
              >
            </template></el-table-column
          >
        </el-table>
      </template>
      <el-table v-else :data="audit" row-key="id" empty-text="暂无操作记录">
        <el-table-column label="时间" width="210"
          ><template #default="{ row }">{{
            new Date(Number(row.time)).toLocaleString('zh-CN', { hour12: false })
          }}</template></el-table-column
        >
        <el-table-column prop="operator" label="操作人" width="160" />
        <el-table-column label="操作" width="160"
          ><template #default="{ row }">{{
            events[row.action] || row.action
          }}</template></el-table-column
        >
        <el-table-column prop="detail" label="记录详情" />
      </el-table>
    </section>
    <el-dialog
      v-model="visible"
      :title="form.id ? '编辑用户' : '新建用户'"
      width="460px"
      destroy-on-close
      @closed="password = ''"
    >
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="账号" required
          ><el-input v-model="form.account" :disabled="!!form.id" maxlength="64" autocomplete="off"
        /></el-form-item>
        <el-form-item label="姓名" required
          ><el-input v-model="form.name" maxlength="128"
        /></el-form-item>
        <el-form-item label="角色"
          ><el-select v-model="form.role"
            ><el-option
              v-for="(label, key) in roleNames"
              :key="key"
              :label="label"
              :value="key" /></el-select
        ></el-form-item>
        <el-form-item :label="form.id ? '新密码' : '初始密码'" :required="!form.id"
          ><el-input
            v-model="password"
            type="password"
            maxlength="72"
            autocomplete="new-password"
            :placeholder="form.id ? '留空保留原密码' : '8 至 72 个字符'"
        /></el-form-item>
        <el-form-item label="启用账号"><el-switch v-model="form.enabled" /></el-form-item>
      </el-form>
      <template #footer
        ><el-button @click="visible = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="submit">保存</el-button></template
      >
    </el-dialog>
  </main>
</template>

<style lang="less" scoped>
.access {
  height: 100%;
  overflow: auto;
  background: #f5f6f8;
  padding: 32px max(4vw, 32px);
  color: #1f2329;
}
header,
.tools {
  display: flex;
  gap: 14px;
  align-items: center;
  margin-bottom: 22px;
}
h1 {
  margin: 0 auto 0 0;
  font-size: 22px;
  font-weight: 600;
}
section {
  border: 1px solid #e7e9ed;
  border-radius: 8px;
  background: white;
  padding: 12px 24px 28px;
}
.tools :deep(.ed-input),
.tools :deep(.ed-select) {
  width: 264px;
}
.tools :deep(.ed-button) {
  margin-left: auto;
}
:deep(.ed-checkbox) {
  margin-right: 18px;
}
small,
p {
  display: block;
  color: #646a73;
  font-size: 13px;
}
</style>
