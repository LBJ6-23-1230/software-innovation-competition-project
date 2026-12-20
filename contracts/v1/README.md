# v1 事件契约

[联调输入](demo-01.json) · [独立期望值](expected.json) · [编解码](../../sync/src/main/kotlin/cn/songyixia/sync/Contract.kt) · [状态机](../../core/src/main/kotlin/cn/songyixia/core/Reducer.kt)

只读取 events，expected 只用于断言。当前 Contract 仅接受 synthetic。系统开发以外的个人数据不进入联调库。

| 字段 | 类型与约束 |
|---|---|
| schema / dataset | 整数 1 / 字符串 synthetic |
| sessionId / eventId | 非空字符串。测试 e01–e07 只属于 demo-01，实际重试保留原 eventId，不同会话不复用 |
| seq / rev | 正整数。seq 从 1 连续递增，rev 为事件内容修订，示例固定 1。状态的 version 是本次已接受操作数 |
| pairEpoch / consentRev | 配对代次与授权修订。测试固定 1 与 2 |
| atMs | UTC Unix 毫秒，允许同毫秒，以 seq 排序 |
| type / payload | 枚举与标量对象。elapsedSec 与 remainingSec 是非负整秒，非适用字段省略。反馈中 null 表示未答 |

| seq | 事件 | 动作后状态 | 余量 |
|---|---|---|---|
| 1 | WALK_STARTED | OUTBOUND | 480 |
| 2 | LANDMARK_CONFIRMED | AT_POINT，允许继续 | 320 |
| 3 | STILL_HERE | AT_POINT，建议折返 | 260 |
| 4 | RETURN_STARTED | RETURNING | 260 |
| 5 | RETURN_CONFIRMED | HOME | 70 |
| 6 | REST_STARTED | RESTING | 70 |
| 7 | SESSION_ENDED | FINISHED | 10 |

对应 1 次会话、散步 410 秒和安静 60 秒。e03 的等待 60 秒已计入散步。其他动作包括拒走、未知位置、继续下一段、明确改期和退出，见 Session.kt。非法操作不递增序号。

仅解码严格 JSON。RETURN_STARTED 的 point 限 court、shade 或 unknown，RETURN_CONFIRMED 的 routeVersion 不得为空白。

## 传输与错误

- 模拟通道通过 FakeTransport.receive 接受单条事件，正式适配器实现 Transport.send。ACK 示例为 `{"eventId":"e05","seq":5,"status":"COMMITTED"}`。
- COMMITTED 表示按序接受，原包重复仍回同样结果。GAP 暂存缺序事件，补齐并重试。OFFLINE 留队。CONFLICT 表示同 ID 异内容或同会话序号冲突，停止自动覆盖。DISCARDED 表示已删除或版本不符，不得重放复活。
- FakeTransport 在内存中模拟对账，不持久化。当前收件器不做完整的业务语义校验。真实数据接入前需做授权、逐事件状态校验及事务控制。
- 动作错误包括 STALE、CLOCK_REVERSED、FINISHED、INVALID_ACTION、NEED_CONFIRMATION 和 NO_BUDGET。状态不变，刷新界面后由用户重新选择。
- 不兼容修改新增 v2，并保留 v1 的解码及回归测试。
