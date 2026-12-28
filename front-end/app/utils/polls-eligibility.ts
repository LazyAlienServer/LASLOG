import { explainAuthorization, fetchAuthorizationCatalog } from './authorization'
import { fetchOwnBans } from './bans'
import type { EntryState } from './entry'
import { fetchOwnSupport } from './entitlement-support'
import type { Poll } from './polls'
import { fetchProjectAuthority } from './projects'

export interface PollEligibility { decision: 'candidate' | 'denied' | 'unknown' | 'closed'; message: string }
export async function inspectPollEligibility(poll: Poll, entry: EntryState): Promise<PollEligibility> {
  if (poll.state !== 'OPEN' || (poll.deadline && Date.parse(poll.deadline) <= Date.now())) return { decision: 'closed', message: '投票当前未开放，不能提交、更换或撤回。' }
  if (!entry.principalId) return { decision: 'denied', message: '缺少当前平台入站关系。' }
  if (entry.relationship === 'VISITOR') {
    if (!poll.visitorAdmission || !poll.visitorVoting) return { decision: 'denied', message: '发布契约未允许访客投票。' }
    const result = await explainAuthorization(await fetchAuthorizationCatalog(), 'poll.vote', 'POLL', poll.id, null, entry.principalId)
    if (result.decision === 'CANDIDATE') return { decision: 'candidate', message: '已检查此投票的访客授权候选。服务将在提交时复核。' }
    if (result.decision === 'DENIED') return { decision: 'denied', message: '当前没有此投票的访客投票授权。' }
    return { decision: 'unknown', message: '暂不能确认此投票的访客授权。' }
  }
  if (poll.kind === 'PLATFORM') return { decision: 'candidate', message: '当前平台成员符合平台投票基线。服务将在提交时复核。' }
  if (!poll.scopeId) return { decision: 'unknown', message: '无法确认投票的权威作用域。' }
  if (poll.kind === 'PROJECT') {
    const authority = await fetchProjectAuthority(poll.scopeId)
    if (!authority.mutable || !['OWNER', 'ADMINISTRATOR', 'MEMBER'].includes(authority.relationship)) return { decision: 'denied', message: '当前未确认本项目的有效成员资格，或项目已停用。' }
    return { decision: 'candidate', message: '此项目的当前成员关系与状态符合投票基线。服务将在提交时复核。' }
  }
  const [support, bans] = await Promise.all([fetchOwnSupport(poll.scopeId), fetchOwnBans(poll.scopeId)])
  if (support.principalId !== entry.principalId || bans.some(b => b.principalId !== entry.principalId)) return { decision: 'unknown', message: '服务器资格记录与当前账号不符。' }
  if (!support.sourceIds.length || (support.effectiveUntil && Date.parse(support.effectiveUntil) <= Date.now())) return { decision: 'denied', message: '没有该服务器当前有效的白名单来源。' }
  if (bans.some(b => b.state === 'ACTIVE' && (b.expiresAt === null || Date.parse(b.expiresAt) > Date.now()))) return { decision: 'denied', message: '该服务器存在当前生效的封禁。' }
  return { decision: 'candidate', message: '此服务器有当前白名单来源，且本人封禁记录未见生效封禁。提交时仍以服务复核为准。' }
}
