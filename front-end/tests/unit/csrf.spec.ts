import { describe, expect, it, vi } from 'vitest'
import { decodeProof, fetchProof } from '../../app/utils/csrf'

describe('BFF masked proof transport', () => {
  const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
  it('accepts only the owned endpoint shape and safe form/header names', () => {
    expect(decodeProof(proof)).toEqual(proof)
    expect(() => decodeProof({ ...proof, parameterName: 'redirect' })).toThrow()
    expect(() => decodeProof({ ...proof, headerName: 'Authorization' })).toThrow()
    expect(() => decodeProof({ ...proof, token: 'short' })).toThrow()
  })
  it('fetches anew for each command, with no persisted proof or automatic retry', async () => {
    const fetcher = vi.fn(async () => new Response(JSON.stringify(proof), { headers: { 'Content-Type': 'application/json' } }))
    await fetchProof(fetcher)
    await fetchProof(fetcher)
    expect(fetcher).toHaveBeenCalledTimes(2)
    expect(fetcher).toHaveBeenCalledWith('/api/auth/csrf', expect.objectContaining({ cache: 'no-store', credentials: 'same-origin', redirect: 'error' }))
  })
})
