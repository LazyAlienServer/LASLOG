import type { MemberServerOffer } from '../../app/utils/member-invitation-servers'
import type { EntitlementDetail } from '../../app/utils/entitlement-governance'
import { serverId, principalId } from './servers'
import { directEntitlementFixture } from './entitlement-governance'
export const memberInvitationId = 'ef254809-8807-48df-b3be-8b849d233bc7'
export const memberToken = `${memberInvitationId}.${'A'.repeat(43)}`
export const memberRulesId = 'cf254809-8807-48df-b3be-8b849d233bc8'
export function memberOfferFixture(): MemberServerOffer { return { serverId, expiresAt: null, usable: true, name: 'Managed', serverRevision: '3', rulesId: memberRulesId, rulesVersion: '1', rules: 'Member invitation current rules.' } }
export function memberInvitationFixture() { return { invitationId: memberInvitationId, kind: 'MEMBER_INVITATION', state: 'ACTIVE', expiresAt: '2099-10-20T00:00:00Z', remaining: 1, alreadyRedeemed: false, alreadyMember: false, qqRequired: false, grants: [], memberServers: [memberOfferFixture()] } }
export function invitedEntitlementFixture(): EntitlementDetail { const base = directEntitlementFixture(); return { ...base, source: 'MEMBER_INVITATION', grant: null, invitation: { invitationId: memberInvitationId, issuerPrincipalId: principalId, reason: 'Sealed member invitation reason', rulesId: memberRulesId, rulesVersion: '1', grantedAt: base.createdAt } } }
