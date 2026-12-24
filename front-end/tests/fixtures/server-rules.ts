import { serverPreviewFixture, serverId } from './servers'
export const rulesId = 'ee254809-8807-48df-b3be-8b849d233bc4'
export function previewFixture() { return { ...serverPreviewFixture('3'), rulesVersion: '1', rules: '禁止破坏他人建筑。\n尊重其他玩家。' } }
export function acceptanceFixture(acceptedAt: string | null = null) { return { serverId, rulesId, rulesVersion: '1', acceptedAt } }
export function availableFixture() { return { qualificationOwnerAvailable: false, items: [{ serverId, name: 'Managed', revision: '3' }] } }
export function accessFixture() {
  return {
    qualificationOwnerAvailable: true,
    observedAt: '2026-10-01T00:00:00Z',
    items: [{ serverId, name: 'Managed', revision: '3', rulesPublished: true, rulesAccepted: false, intake: 'OPEN',
      status: 'EXPIRING', sourceCount: 2, supportedUntil: '2026-10-08T00:00:00Z', pendingApplicationId: null, renewal: false, cooldownUntil: null, banUntil: null }],
  }
}
