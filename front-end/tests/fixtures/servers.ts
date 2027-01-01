export const serverId = 'd3254809-8807-48df-b3be-8b849d233bc1'
export const principalId = 'dd254809-8807-48df-b3be-8b849d233bc2'
export const assignmentId = 'dd254809-8807-48df-b3be-8b849d233bc3'
export const serverFixtureTime = '2026-11-14T12:00:00Z'
export function serverPreviewFixture(revision = '0') { return { serverId, name: 'Managed', summary: null as string | null, state: 'ACTIVE', intake: 'PAUSED', revision, rulesVersion: '0', rules: null as string | null, links: [] as { label: string, url: string }[] } }
export function serverFixture(revision = '0') { return { ...serverPreviewFixture(revision), presentation: { connectionAddressOverride: null, displayFields: [] } } }
export function managedFixture(platformAdministrator = true) { return { platformAdministrator, items: [{ serverId, name: 'Managed', revision: '0', source: platformAdministrator ? 'SYSTEM_ROLE' : 'SCOPED_ASSIGNMENT', assignmentExpiresAt: null }] } }
export function roleFixture(state = 'ACTIVE') { return { assignmentId, principalId, state, expiresAt: null } }
