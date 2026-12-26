<script setup lang="ts">
import { personName } from '~/utils/known-principals'
import { ApiFailure } from '~/utils/api'
import { fetchProjectAuthority, fetchProjectGovernance, fetchProjectMembers } from '~/utils/projects'
import type { ProjectAuthority, ProjectGovernance, ProjectMembers, ProjectMember } from '~/utils/projects'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ projectId: string, initialProposal?: string, platformConsole?: boolean }>()
const emit = defineEmits<{ invalidated: [] }>()
const governance = shallowRef<ProjectGovernance | null>(null)
const authority = shallowRef<ProjectAuthority | null>(null)
const members = shallowRef<ProjectMembers | null>(null)
const removalTarget = shallowRef<ProjectMember | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0
const needsInspection = ref(false)
const canManageMembers = computed(() => !!authority.value?.mutable
  && (authority.value.memberManage || authority.value.platformReview))
const interveneForMembers = computed(() => !!authority.value?.platformReview && !authority.value.memberManage)

function changed() {
  needsInspection.value = true
}

function clear() {
  generation++
  governance.value = null
  authority.value = null
  members.value = null
  removalTarget.value = null
  error.value = ''
  busy.value = false
}

function fail(value: unknown) {
  governance.value = null
  authority.value = null
  members.value = null
  error.value =
    value instanceof ApiFailure && value.status === 404
      ? '项目已不可访问，未确认删除状态；旧治理和成员信息已清除。'
      : value instanceof ApiFailure && value.code === 'INVALID_REQUEST'
        ? '续页凭据无效或过期，请明确重新检查项目后从第一页读取。'
        : '当前项目权限或服务尚未确认。不可用不代表没有成员，请明确重查。'
}

async function inspect(keepInviteSelection = false) {
  if (busy.value) return
  if (!keepInviteSelection) clear()
  const current = ++generation
  members.value = null
  removalTarget.value = null
  error.value = ''
  needsInspection.value = true
  busy.value = true
  try {
    const checked = await fetchProjectGovernance(props.projectId)
    const own = await fetchProjectAuthority(props.projectId)
    if (current !== generation) return
    if (props.platformConsole && !own.platformReview) { emit('invalidated'); return }
    if (checked.managementVersion !== own.managementVersion || checked.ownerSetVersion !== own.ownerSetVersion)
      throw new Error('Project changed during inspection')
    governance.value = checked
    authority.value = props.platformConsole
      ? { ...own, relationship: 'PLATFORM_REVIEW', owner: false, memberManage: false, profileUpdate: false, mutable: false }
      : own
    needsInspection.value = false
  } catch (value) {
    if (current === generation) fail(value)
  } finally {
    if (current === generation) busy.value = false
  }
}

async function loadMembers(next = false) {
  if (
    busy.value ||
    needsInspection.value ||
    !authority.value ||
    !(authority.value.memberManage || authority.value.platformReview) ||
    !governance.value ||
    (next && !members.value?.nextCursor)
  )
    return
  const current = ++generation
  const cursor = next ? members.value!.nextCursor : null
  members.value = null
  removalTarget.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectMembers(props.projectId, cursor)
    if (current === generation) members.value = result
  } catch (value) {
    if (current === generation) fail(value)
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(() => props.projectId, clear, { flush: 'sync' })
onMounted(() => { if (props.initialProposal) void inspect() })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-governance-heading" :aria-busy="busy">
    <h3 id="project-governance-heading">所选项目的治理状态</h3>
    <p class="mono-value">项目引用：{{ projectId }}</p>
    <p>先明确读取当前治理及本人权限。平台继承审阅不是代替负责人治理；可修改状态也不是操作许可。</p>
    <button class="button secondary" :disabled="busy" @click="inspect()">检查所选项目治理与当前权限</button>
    <template v-if="governance && authority && initialProposal">
      <ProjectOwnerPanel v-if="authority.owner" :checked="governance" :initial-proposal="initialProposal" :disabled="needsInspection" :read-only="!authority.mutable" @changed="changed" />
      <p v-else role="alert">只有当前项目负责人可以处理这项提案。</p>
    </template>
    <div v-else-if="governance && authority" class="entry-confirm">
      <p>治理版本 {{ governance.managementVersion }} · 负责人集合版本 {{ governance.ownerSetVersion }}</p>
      <p>生命周期 {{ governance.lifecycle }} · 可见性 {{ governance.visibility }} · 访客准入 {{ governance.visitorAdmission ? '已开启（仍需独立授权）' : '未开启' }}</p>
      <p>存储的暂停标记 {{ governance.suspension.imposed ? '已设置' : '未设置' }} · 原到期 {{ governance.suspension.until ?? '无到期时间' }}。此标记不是当前生效判定。</p>
      <p>当前关系 {{ authority.relationship }} · 当前可读 {{ authority.readable ? '是' : '否' }} · 普通修改状态 {{ authority.mutable ? '允许继续核验' : '只读或受限' }}</p>
      <p v-if="authority.platformReview">平台可审阅成员名册，但不自动授权日常编辑或成员管理写入。干预必须使用其独立理由、通知与审计流程。</p>
      <p v-if="governance.lifecycle === 'ARCHIVED'">归档保留原可见性并只读，不启动删除倒计时。</p>
      <template v-if="authority.memberManage || authority.platformReview">
        <button class="button secondary" :disabled="busy || needsInspection" @click="loadMembers()">读取所选项目成员第一页</button>
        <div v-if="members && !needsInspection" class="entry-confirm">
          <p v-if="!members.items.length">当前授权查询没有成员，不提供隐藏范围计数。</p>
          <div v-for="member in members.items" :key="member.membershipId">
            <p>{{ personName(member) }}<template v-if="member.displayName && member.handle"> · @{{ member.handle }}</template>
            </p>
            <p>加入时间 <time :datetime="member.joinedAt">{{ protectedLocalTime(member.joinedAt) }}</time></p>
            <button
              v-if="canManageMembers"
              class="button secondary"
              :disabled="busy || needsInspection"
              @click="removalTarget = member"
            >选择移除成员 {{ personName(member) }}</button>
          </div>
          <button
            v-if="members.nextCursor"
            class="button secondary"
            :disabled="busy || needsInspection"
            @click="loadMembers(true)"
          >读取所选项目下一页成员</button>
          <p v-else>已到本次成员查询末页，无全量计数。</p>
        </div>
      </template>
      <p v-else>当前未取得成员管理或平台审阅路径，不读取或展示成员名册。</p>
      <ProjectProfileEditor
        v-if="authority.profileUpdate || authority.platformReview"
        :governance="governance"
        :disabled="needsInspection"
        :read-only="!authority.mutable && !authority.platformReview"
        :intervention="authority.platformReview && !authority.profileUpdate"
        @changed="changed"
      />
      <ProjectInvitationPanel
        :project-id="projectId"
        :writable="canManageMembers && !needsInspection"
        :intervention-governance="interveneForMembers ? governance : undefined"
        @changed="changed"
      />
      <ProjectInvitationIssuePanel
        v-if="canManageMembers"
        :checked="governance"
        :disabled="needsInspection || busy"
        :intervention="interveneForMembers"
        @changed="changed"
        @refresh="inspect(true)"
      />
      <ProjectMemberRemovalPanel
        v-if="removalTarget && canManageMembers"
        :key="removalTarget.membershipId"
        :checked="governance"
        :authority="authority"
        :member="removalTarget"
        :disabled="needsInspection"
        :intervention="interveneForMembers"
        @changed="changed"
      />
      <ProjectOwnerPanel
        v-if="authority.owner"
        :checked="governance"
        :disabled="needsInspection"
        :read-only="!authority.mutable"
        @changed="changed"
      />
      <ProjectRolePanel
        v-if="authority.owner"
        :checked="governance"
        :disabled="needsInspection"
        :read-only="!authority.mutable"
        @changed="changed"
      />
      <ProjectRolePanel
        v-if="authority.platformReview && !authority.owner"
        :checked="governance"
        :disabled="needsInspection"
        intervention
        @changed="changed"
      />
      <ProjectOwnerInterventionPanel
        v-if="authority.platformReview"
        :checked="governance"
        :disabled="needsInspection"
        @changed="changed"
      />
      <ProjectSettingsPanel
        v-if="authority.owner"
        :checked="governance"
        :disabled="needsInspection"
        @changed="changed"
      />
      <ProjectSettingsPanel
        v-if="authority.platformReview && !authority.owner"
        :checked="governance"
        :disabled="needsInspection"
        intervention
        @changed="changed"
      />
      <ProjectPlatformSettingsPanel
        v-if="authority.platformReview"
        :project-id="projectId"
        :disabled="needsInspection"
        @changed="changed"
      />
      <ProjectDeletionPanel
        v-if="authority.owner || authority.platformReview"
        :project-id="projectId"
        :owner="authority.owner"
        :platform-review="authority.platformReview"
        :disabled="needsInspection"
        @changed="changed"
      />
      <ProjectHistoryPanel
        v-if="authority.owner || authority.platformReview || authority.dailyAudit"
        :project-id="projectId"
        :general-audit="authority.owner || authority.platformReview"
      />
      <p v-if="needsInspection" role="status">成员／邀请已提交，旧治理检查不再用于新命令。请重新检查所选项目后继续；原回执不是当前详情。</p>
    </div>
    <p v-if="busy" role="status">正在核验当前项目，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
