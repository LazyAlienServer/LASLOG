# V71 HTTP contracts

[简体中文](../zh-CN/api/README.md) · [Domain specifications](../README.md) · [Browser integration guide](../../docs/integration/browser-api.md) · [Gateway integration guide](../../docs/integration/gateway-api.md)

| Contract | Coverage |
| --- | --- |
| [OpenAPI 3.1](openapi-v71.json) | Browser JSON and private profile-image transfers; not an exposed runtime endpoint. |
| [Full route inventory](controller-routes-v71.json) | Source-declared method, path, handler, channel and transport, including forms, streams, machine and internal protocol routes. |
| [Common API conventions](common-api-contract.md) | Envelopes, errors, authority, concurrency and execution status. |

A source route is not a permission, a runtime feature flag, a shipped screen, or deployment or native-provider acceptance. Use the owning domain contract for behavior and the integration guides for client procedures. The inventory omits implicit framework methods, denied framework endpoints and SPA routes.
