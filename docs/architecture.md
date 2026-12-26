# 模块边界与集成

```mermaid
flowchart LR
    W[wear 腕上交互] --> C[core 纯 Kotlin]
    M[mobile 手机回顾] --> C
    W --> S[sync 编解码与传输]
    M --> S
    S --> C
    V[contracts/v1 样例] --> S
    V --> T[本地测试]
```

- core 不读取系统时钟、网络和数据库。调用方只传入同一用户同一数据集的历史。UI 只展示返回结果。
- sync 是 Android 库，通过 assets 引用同一份 demo-01.json。Contract 负责编解码，Scenario 按时间运行共享状态机，逐字段核对事件。
- wear 和 mobile 都引用 core 和 sync，互不引用。统一 applicationId，独立 namespace。联调使用同一构建机和签名，不要传个人私钥。
- 根构建、共享字段及期望值由总架构师维护。改字段先补兼容样例，再让两端复核。

## 双端运行范围

Gradle 根工程 QingHeXinBan，显示名「青禾心伴」。wear 的「原地静休」只在本机单调时间域使用共享规则，不向 sync 发送事件。课间演示通过 Scenario 校验，手机通过 Room 重放有效事件前缀，进程重启后保留进度及删除标记。路线试算只在给定地标调整当前时间，不修改回放进度。展示时间按合成样例所在的 UTC+8 时区格式化。

## 0.2 课间计时与回顾

- 手表为单轮课间计时生成随机 UUID。使用开机计数和 elapsedRealtime 恢复单调时钟，进程重启后核对锚点。重启设备或时间漂移超限时不沿用进行中的旧计时。已结束轮次固定使用 lastMs，恢复结果时无需沿用旧计时锚点。反馈在第二题完成后一起保存，两题均跳过也会标记已保存。旧快照缺少标志时根据非空回答推断。待发事件和反馈仅保存在手表快照。
- 使用 [Wear OS RPC](https://developers.google.com/android/reference/com/google/android/gms/wearable/MessageClient.RpcService) 发送结束摘要。手机声明 qinghe_review_v2 能力，手表只在唯一可达节点上发起请求，8 秒未收到有效回执可手动重试。服务端提交成功才返回 COMMITTED。该流程不依赖手机页面处于前台。
- /v2/break-summary 采用 UTF-8 编码，字段为 UUID、散步秒数、静休秒数和结束枚举，以竖线分隔。时长是用户操作之间的时间，包含等候与等待确认。接收端不接受额外字段或超过一天的合计时长。回执为同一 UUID 和状态，以竖线分隔。同 ID 异内容返回 CONFLICT，删除后重发返回 DISCARDED。
- reviews.db 保存手表摘要，songyixia.db 只处理经过 Scenario 校验的 v1 合成事件。重置合成数据不影响手表摘要。静休计时、反馈与事件原文均不会自动上传。

## A1 共享课间预算

[BreakPlan](../core/src/main/kotlin/cn/songyixia/core/BreakPlan.kt) 的两个输入均为秒。总空档可选 300、600、900，预留可选 0、60、120。其他值会抛出 `IllegalArgumentException`。[单测](../core/src/test/kotlin/cn/songyixia/core/BreakPlanTest.kt) 覆盖九种组合和截止时间边界。

```kotlin
import cn.songyixia.core.BreakPlan

val plan = BreakPlan(totalSec = 600, reserveSec = 120)
// 预览显示 plan.netSec（480 秒）。用户点开始时再调用手表端入口。
vm.startSession(budgetSec = plan.netSec, reserveSec = plan.reserveSec)
```

`netSec` 已扣除预留。手表的 `startSession` 接收净时长，不能再扣一次。直接创建会话时，传入实际开始的毫秒时间戳计算 `plan.deadlineMs(startMs)`，溢出会抛出 `ArithmeticException`。恢复会话时沿用已保存的截止时间。

## 接真实客户端

1. 预设课间用 BreakPlan。已知下节课开始时间时用 BudgetPolicy.before，已知净时长时用 BudgetPolicy.net。创建 SessionState 时写入唯一会话号、原截止和当前截止。未验证路线传 null。当前路线结构支持中途地标和可选远端地标。
2. 固定样例可以调用 decide(state, nowMs)。正式页面调用同一控制器的 preview 与 dispatch。点击时传渲染时的 version，SessionController.dispatch 从 Clock 获取实际时刻。过期按钮和非法跳转返回错误。表端实现 SessionStore.commit，在同一事务比较版本、写快照与待发事件，异常时内存状态不推进。
3. 到时仅待确认，Home 才表示回座。ClockAnchor.restore 只在同次启动且墙钟偏差不超过 5 秒时复用，否则提示核对。开机标识与提醒取消由客户端实现。
4. sync 封装事件。手机先核对配对、删除、授权，再按序入库。实际 ACK 必须在事件、活动段和回顾投影全部提交后返回。待确认项重试不换 ID。
5. 替换界面里的 scenario.frames 时，用实际动作和 SessionController 驱动，不把按钮当作经过时间。无历史模式不要保留或传输个人记录。

## 可复算的算法

- B 为截止减当前时间的完整剩余秒，最少为零。B 小于返程 R 提示不足，B 严格大于继续成本 C 才能继续，其余折返。等待时间不重复扣除。
- 回座留出 10 秒操作时间，从 180、90、60、20 秒向下取档。直接原地休息可使用完整净空档。
- TravelEstimator 只取预测前同路线版本、同方向有效记录。扣除等待后取最近 20 条的 P80，按 n/(n+5) 加权个人用时，其余权重给参考值。
- PreferenceRanker 先过滤限制，明确意愿优先。放松与再做意愿分别平滑，权重 0.65 和 0.35。只有开启迁移时才使用最多一条等效跨场景意愿。
- 反馈 targetId 对应会话或明确指定的段。整次组合评价不能更新各单项。删除优先，修订取最高版本。启用个性化前需要真实授权和独立对照验证。

## 共享决策接入

[DecisionEngine](../core/src/main/kotlin/cn/songyixia/core/DecisionEngine.kt) 负责一次决策。[SessionController](../core/src/main/kotlin/cn/songyixia/core/SessionController.kt) 固定本次会话的数据范围，串行处理用户动作。[接入测试](../core/src/test/kotlin/cn/songyixia/core/EngineTest.kt) 给出了可运行的例子。旧的三参数构造函数继续使用固定参考。

### 手表端

```kotlin
// 以下是合成示例。正式接入时由仓库提供当前范围、不可变快照和事务实现。
val scope = HistoryScope("demo-a", "synthetic", 2)
val leg = Leg("demo-v1", "court", "study")
val rows = listOf(180, 190, 200, 210, 240).mapIndexed { i, t ->
    Observation(leg, i.toLong(), t)
}
val snapshot = HistorySnapshot(scope, Demo.start.deadlineMs, rows, learning = true)
val engine = DecisionEngine(scope) { snapshot }
val court = Demo.states[2]
val advice = engine.advise(court, court.lastMs)
check(advice.decision.returnSec == 200)
check(advice.estimates[leg]?.p80 == 210)
```

```kotlin
// 在同一串行工作线程持有一个 controller，界面保存 preview 返回的版本。
fun openSession(initial: SessionState, clock: Clock, store: SessionStore,
                scope: HistoryScope, latest: () -> HistorySnapshot?): SessionController =
    SessionController(initial, clock, DecisionEngine(scope, latest), store)

// 显示时用 controller.preview()。用户实际点击后才执行下方函数。
fun tap(controller: SessionController, rendered: Advice, action: Action): Transition =
    controller.dispatch(rendered.version, action)
```

- 每次渲染用 decision 展示时间和主动作。choices 最多两项，主动选择可传 preview(Activity.WALK)。明确意愿不能绕过起点、拒走、时间、封路和睡前限制。回座时 endFirst 仅改变按钮顺序，始终保留结束。
- 点击时重新读时钟、最新授权和路段记录。若返回 STALE 或 INVALID_ACTION，刷新页面，不能自动替用户再点。若 CLOCK_REVERSED，暂停旧提示并核对时钟。写入抛异常时控制器不会推进，读回已提交版本再决定是否重试。
- 收到重启或时钟变化时，先调用 engine.recover(state, anchor, wallMs, elapsedMs, bootId)。返回 null 时取消旧提醒并等待本人核对。成功也只刷新建议，不发事件。继续使用同次开机的单调时钟差，不能拿过期的墙钟补时。取消系统提醒由客户端执行。
- 路线更新、临时封路或起点变化时，客户端先冻结旧按钮，持久化最新限制并刷新控制器。会话中不得悄悄把原路线换成另一版本。未知地点调用 Lost，只有用户手动 Home 才能回座。
- 版本号是已接受的动作数。预览和时间流逝均不增加版本。共享规则保持 v1 七个事件字段不变，个性化参数只留在本地。

### 手机端与数据层

1. 从可信存储读本次会话所属的匿名账号、数据集与授权修订。独立核对当前权限和有效期，传入同一范围内、已去重的不可变快照。不要从待校验的缓存反推权限。关停、撤权、删除或读取失败时 latest 返回 null。切换账号或授权修订时重建控制器。
2. [TripProjection](../core/src/main/kotlin/cn/songyixia/core/TripProjection.kt) 只接收本地状态机生成、按 seq 排序且完整的已确认事件。正式接收外来包前仍需做来源验证和状态重放。每次按会话替换派生路段，禁止追加重复记录。漏报、绕路、试走异常需由上游标记并排除。未确认、超时与退出保留作独立统计，当前不参与学习。
3. 等候从上次地标确认或报告算起。行程投影从实际出发算到下一次确认，向上取整秒，已排除地标等待。T02 整次 470 秒，散步 410 秒，静休 60 秒。用于估时的两段为 160 和 190 秒。外部整段样本若含等待才传 waitSec。
4. 反馈每个 targetId 只保留一个有效修订。组合反馈用 WALK_THEN_REST，单段单独指定目标。删除时移除事件对应的学习记录、派生路段与快照，保留最小删除标记以拦截重放。core 不负责持久化或跨设备清除。

### 状态转换

```mermaid
stateDiagram-v2
    [*] --> READY
    READY --> RESTING: 原地静休
    READY --> OUTBOUND: 允许外出
    RESTING --> OUTBOUND: 首次原地静休未到时且往返可行
    OUTBOUND --> AT_POINT: 确认地标
    AT_POINT --> OUTBOUND: 可以继续
    AT_POINT --> RETURNING: 折返
    OUTBOUND --> RETURNING: 提前折返
    RETURNING --> HOME: 本人确认回座
    OUTBOUND --> HOME: 本人确认回座
    AT_POINT --> HOME: 本人确认回座
    HOME --> RESTING: 余量满足档位
    HOME --> FINISHED: 直接结束
    RESTING --> FINISHED: 本人结束
    FINISHED --> [*]
```

任意未结束阶段都允许 Exit。位置丢失进入 AT_POINT 且 point 为空，精确路线建议停用。静休到时仍在 RESTING，建议变为 AWAIT_CONFIRMATION。改截止保留原截止、变更原因及已用时间，延长须明确确认。提前截止会同时截短进行中的静休，后续延长截止不会自动重启它。
