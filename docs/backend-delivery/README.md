# 后端交付入口：V70 本地交接／后端 API

当前隔离交付为 **V70**。前端先读 [V70 浏览器 API 指南](openapi-v70.md)／[中文版](openapi-v70.zh-CN.md)、[OpenAPI 3.1](openapi-v70.json) 及[当前全量路由索引](controller-routes-v70.json)。规范与索引是交接后的静态文档，不开启 Swagger UI 或运行时端点，不修改已发制品。

本地交付证据见 D17 V70 标准构建结果（本地证据，不随仓库分发）及 D18 V70 交接回执（本地证据，不随仓库分发）。不等同于部署许可、正式 provider 认证、真实 SSO 或完整 V1 端到端验收。

## 历史基线与逐次交接证据（V62–V69）

**统一候选交接（partial）**：[V66 single source/evidence handoff](v66-candidate-handoff.md)串approved commit＋D01 exact availability＋有序V63–66增量／逐文件前置hash、supported命令／旧制品身份与actual实证／T21-N1明确carry disposition。新D01 baseline availability receipt（本地证据，不随仓库分发）补此前只有hash无immutable bytes缺口；实际source reconstruction receipt（本地证据，不随仓库分发）用Temp按receipt/preconditions正常重放，527最终production文件hash/长度匹配、D01删除保留、Temp已清。只字节可重建，不新JAR/build/final readiness；D14 freshV66 EmptySchema→66 actualapp/HTTP与未跑finalpackage门已分开列精确log行。

**历史证据入口**：[V69 D12–D16 候选与实证](v69-handoff.md) · [V68/V69 十一路由 API 增量](scoped-end-and-source-api-delta.md)。下列 V62–V69 记录为历史基线或逐片实测，不代表 V70 缺少后来交付的功能，亦不取代 V70 API 规范和全量索引。

| 任务 | 可读取成果 | 当前结论 |
|---|---|---|
| D01 | `d01-source-target-manifest.json` (local evidence, not in this checkout) | 独立 detached worktree，基准 `fb5b2e1aa619ba3cd53c83be8ccd430440d617ac`；1199文件／15552166字节，从 t12-t13 tracked＋nonignored dirty source 捕获并逐文件核 hash，保留删除。前端仅原样保留快照，不在本轮实现／验证。未复制 ignored build/ref/backup/runtime/秘密；未搜读 AGENTS。 |
| D02 | [固定输入登记](configuration-and-validation.md)；execution 下 `d02-d04-input-environment-evidence.json` | 实际 JDK21.0.2＋固定 SDK0.1.0-dev.20261007.1 SHA256 与已审 pin 相符，Wrapper／locks／build 输入 hash 已登记；不构建邻仓 SSO。 |
| D03 | [现有 API 消费指南](existing-api-consumer-guide.md)、[322条真实 controller 路由](existing-controller-routes.md)、[源 hash／行号 JSON](existing-controller-routes.json) | 生产 main/ssoRuntime 与真实合同为准，单列 OIDC/filter、二进制／HEAD／Range、long-poll、鉴权／CAS／幂等／receipt 例外；与未来业务增量明确分开。 |
| D04 | [隔离配置和验证条件](configuration-and-validation.md) | Docker 已运行且只读可达；现有容器／volume 均不归本任务。PG18.4 portable exe 原地核 hash，仅作窄验输入；不能替代标准 Testcontainers。无秘密配置／自有资源计划已落地，不填生产值。 |
| D16基线 | [English运行说明](operations-runbook.md)／[中文运行说明](operations-runbook.zh-CN.md)；[ledger格式英中说明](../../tools/deletion-ledger/README.md) | 适用V62非冲突运维文本及format1→2→3说明已落地，保all-owner顺序、T07受控重启；不是最终新增业务的运维验收。 |
| D19 | [外部依赖和必需后端影响](external-dependencies.md) | T04/T05/T18/T21 未全交；V68 服管条件 close 和 V69 DIRECT 玩家来源已有固定实验 provider 窄证据，未证明生产转发信任或正式 provider／真人 SSO。V66 authenticated RESULT writer 的已有软件证据仍与正式 provider 持久报告和重启分开。 |

原始执行记录目录：`backend-delivery-execution` (local evidence, not in this checkout)。Java／SQL／共享业务合同由业务 owner 独占，本片不并写。所有编译／实际启动先协调单一窗口；现有 `verifyApplicationStartup` 被明确授权作 V62 packaged baseline smoke，不等于 D17 最终完整 build。保留首报失败，不为确认历史红重跑。

当前完成的是D14非空迁移、D15恢复日历unlink窄证据、D16适用英中文本、D18基线交接前置，不是D12–D18最终全交。最终依赖关系仅针对获授权的真实业务增量：D12需合成实际实现及caller/schema；D13只验证变更消费者；D14/15只补增量迁移／恢复影响（不重跑已绿基线）；D16同步最终API／配置／迁移／恢复结论；D17待源码冻结后执行现有完整标准build；D18才可按最终source→artifact→evidence打包交接。无增量不能伪造上述最终结论，亦不因此闲置或重验已交证据。无提交／推送／部署、账号操作、新持久测试或前端任务。

**V62 packaged baseline**窄门实际结论：v62-startup-verdict.md（本地证据，不随仓库分发）及逐文件结果hash（本地证据，不随仓库分发）。2026-11-19该run XML：1test／0fail／0error／0skip，真实V62 executable／bootRun／clock/restart／缺配置拒绝完成。PowerShell launcher因javac stderr产生NativeCommandError而EXIT1；全Gradle最终exit和task totals未观测，不能据XML填build通过。未确认重跑，资源已清理；不是V63 packaged startup或最终D17。

D14 baseline-only：nonempty V45→V62 verdict（本地证据，不随仓库分发）；唯一portablePG18.4 exercise EXIT0，生产Flyway17增量迁移/validate62，六类代表实际owner合成行全JSON保留，独立ledger UUID/head/prefix不变。全45 approved SQL字节一致；ledger历史format1→2→3按相同脚本hash复用，不重跑旧绿。无本非空fixture应用启动/完整矩阵或生产latestness声明。临时测试源码已删除，ownedPG已stop。

D12小范围选择清单：[T21 source carry/owner mapping](t21-source-carry-map.md)。仅明确可引用文档与未来可按manifest选取脚本及owner；本轮不搬旧Gradle/Java/plugin/native/browser/static，不把历史V49资料覆盖V62。D16仍以最终候选与后续变化结论为准。

D18仅基线交接准备：baseline handoff status（本地证据，不随仓库分发）、archive receipt（本地证据，不随仓库分发）。allowlist ZIP共25成员重开逐项长度/hash核验，含精确恢复D14合成fixture（原SHA bcc113f…吻合）、命令/XML/首raw失败/升级结果及现有jar身份，不含PGdata/live配置/秘密/整树。可靠capture-command.py只用无害stdout+stderr/exit7命令检查一次；未重跑产品场景/占运行窗口。D15基线后补实证已交（下条），最终D16/D17/D18仍待实际最终候选；不是最终package/release。

D15 owner后续补证：V62 calendar restore verdict（本地证据，不随仓库分发）。真实旧dump→新DB、生产owning retention在闰日日历cutoff unlink通过（修正fixture跨事务seed后Java0；首Java1保留）。同一独立ledger保持不变；ownedPG已停。仅V62该delta，不是startup/FULL/latestness或未来V63验收；其helper独立归档，未混入此前25成员baseline ZIP。

## 尚未闭合的真实业务门槛

以下依据已交业务实源报告（本地证据，不随仓库分发），不是新增政策或重复总计划：

| 切片 | 当前门槛及边界 |
|---|---|
| D05／D06本人 | 用户已批准无需额外近期密码；Good已实现V63，D13首真实BFF/HTTP/PG23CHECK EXIT0及新retention/DST/tombstone窄证据已交，见[增量索引](t03-own-end-api-delta.md)。只证明列明软件路径，不等真人／实际物理client或最终全交。 |
| D06服管 | V68 通过固定实验 P/Limbo/Paper 单客户端当前到达后条件 close／同 owner receipt 实证；非正式 provider 矩阵，见 [V69 交接](v69-handoff.md)。 |
| D07 | V69 实际 DIRECT PreLogin 来源关联精确原 attempt，并由当前服管读取掩码；保留生产转发与独立安全最新性边界，见 [V69 交接](v69-handoff.md)。 |
| D08 | 用户已批准“PREMIUM按建议”；Good实现V64，实际D13见[PREMIUM增量索引](premium-release-api-delta.md)。首fixture跨901s返回SESSION_EXPIRED保留；修fixture后同login保持authenticated/recent:false的过期密码403及后续L1/L2/rollback/cardinality/public路径通过，direct-retention六项通过。仅列明软件／合成fact证据，不实际client／真人SSO；V64非空升级／恢复由owner独立交付。 |
| D09 | 用户批准latest legacy建议，Good实现V65；[增量API/实证索引](legacy-route-api-delta.md)记录first14CHECK后fixture764+ABSENT422、仅改758后continuation34CHECK Java0、direct24h墓碑／各operation2UTCcalendar期限及head/preserved保留。无admin绑定突变／站内申请／native效果；V65非空升级／恢复由Good独立窗口交付，不提前宣通过。 |
| D10／D11 | 用户已批准R02/R03；Good实现V66最终最小name+expiry floor，[retry增量索引](retry-window-api-delta.md)列V65短red与V66first35CHECKJava0。真实strict current-machine RESULT writer有软件证据；unknown／pre-PreLogin不造来源，未执行restart／第二window-insert尾片，不代表正式provider／实际player效果。 |

未获批准分支或owner seam未闭合时不改相应业务代码或宣称完整后端；本人已批准分支的当前实现与D13列明窄实证已交。D19继续分别登记正式provider、真人SSO与生产依赖，不豁免必需后端能力。D17未启动；本次新增业务证据不覆盖其他待决／外部缺口。

本人T03独立增量：[API delta索引](t03-own-end-api-delta.md)及实际D13 verdict（本地证据，不随仓库分发）。基线322路由清单不冒称包含新增V63端点；exact snapshot1255文件、public23CHECK、共享retention新tail、原fixture失败与已清理资源均有独立证据。无public重跑、无实际物理client/真人SSO声明，D17仍未启动。

**V63第一轮验收边界**：fixture archive receipt（本地证据，不随仓库分发）与exact source/runtime identities（本地证据，不随仓库分发）。本人public路径只执行首轮23CHECK；shared retention tail另列DST已过、两次fixture输入guard失败及限定修正后erasure/pin/key墓碑通过。machine accepted fact不是actual client物理效果；未据此声明新的post-cutoff public HTTP、ACK竞态、restore/FULL/latestness或全套通过。剩余必需规则／seam阻塞最终候选；不为等待政策启动完整build或重验旧绿。

**V63 D14/D15独立delta实证已交**：migration/restore verdict（本地证据，不随仓库分发）、exact command/result（本地证据，不随仓库分发）、helper archive receipt（本地证据，不随仓库分发）。首javac0／Java0约16.1s；同一D13 frozen snapshot/V63 hash，另起自有PG，不用D13 DB。真实非空V62只增V63后十表JSON保留；旧V63 dump→新DB restore＋生产owning purge验证pending90d pin、24h receipt独立擦除、原key23505墓碑、exact command/subject仍pending且无closure。只直接迁移／恢复／retention，不是startup replay/public到期HTTP/实际物理效果/ledger最新性或paired FULL。PG138840 alive=false；helper2成员重开hash核验后清source/classes，归档独立保留，不改此前baseline/D13 ZIP。

**D18 V63增量源码前置**：六生产路径＋英中T03合同ZIP（本地证据，不随仓库分发）／重开核验receipt（本地证据，不随仓库分发）。六项生产SHA按相对路径逐项匹配既有D13 final freeze，当前字节长度及hash在ZIP重开后核验；freeze原记录仅SHA，不虚称已有历史长度记录。MANIFEST带approved commit、D01 dirty overlay hash、两既有修改文件的baseline前置条件、新增文件不存在前置条件及确切实证指针。只可在匹配overlay上重放，未知用户改动必须停，不整树覆盖；非最终制品、不含JAR/PGdata/配置/秘密、不称Git clean。

**V64 PREMIUM增量实证**：D13 verdict（本地证据，不随仓库分发）、exact identities（本地证据，不随仓库分发）、22成员helper archive receipt（本地证据，不随仓库分发）。修正fixture后public53CHECK（含必要setup）Java0；原no/wrong-login/foreign负例在首红前已过，不重复计；新尾片retention6CHECK Java0。准确区分同login过期密码、exact L1 command总量、old attempt cutoff、fresh L2、mandatory audit/notice/map rollback、accepted machine fact与实际物理client。所有owned app/PG已停，freeze/window已交Good；不重V63/self-END绿、不启动D17。

**D18 V64增量源码前置**：九生产路径ZIP（本地证据，不随仓库分发）／archive receipt（本地证据，不随仓库分发）。九文件按Good D08 exact handoff逐项匹配premium freeze SHA与长度，10成员重开核验；MANIFEST含V63逐文件重放前置条件、英中权威PREMIUM合同hash指针及已有实证身份。无whole-tree／测试／私有配置／PGdata／binary，非最终package，不称Git clean。后补V64恢复实证见下条，独立保留其receipt，不改原增量包或宣startup/latestness／D17通过。

**V64 D14/D15 delta已交**：实际verdict（本地证据，不随仓库分发）、命令/result（本地证据，不随仓库分发）、3成员archive receipt（本地证据，不随仓库分发）。首javac0／Java0约15.2s；exact frozen V64，独立PG非空V63只增V64十表JSON保留；真实旧dump→新DB restore后two-owner LINK2/expected2仍pending，90d pin／24h receipt擦除23505／cutoff与L3原样，无closure。不是public multi-owner/startup/latestness/paired FULL/restored APPLIED/物理效果；不重复D13/DST。PG143408 alive=false，window已释放，D17仍未执行。

**V65 legacy增量**：D13 verdict（本地证据，不随仓库分发）、exact identities（本地证据，不随仓库分发）、26成员helper archive receipt（本地证据，不随仓库分发）。真实public current-admin/stepup/Origin/CSRF/profile未知/独立casevariant冲突/audit rollback、CLEAR residual-window、ABA head／oldattempt拒、SWITCH nextmode／confirmed真实admission、UUID_HINT独立有列明实证。ordinary无密码403只证明早期RECENT门；有密码ordinary ACCESS_DENIED另验。保首fixture422及原deadline选早导致tail红，限定纠正仅续未过项；no生产改／旧绿重跑，所有owned app/PG已停，runtime窗已释放Good。只后端事实，不真人／actual client物理效果，D17仍未执行。

**V65交接追加**：13生产路径增量ZIP（本地证据，不随仓库分发）／重开核验receipt（本地证据，不随仓库分发），逐项匹配legacy freeze SHA和长度，含V64逐文件重放前置条件、英中legacy合同hash指针；只增量，不whole-tree／binary／私有状态，未知用户改动停。独立非空64→65／known-old恢复verdict（本地证据，不随仓库分发）／result（本地证据，不随仓库分发）／helper receipt（本地证据，不随仓库分发）：首Java0约10.6s，preV65 pendingNULL不backfill、ABSENThead8／新stamp8／exactconfirmed保留及24h key23505实证，无END/closure。PG21276 alive=false；不fullstartup／latestness／public竞态／实际native，D17未执行。

**V66 retry交接**：D13 verdict（本地证据，不随仓库分发）／exact identities（本地证据，不随仓库分发）／51成员helper-log receipt（本地证据，不随仓库分发）；V65短201／200无window红保留，final minimal snapshot1283files首次35CHECKJava0，旧extra-identifier compile未运行不算证据。四生产路径增量ZIP（本地证据，不随仓库分发）／5成员重开receipt（本地证据，不随仓库分发）匹配最终freeze及V65前置条件。独立65→66／known-old restore verdict（本地证据，不随仓库分发）／result（本地证据，不随仓库分发）／helper receipt（本地证据，不随仓库分发）首Java0约10.6s，仅原window不变／两列expiry回填／clear后floor保留／无RESULTticket／guard拒删除倒退；不startup/latestness或HTTP重启认证。所有owned资源已停，D17未执行。
