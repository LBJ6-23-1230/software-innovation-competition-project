# 团队上传与合并

每个成员克隆一次完整工程，在自己的分支改对应目录。手机与手表要共享模块和样例，不能单拷贝一个子目录作为独立 Android 工程。自己的电脑已有改动时先做本地备份，另找空目录克隆，只把改动的源文件放到相应位置。

## 第一次拿代码

先登录 GitHub。能克隆公开仓库不代表有写权限。仓库所有者在 [Settings → Collaborators](https://github.com/LBJ6-23-1230/software-innovation-competition-project/settings/access) 邀请协作者，成员接受邀请后才能直接推送对应分支。未经授权也可采用下方 Fork 流程。

在 Windows PowerShell 进入非系统盘的英文目录，如 `E:\Dev`。下面的克隆只执行一次，已克隆的人在仓库根目录从 `git fetch origin` 开始。

```powershell
git clone https://github.com/LBJ6-23-1230/software-innovation-competition-project.git SongYiXia
cd SongYiXia
git remote -v
git fetch origin
git status -sb
```

首次提交前用 `git config user.name` 和 `git config user.email` 核对身份。公开仓库建议使用自己 GitHub 设置中提供的 noreply 邮箱。只改本仓库时不加 --global。不要使用别人的账号、访问令牌或调试密钥。

## 选自己的段落执行

先确认当前没有未保存的改动。第一次切换时 Git 会从对应远程分支建立跟踪。分支已在本地存在时同一命令会直接切换。每次开工先同步自己的远程分支和主线。遇到冲突或报错先停下，不要继续粘贴后续命令。

### 总架构师 · team/core

```powershell
git fetch origin
git switch team/core
git pull --ff-only origin team/core
git merge origin/main
git status -sb
```

完成修改后执行以下检查。在正式工程根目录运行 Gradle。

```powershell
.\gradlew.bat :core:test :sync:testDebugUnitTest
git add -- core contracts docs/architecture.md
git diff --cached --stat
git diff --cached --check
git diff --cached
```

确认差异符合这次任务后提交。把示例消息换成实际任务和改动。`git diff` 占满终端时按 q 退出。

```powershell
git commit -m "A2 完善截止时间边界测试"
git push -u origin team/core
```

[比较此分支与 main，创建 PR](https://github.com/LBJ6-23-1230/software-innovation-competition-project/compare/main...team/core?expand=1)

### 手表端 · team/wear

```powershell
git fetch origin
git switch team/wear
git pull --ff-only origin team/wear
git merge origin/main
git status -sb
```

完成修改后执行以下检查。在正式工程根目录运行 Gradle。

```powershell
.\gradlew.bat :wear:testDebugUnitTest :wear:assembleDebug
git add -- wear
git diff --cached --stat
git diff --cached --check
git diff --cached
```

确认差异符合这次任务后提交。把示例消息换成实际任务和改动。`git diff` 占满终端时按 q 退出。

```powershell
git commit -m "B2 完善腕上回座与静休交互"
git push -u origin team/wear
```

[比较此分支与 main，创建 PR](https://github.com/LBJ6-23-1230/software-innovation-competition-project/compare/main...team/wear?expand=1)

### 手机与同步 · team/mobile-sync

```powershell
git fetch origin
git switch team/mobile-sync
git pull --ff-only origin team/mobile-sync
git merge origin/main
git status -sb
```

完成修改后执行以下检查。在正式工程根目录运行 Gradle。

```powershell
.\gradlew.bat :mobile:testDebugUnitTest :sync:testDebugUnitTest :mobile:assembleDebug
git add -- mobile sync
git diff --cached --stat
git diff --cached --check
git diff --cached
```

确认差异符合这次任务后提交。把示例消息换成实际任务和改动。`git diff` 占满终端时按 q 退出。

```powershell
git commit -m "C2 接入本地回顾与事件存储"
git push -u origin team/mobile-sync
```

[比较此分支与 main，创建 PR](https://github.com/LBJ6-23-1230/software-innovation-competition-project/compare/main...team/mobile-sync?expand=1)

### 验收与调研 · team/research

```powershell
git fetch origin
git switch team/research
git pull --ff-only origin team/research
git merge origin/main
git status -sb
```

完成修改后执行以下检查。只改匿名 Markdown 和 CSV 时无需安装 Android Studio。检查表格中的人数、设备代号和证据链接。

```powershell
git add -- docs/research
git diff --cached --stat
git diff --cached --check
git diff --cached
```

确认差异符合这次任务后提交。把示例消息换成实际任务和改动。`git diff` 占满终端时按 q 退出。

```powershell
git commit -m "D2 更新匿名试走与验收结论"
git push -u origin team/research
```

[比较此分支与 main，创建 PR](https://github.com/LBJ6-23-1230/software-innovation-competition-project/compare/main...team/research?expand=1)

## 推送之后

1. 点对应的比较链接。确认 base 为 `main`，compare 为自己的分支，打开 Files changed 检查范围。两个分支没有差异时无需创建 PR。
2. 写清任务编号、做了什么、测试结果和未验证项。代码改动由架构负责人检查，共享协议改动让两端一起检查。提交后可在同一分支继续提交，PR 会更新。
3. 主线合并前看自动检查和复核意见。长期角色分支建议选择 Create a merge commit，合并后保留分支，下一轮重复同步步骤。不要擅自强推或删除公共分支。
4. 只有提交到自己的分支不会自动更新 main。PR 合并后，在干净的工作区执行 `git fetch origin` 和 `git merge origin/main`。

## 不熟悉 Git 的验收成员

用 GitHub 网页切到 [team/research](https://github.com/LBJ6-23-1230/software-innovation-competition-project/tree/team/research/docs/research)，在 docs/research 中新建本次记录，例如 `D2-route-summary.md`，或编辑已有汇总。提交时确认到 team/research，随后按上面步骤创建 PR。只提交去标识化汇总。原始问卷、人员名单和真实位置不上传。

## 无写权限或需要自己的仓库

在仓库页点 Fork，克隆自己账号下的副本。以手表为例，首次在自己副本的新克隆里执行以下命令，其他成员把分支名换成自己的。

```powershell
git remote add upstream https://github.com/LBJ6-23-1230/software-innovation-competition-project.git
git fetch upstream
git switch -c team/wear upstream/main
```

改完后按本页对应角色检查、提交，用 `git push -u origin team/wear` 推到自己 Fork。到上游仓库的 Pull requests → New pull request → compare across forks，选择上游 main 和自己副本的分支。下次同步主线用 `git fetch upstream`、`git merge upstream/main`。如果已经配置 upstream 就不用重复添加。

## 常见问题

| 现象 | 处理 |
|---|---|
| 403 或 Permission denied | 核对登录账号、邀请和 origin 地址。无法直推时按 Fork 流程操作。 |
| 非快进或远程有更新 | 先保存工作，执行 git fetch origin，再合并自己的 origin/team/对应分支。不要强推。 |
| 合并冲突 | 用 git status 找出文件，逐块决定保留内容，删除冲突标记，测试后只暂存已解决文件并提交。无法确定时请模块负责人一起看。 |
| 误暂存无关文件 | 用 git restore --staged -- 文件路径，仅撤销暂存。 |
| 看到密钥或真实用户数据 | 停止上传，移出提交范围。如果已泄露，先通知维护人并撤换凭据。 |
| 代码正确但 Windows 构建失败 | 用英文物理路径重新克隆，核对 JDK、SDK、网络和 Gradle Wrapper。 |
| PR 看不到变化 | 对比 git log -1 与 GitHub 分支最新提交，确认已 push 到正确仓库和分支。 |

详细操作见 [GitHub 创建拉取请求文档](https://docs.github.com/en/pull-requests/how-tos/create-pull-requests/creating-a-pull-request)。
