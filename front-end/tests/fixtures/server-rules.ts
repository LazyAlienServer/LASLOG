import { serverFixture, serverId } from './servers'
export const rulesId = 'ee254809-8807-48df-b3be-8b849d233bc4'
export function previewFixture() { return { ...serverFixture('3'), rulesVersion: '1', rules: '禁止破坏他人建筑。\n尊重其他玩家。' } }
export function acceptanceFixture(acceptedAt: string | null = null) { return { serverId, rulesId, rulesVersion: '1', acceptedAt } }
export function availableFixture() { return { qualificationOwnerAvailable: false, items: [{ serverId, name: 'Managed', revision: '3' }] } }
