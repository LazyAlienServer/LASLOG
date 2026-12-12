# 会话安全与 Minecraft 身份

## 检查当前浏览器或验证密码

打开「会话与安全」（`/me/security`），检查显示的 SSO 账号。只想结束当前浏览器的 LASLOG 会话时，选择本地退出；退出 SSO 会话是另一项操作，会前往 SSO。两种操作都不是结束某条指定游戏连接的方式。

1. LASLOG 敏感操作需要近期认证时，在此页或相应管理页面选择「前往 SSO 验证密码」。使用同一账号，只在 SSO 输入密码。
2. 返回后重新检查密码状态。凭证最长有效 15 分钟，归属于发起验证的 LASLOG 登录；另一个浏览器的验证不算。这是验证而不是修改密码；要改密码请使用 SSO 服务自己的账号功能。
3. 回到原任务，重新读取当前记录，再明确确认并提交。验证成功不会继续或自动提交原任务。凭证缺失或过期时，在同一次登录中重新验证；浏览器会话失效或服务重启后，先重新登录。

## 读取并结束一条本人的 LASLOG 浏览器登录

1. 在 `/me/security` 选择「读取本人浏览器登录」。当前浏览器与其他仍可用的 LASLOG 登录分开展示；其他登录可续页，页面只显示已知截止时间，不统计在线设备或已结束历史。
2. 如需结束登录，选择准确的当前或其他登录，核对引用、版本，再明确确认。此操作无需填写原因或再次验证密码。结束其他登录不退出本浏览器；可重新读取清单核对。
3. 当前登录结束或结果不确定时，页面只重新检查本浏览器的会话，不重试结束命令。其他登录的结果不确定时，先重读清单，再决定是否明确重试原命令；重试被拒不一定能确定原结果。

切回标签页时，复查期间不会显示上一次的操作。只有确认仍是原来那次登录，才可重新确认并手动重试。即使用同一账号重新登录，也不能继续上一登录的未决操作。结束一条 LASLOG 登录不会结束 SSO 或已建立的游戏连接，也不证明远端令牌已经清理。

启用独立模式的站点同时有空闲和绝对截止。当前登录的已认证页面访问、会话读取和自动刷新可推进空闲截止；另一条登录不会替它续期，持续活动也不会越过原绝对截止。服务重启后须重新登录。「保持登录」只影响 Cookie，不延长服务端期限。若需判断部署的实际模式和期限，请向站点运维确认。

## 查看本人 Minecraft 身份

选择「读取本人Minecraft绑定与账号状态」，查看当前有效的 PREMIUM／OFFLINE 绑定及本次读取时的账号状态。如果提供续页，可继续读取。绑定不表示当前能进服或玩家在线；暂不可用也不表示没有绑定。此面板不办理解绑。

## 确认从 Minecraft 发起的连接

你需要当前有效且[已入站](../getting-started/join-laslog.md)的 LASLOG 账号，以及为本次游戏连接签发的有效确认链接。部分已绑定连接可能无需浏览器确认；游戏给出链接时按游戏提示操作。

1. 保持游戏连接在线，在浏览器打开游戏提供的专属链接（`/minecraft-confirm`）。如有必要先登录；若页面上已没有凭据，请重新打开游戏提供的当前链接。打开页面或检查凭据都不会绑定身份。
2. 选择「检查连接信息」，核对名称、模式、有效期和当前 LASLOG 账号，再勾选确认。
3. 选择「明确确认这条连接」并查看结果。成功只表示该连接的身份已确认，不是目标服务器准入。返回游戏；目标服务器仍会单独检查当前策略和[服务器访问资格](../servers/player-access.md)。

- **提交后连接中断：**不能判断确认是否已生效。先看游戏端结果；如果仍需确认，重新检查当前连接并明确确认。页面不会自动补发。
- **明确拒绝：**按提示处理。尚未入站时，先取得并接受平台邀请。若身份归属另一个账号，请使用当前绑定者的账号；确认不会转移归属。
- **链接已过期、已用或连接结束：**回到游戏，为当前连接获取新链接。

## 在网页查看本人 Minecraft 连接

打开 `/me/access` **我的访问资格与连接记录**，在 **Minecraft 连接记录**选择**读取本人 Minecraft 连接记录**。明确选择确切记录查看状态版本及已接受的物理关闭证据，或手动读取下一页。这里只是当前登录者可读的保留历史，不是实时在线清单，也不是其他玩家的记录。登记、身份确认、最后一次准入允许均不证明实际到达或仍在游戏；缺物理证据就是未知。读取失败或续页过期时从第一页明确重查，不当成空清单。

## 精确结束连接与 PREMIUM 解绑：仅 API

此只读网页不提供本人或服管 END，也不提供 PREMIUM 解绑。OFFLINE 解绑可在[本人身份安全页面按独立步骤操作](release-offline-identity.md)。其他操作供获准 API 调用方使用：写入遵守会话、同源和 CSRF 保护。

| 任务 | 先检查，再执行 |
| --- | --- |
| 检查本人连接 | 读取 `/api/v1/me/minecraft/connections`，再读取精确的 `/{connectionId}` 详情并保留检查到的版本。这不是其他玩家的连接列表。 |
| 结束一条已确认连接 | 向 `/api/v1/me/minecraft/connections/{connectionId}/end` 提交已检查版本、明确确认和幂等键，无需额外验证密码。此操作不会解绑身份或结束其他会话。 |
| 解除 OFFLINE 绑定 | 读取 `/api/v1/me/minecraft/offline-identities/{identityUuid}`，再向 `/api/v1/me/minecraft/offline-identities/{linkRef}/release` 提交已检查版本、幂等键、明确确认和存档交接确认。现有按 UUID 保存的数据不会删除或迁移；以后合法取得该离线身份的人可能访问这些存档。提交前须在发起操作的登录中验证 SSO 密码。 |
| 解除 PREMIUM 绑定 | 读取 `/api/v1/me/minecraft/premium-identities/{identityUuid}`，再向 `/api/v1/me/minecraft/premium-identities/{linkRef}/release` 提交已检查版本、幂等键及一次明确确认。需要近期密码凭证，无需 OFFLINE 存档交接确认；不会转移 Mojang 凭据或游戏数据。 |

通过返回的操作引用查询原操作状态。`ENDED` 或 `RELEASED` 是已记录的结果，执行仍可能待处理；`APPLIED` 不证明物理关闭。只有 `PHYSICAL_CLOSED` 确认该操作所涉精确连接已物理关闭；`NOT_REQUIRED` 表示无需关闭，`UNKNOWN` 表示尚未确认。若首个响应丢失，在支持时按原键查询（结束连接和 PREMIUM 解绑），或按契约显式重放完全相同的键和输入。不得用原键操作后续连接或绑定，也不能把查不到状态当作未提交的证明。版本过期时重新检查对象，再决定是否发起新命令。

## 相关契约

- [近期密码凭证](../../../specs/zh-CN/web-security/password-evidence-contract.md)
- [Minecraft 浏览器确认](../../../specs/zh-CN/minecraft-gateway/minecraft-browser-confirmation-contract.md)
- [人工连接查询](../../../specs/zh-CN/minecraft-gateway/human-connections-contract.md)
- [结束本人连接](../../../specs/zh-CN/minecraft-gateway/own-minecraft-connection-end-contract.md)
- [解除 OFFLINE 绑定](../../../specs/zh-CN/minecraft-gateway/offline-identity-release-contract.md)
- [解除 PREMIUM 绑定](../../../specs/zh-CN/minecraft-gateway/premium-identity-release-contract.md)
