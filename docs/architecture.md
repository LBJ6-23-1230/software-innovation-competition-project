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

## 接真实客户端

1. 总空档用 BudgetPolicy.before，净时间用 net。创建 SessionState 时写入唯一会话号、原截止和当前截止。未验证路线传 null。当前路线结构支持中途地标和可选远端地标。
2. 页面调用 decide(state, nowMs)。点击时传渲染时的 version，SessionController.dispatch 从 Clock 获取实际时刻。过期按钮和非法跳转返回错误。表端实现 SessionStore.commit，在同一事务比较版本、写快照与待发事件，异常时内存状态不推进。
3. 到时仅待确认，Home 才表示回座。ClockAnchor.restore 只在同次启动且墙钟偏差不超过 5 秒时复用，否则提示核对。开机标识与提醒取消由客户端实现。
4. sync 封装事件。手机先核对配对、删除、授权，再按序入库。实际 ACK 必须在事件、活动段和回顾投影全部提交后返回。待确认项重试不换 ID。
5. 替换界面里的 scenario.frames 时，用实际动作和 SessionController 驱动，不把按钮当作经过时间。无历史模式不要保留或传输个人记录。

## 可复算的算法

- B 为截止减当前时间的完整剩余秒，最少为零。B 小于返程 R 提示不足，B 严格大于继续成本 C 才能继续，其余折返。等待时间不重复扣除。
- 回座留出 10 秒操作时间，从 180、90、60、20 秒向下取档。直接原地休息可使用完整净空档。
- TravelEstimator 只取预测前同路线版本、同方向有效记录。扣除等待后取最近 20 条的 P80，按 n/(n+5) 加权个人用时，其余权重给参考值。
- PreferenceRanker 先过滤限制，明确意愿优先。放松与再做意愿分别平滑，权重 0.65 和 0.35。只有开启迁移时才使用最多一条等效跨场景意愿。
- 反馈 targetId 对应会话或明确指定的段。整次组合评价不能更新各单项。删除优先，修订取最高版本。启用个性化前需要真实授权和独立对照验证。
