# 松一下 · SongYiXia

大学生空档散步与离屏短休。课间休息共用一个截止时间，在中庭排队后重算折返建议，回座后用剩余时间接一段静休。

**新成员先看 [各角色上传步骤](CONTRIBUTING.md)** · [架构说明](docs/architecture.md) · [事件契约](contracts/v1/README.md) · [验收与测试](docs/testing.md)

**共享决策接入** · [手表、手机接入示例与状态图](docs/architecture.md#共享决策接入) · [模型说明与回放结果](docs/model.md) · [联调检查与回退](docs/testing.md#本次交付)

## 去哪里改、往哪里交

| 角色 | 个人工作分支 | 负责目录 | 下一项交付 |
|---|---|---|---|
| 总架构师 | [xzh](https://github.com/LBJ6-23-1230/software-innovation-competition-project/tree/xzh) | [core](core)、[contracts/v1](contracts/v1) | 共享规则、协议、集成与回归 |
| 手表端 | [team/wear](https://github.com/LBJ6-23-1230/software-innovation-competition-project/tree/team/wear) | [wear](wear) | 接入真实计时、手动确认和离线快照 |
| 手机与同步 | [team/mobile-sync](https://github.com/LBJ6-23-1230/software-innovation-competition-project/tree/team/mobile-sync) | [mobile](mobile)、[sync](sync) | 事务入库、删除与配对联调 |
| 验收与调研 | [team/research](https://github.com/LBJ6-23-1230/software-innovation-competition-project/tree/team/research) | [docs/research](docs/research) | 匿名试走汇总、通信矩阵和复测结果 |

完整克隆同一个仓库，只推自己的工作分支，向 main 发 PR。没有写权限可以 Fork。分支是协作约定，不是权限隔离。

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

- 共享 Kotlin 已接通时间规则、状态机、个人估时和偏好排序。默认关闭历史学习。两端入口走固定样例，未接入实时推荐。
- 手机端提供四页联调入口、内存收件器和 Room 表结构起点。回放还不持久化，重启会重置。
- 真实通信、离线持久化、后台提醒、真表佩戴体验仍需开发和验证。没有实测时请标明模拟或未验证。

[MIT License](LICENSE)
