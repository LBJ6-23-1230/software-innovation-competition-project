# 青禾心伴 · QingHeXinBan

**青禾心伴——面向大学生的多场景智能穿戴健康陪伴系统**

“青禾”取青绿禾苗的意象，象征正在成长的大学生。“心伴”表达对日常身心感受的关注。从课间想出去透气，到自习时只想安静一会儿，学生可以选择适合自己的休息方式。

**0.2.1 双端复测版**　手表承担休息中的操作，手机用于路线试算和回顾。

- **课间计时** 手表选择「课间计时」使用 8 分钟净时长。可拒走，或在停稳后手动确认到达、折返和回座，再按余量选择静休。计时用实际经过时间，路线用示例成本，不提供实地导航。手表保留一轮快照。结束后可从首页「查看本轮」、填写或修改反馈，清除后可开始新一轮。
- **发送到手机** 结束后按需发送本轮摘要，在手机「回顾」查看。两端要安装相同签名的集成包并配对。未获回执可重试，删除后原记录不会被重发恢复。反馈和路线不发送。

- **手表** 打开「原地静休」，选 20 秒、1 分钟或 3 分钟。按实际经过时间倒数，可提前结束，到时等待确认。全程静默，无后台提醒，不写历史。
- **课间演示** 手表选择「课间演示」，手机从「今天」开始。两端各自回放同一条合成路线。路线页可比较 0、20、60、140 秒等待后的建议。
- **兼容性** Gradle 根项目为 QingHeXinBan。保留 Kotlin 命名空间与双端 applicationId `cn.songyixia.app`。使用同一签名可从 0.2.0 覆盖升级。

**新成员先看 [各角色上传步骤](CONTRIBUTING.md)** · [架构说明](docs/architecture.md) · [事件契约](contracts/v1/README.md) · [验收与测试](docs/testing.md)

**共享决策接入** · [手表、手机接入示例与状态图](docs/architecture.md#共享决策接入) · [模型说明与回放结果](docs/model.md) · [联调检查与回退](docs/testing.md#本次交付)

## 去哪里改、往哪里交

| 角色 | 个人工作分支 | 负责目录 | 下一项交付 |
|---|---|---|---|
| 总架构师 | [xzh](https://github.com/LBJ6-23-1230/software-innovation-competition-project/tree/xzh) | [core](core)、[contracts/v1](contracts/v1) | 共享规则、协议、集成与回归 |
| 手表端 | [team/wear](https://github.com/LBJ6-23-1230/software-innovation-competition-project/tree/team/wear) | [wear](wear) | 验证真表息屏、计时恢复与交互 |
| 手机与同步 | [team/mobile-sync](https://github.com/LBJ6-23-1230/software-innovation-competition-project/tree/team/mobile-sync) | [mobile](mobile)、[sync](sync) | 配对往返、断连与重试验收 |
| 验收与调研 | [team/research](https://github.com/LBJ6-23-1230/software-innovation-competition-project/tree/team/research) | [docs/research](docs/research) | 匿名试走汇总、通信矩阵和复测结果 |

完整克隆同一个仓库，只推自己的工作分支，向 main 发 PR。没有写权限可以 Fork。分支是协作约定，不是权限隔离。

## 界面预览（早期演示版）

| 手表首页 | 实时静休 | 到时确认 |
|---|---|---|
| ![原地静休和演示](docs/images/watch-home.png) | ![实时静休](docs/images/watch-live.png) | ![到时确认](docs/images/watch-due.png) |

[手机今天页](docs/images/today.png) · [路线试算](docs/images/route.png) · [回顾](docs/images/review.png) · [设置](docs/images/settings.png)

手表图来自 Wear OS 圆屏模拟器。手机图为相同系统镜像上运行手机 APK 的 780 × 1640 应用窗口截图，不代表手机实机或配对验证。

## 第一条验收流程

| 排队后 | 确认回座 | 静休结束 |
|---|---|---|
| ![建议折返](docs/images/return.png) | ![安静60秒](docs/images/rest.png) | ![休息结束](docs/images/finish.png) |

Wear OS 6 模拟器实际运行截图，合成数据，点击按钮推进时间。手机端从「今天」回放同一份样例，在「回顾」检查活动段。两端可独立运行，不要求账号、模型密钥或配对。

## 开发启动

1. Windows 在非系统盘的英文物理路径克隆。安装 Git、Android Studio、完整 JDK 21、Android SDK Platform 36 和 Build-Tools 36.0.0。设置 ANDROID_HOME，或由 Android Studio 生成 local.properties。
2. 打开包含 settings.gradle 的工程根目录，Gradle JVM 选 JBR 21。首次构建联网，版本见 [依赖清单](gradle/libs.versions.toml)。
3. 在工程根目录打开 PowerShell，执行下方命令。Linux 和 macOS 使用 ./gradlew。首次通过后可加 --offline。

```powershell
.\gradlew.bat --version
.\gradlew.bat verifyTeam
```

4. 选择 mobile 与 Android 手机（API 26+），或 wear 与 Wear OS 圆屏模拟器（API 30+，建议 API 36）。两端 applicationId 相同，请分别装到不同设备。
5. APK 位于对应模块的 build/outputs/apk/debug/。不提交密钥、构建缓存及 APK。

## 当前边界

- 共享 Kotlin 已接通时间规则、状态机、个人估时和偏好排序。默认关闭历史学习。散步使用合成样例，尚未提供实地推荐。
- 合成回放与手表摘要分别使用独立的 Room 库。删除某条手机摘要会清除时长、结果和接收时间，仅保留随机标识拦截重发。重开演示只重置合成库。
- 手表只在用户点击后尝试发送一次摘要，不持续传输轨迹。清除本轮将放弃尚未送达的摘要。真机配对与回执、后台提醒和实际佩戴体验仍待验证。

[MIT License](LICENSE)
