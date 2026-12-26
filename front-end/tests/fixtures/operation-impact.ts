import type { Page } from '@playwright/test'
import type { ImpactKind, ImpactSource } from '../../app/utils/operation-impact'

interface EffectFixture { code: string, kind: ImpactKind, count?: number }

export function impactReading(
  action: ImpactSource['action'], scopeId: string, targetId: string, versions: string[],
  effects: EffectFixture[], recheckAt = new Date(Date.now() + 30_000).toISOString(),
) {
  return { data: { action, scopeId, targetId, versions, recheckAt, effects } }
}

export function inspectImpact(page: Page) {
  return page.getByRole('button', { name: '检查操作影响', exact: true }).click()
}
