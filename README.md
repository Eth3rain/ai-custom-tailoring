# AI 量体成衣 · Android 前端

AI 驱动的量体成衣项目的 Android 客户端。用户上传照片，由 AI 测量身体数据；
再按参考款式或由 AI 自主设计来制版；最后在按本人身材生成的三维人体上试穿。
量体和制版全部由云端模型完成，手机上不需要下载模型；另内置一个可接入大模型的「使用向导」，帮用户学会使用软件。

> 后端的模型、云端接口和向导服务都还没有给出。前端已经把全部界面和流程做通，
> 没有真实模型和接口时用**演示引擎**走流程，界面会明确标出「演示结果」。
> 接入真实后端时只需要填写服务地址，不需要改界面代码。

## 功能

底部三个标签页：工作台、社区、我的。

| 模块 | 内容 |
|---|---|
| 工作台 | 三步流程入口与状态、最近记录 |
| 社区 | 信息流分「推荐」和「关注」两个栏目，顶上能搜索动态、话题和用户，热门话题可以直接点进去。可以发布动态（文字、最多九张配图、可选同意用作拍摄示例），给别人的动态点赞、评论、关注作者；点作者进入他人主页 |
| 我的 | 账户区，以及个人资料、我的动态、量体记录、设置的入口 |
| 我的动态 | 本人发布过的动态，可以修改文字、撤回拍摄示例授权、删除 |
| 账户 | 默认是本地账户，不注册也能使用全部功能；可以注册、登录、退出云端账户 |
| 个人资料 | 昵称、头像、性别、身高、体重、年龄、简介，改动即时保存；性别 / 身高 / 体重是量体必须确认的三项 |
| AI 量体 | 第一步把拍摄要点和选择照片放在同一页：上面的示例图可以左右滑动（第一页是示意图，后面是社区里授权用作拍摄示例的投稿照片），四条要点压成标签，点开看说明；下面选照片，正面全身照必选、侧面照可选、最多六张。点「下一步」先把照片交给合规检查（见「接入真实后端」第 2 节），全部通过才进入 确认信息（性别、身高、体重、年龄）→ 分析进度 → 结果，可逐项微调或删除 |
| 智能制版 | 「AI 自主设计」（品类、风格、面料、版型、颜色、文字要求）或「参考款式示例」→ 生成 → 规格表、推荐尺码、制版说明、版型预览图 |
| 三维试穿 | 按身体数据生成的参数化人体，穿着制版得到的服装；正面 / 侧面 / 背面视角，旋转缩放，换色，显示测量标注，截图保存到相册 |
| 记录 | 「我的」下的页面。每次量体与设计保存在本机，可回看、重命名、删除、继续制版或试穿 |
| 设置 | 「我的」下的页面。主题、演示模式、量体服务地址、使用向导配置、连接测试 |
| 使用向导 | 流式对话，按当前状态给出快捷提问；回复可带「操作卡片」，点击后跳转页面或继续上次的记录 |

## 技术栈

- Kotlin 2.4.21、Jetpack Compose（BOM 2026.11.01，Material 3）、单 Activity + Navigation Compose
- AGP 9.4.1、Gradle 9.6.1、JDK 17 及以上（Android Studio 自带的 JBR 25 可用）、minSdk 26、compileSdk 37.1
- 三维：SceneView 4.76.0（Filament 1.81）
- 网络：OkHttp 5（REST + SSE 流式）；序列化：kotlinx.serialization
- 存储：DataStore（设置）+ JSON 文件（记录、个人资料、账户、社区）；图片加载：Coil 3

单模块 `app`，按功能分包，手动依赖注入（`di/AppContainer.kt`），没有引入 Hilt 或 Room。

## 目录

```
app/src/main/java/com/eth3rain/customtailoring/
  domain/        数据模型与三个引擎接口（量体、制版、Agent）
  engine/        制版规格推算 PatternMath、引擎路由 EngineRouter
  data/mock/     演示引擎、演示账户、演示社区和演示配图
  data/remote/   云端引擎、账户接口、连接测试
  data/local/    设置、记录、个人资料、账户、社区、照片导入
  agent/         演示助手、OpenAI 兼容网关、操作协议解析
  render3d/      参数化人体、服装外壳、三维场景
  render/        版型预览图绘制
  ui/            各页面（Compose）
app/src/test/    JVM 单元测试
```

## 构建

### Android Studio

用 Android Studio（Rabbit 2 或更高）打开本目录，等待 Gradle 同步完成后直接 Run。
手机打开「开发者选项 → USB 调试」，小米等品牌还需要打开「USB 安装」。

### 命令行

```bash
# JAVA_HOME 指向 JDK 17+，例如 Android Studio 自带的 JBR
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" ./gradlew.bat assembleDebug
./gradlew.bat testDebugUnitTest
```

产物在 `app/build/outputs/apk/debug/app-debug.apk`。调试包只保留 arm64-v8a 架构。

`local.properties` 里的 SDK 路径由 Android Studio 生成，已在 `.gitignore` 中。

### 签名与发布

- **密钥库**：`keystore/tailoring-release.jks`，别名 `tailoring`；路径和密码写在根目录的 `keystore.properties`。
  这两个文件都不进仓库，**务必另外备份**。密钥丢了就无法给已安装的旧版本推升级，成员只能卸载重装。
- **打发行包**：`./gradlew.bat assembleRelease`，产物是 `app/build/outputs/apk/release/app-release.apk`
  （已签名、仅 arm64-v8a，约 49 MB）。没有 `keystore.properties` 时打出来的是未签名包。
- **发新版本的步骤**：
  1. 在 `app/build.gradle.kts` 里把 `versionCode` 加一，按需更新 `versionName`；
  2. 打包并装到真机上过一遍主要流程；
  3. 提交代码，打标签（如 `v0.1.1`），推送到远程；
  4. 在 Gitee 和 GitHub 仓库的「发行版」里选这个标签，填更新说明，上传 APK。
- **验证混淆**：`./gradlew.bat assembleDebug -PminifyDebug` 会打出一个走 release 混淆规则的调试包，
  可以像调试包一样用 `run-as` 注入测试数据，在真机上检查混淆后的行为。
- **调试包的签名**：本机有 `keystore.properties` 时，调试包也用发布密钥签名，可以直接覆盖安装手机上的正式包，
  不用卸载、不丢数据；没有密钥库的机器打出来的调试包用的是 SDK 的调试密钥。

## 接入真实后端

### 1. 云端接口

在设置页填写「量体服务地址」，前端会请求：

| 接口 | 请求 | 响应 |
|---|---|---|
| `POST {base}/v1/measure` | multipart：`photos`（一到多张 jpg）+ `hints`（`MeasurementHints` 的 JSON） | `{"measurements": BodyMeasurements}` 或直接返回 `BodyMeasurements` |
| `POST {base}/v1/pattern` | 有参考图：multipart `photos` + `spec`；否则 JSON `{measurements, sex, spec}` | `{sizeSpec, suggestedSize, notes, previewImageUrl, garmentModelUrl}`，字段都可选 |

字段定义见 `data/remote/CloudApi.kt` 顶部的注释和 `domain/Models.kt`。
地址末尾带不带 `/v1` 都可以。调试包允许访问 `http://` 地址，正式包只允许 `https://`。

### 2. 照片合规检查接口

量体第一步点「下一步」时，前端先把照片交给这个接口，判断它们是不是合格的全身人体照（而不是风景、半身、多人照之类）。
**全部通过才会进入下一步**；有不通过的留在本页，在对应照片下面标出原因，用户替换或移除后可以再试。
它和量体制版用的大模型是两个接口。同样用设置里的「量体服务地址」：

| 接口 | 请求 | 响应 |
|---|---|---|
| `POST {base}/v1/photos/review` | multipart：`photos`（一到多张 jpg，顺序和提交的一致） | `{"results":[{"index":0,"accepted":true,"reason":null}, ...]}` |

`results` 每一项对应一张照片：`index` 是序号（不写就按出现顺序算），`accepted` 是不是合格，`reason` 是不通过的原因，请写成给用户看的中文。
没有返回结论的照片按不通过处理。接口没有响应或返回的内容无法识别时，提示「检查没有完成」，同样不会进入下一步。

没有填写服务地址时，演示模式下用演示检查顶上：**全部放行，只拦下读不出来的文件**，界面上不会假装判断过照片内容。

### 3. 服装三维模型

三维试穿的服装模型（GLB）约定：米制单位、y 轴向上、原点在脚底、面朝 +z。后端在制版接口里返回 `garmentModelUrl` 即可使用；没有模型时前端按品类生成一件服装外壳。

### 4. 账户接口

默认是本地账户，资料和数据都保存在本机，不注册也能使用全部功能。
云端账户的地址同样用设置里的「量体服务地址」，前端请求：

| 接口 | 请求 | 响应 |
|---|---|---|
| `POST {base}/v1/account/register` | `{"nickname","email","password"}` | `{"accountId","nickname","email","token","createdAt"}` |
| `POST {base}/v1/account/login` | `{"email","password"}` | 同上 |
| `POST {base}/v1/account/logout` | 请求头 `Authorization: Bearer <token>`，空正文 | `204` |

出错时返回 4xx，正文是 `{"error": "给用户看的原因"}`（例如 409 邮箱已注册、401 邮箱或密码不对）。
没有填写服务地址时走演示实现：账户保存在本机的 `demo-accounts.json` 里，密码只存摘要，只用于体验流程。

### 5. 使用向导（应用内，独立配置）

在设置页填写 OpenAI 兼容的服务地址、API Key 和模型名。前端请求 `POST {base}/chat/completions`（`stream: true`），
每次请求都会在系统提示里附上当前页面和最近一条记录的进度。

如果希望向导的回答能带动应用操作，约定在回复的最末尾附加一个代码块：

````
```actions
[{"type":"NAVIGATE","target":"measure","label":"开始量体"}]
```
````

`type` 取 `NAVIGATE`（`target` 为 `home` / `community` / `search` / `me` / `records` / `settings` / `measure`）
或 `CONTINUE_RECORD`（`target` 为记录 id，留空表示最近一条）。
前端会把它们渲染成按钮；带 `"requiresConfirm": true` 的操作会先弹窗确认。
不认识的 `type` 只丢掉那一条，不影响同一块里的其他操作。协议实现在 `agent/` 目录。

### 6. 演示模式

设置页的「演示模式」打开时，没有填写量体服务地址会自动改用演示引擎，界面标出「演示结果」；
云端账户和社区的演示实现也保存在本机。关闭后，没有地址会直接提示并引导去设置页填写。

### 7. 社区（暂为本机演示实现）

社区的接口文档还没有给出，目前全部数据保存在本机，接口已经按真实服务的样子留好（`domain/Community.kt` 的 `CommunityRepository`）：

- 首次进入时写入五位演示用户和九条演示动态（带点赞数和几条评论）。演示配图是启动时用 Canvas 画出来的示意图（衣服平铺图、拍照姿势示意），不是真实照片。
- 本人发布的动态保存在 `files/community/community.json`，配图导入到 `files/community/`；点赞、评论、关注也保存在同一个文件里，都只在本机生效。
- 文字里的 `#话题`（也支持微博式的 `#话题#`）会被解析成话题标签；搜索按文字、话题、作者昵称匹配，不区分大小写，开头带 `#` 时只按话题找。
- **拍摄示例授权**：发布时勾选「同意用作拍摄示例」，这条动态的配图才会出现在量体第一步的拍摄示例里。
  授权条款的全文（`EXAMPLE_CONSENT_TEXT`）目前是**占位文案，上线前需要你们过目**。撤回授权或删除动态后，配图不再作为示例展示。
- 接入真实服务时，把 `LocalCommunityRepository` 换成网络实现即可，页面代码不用改。

## 测试

```bash
./gradlew.bat testDebugUnitTest
```

覆盖人体尺寸经验公式、制版规格与尺码推算、向导操作协议解析、参数化人体与服装几何、
个人资料与账户的输入检查和本机存储、社区的本机存储（发布、修改、删除、示例授权、点赞、评论、关注）、
搜索与话题的匹配规则、拍摄示例的挑选规则、照片检查结论的对齐与云端返回的解析、相对时间、数值输入框的同步规则等。

## 已知限制

- **中文路径**：工程路径含中文目录名。已加 `android.overridePathCheck=true`，并且 `gradle.properties` 里把构建进程的默认编码设为
  `COMPAT`（系统本地编码），否则单元测试会找不到类。把工程移到纯英文路径后这两项都可以去掉。
- **尚未验证的部分**：拍照（系统相机）和相册多选依赖系统界面，本次走查用的是直接注入的照片；
  云端接口和真实的 Agent 服务没有可用的后端，只验证了请求格式和错误提示；
  后端返回的 GLB 服装模型的朝向和比例需要实际联调。
- **正式包**：`assembleRelease` 生成的是已签名的包（需要本机有密钥库），只含 arm64-v8a，32 位手机装不了。
  混淆规则已在真机上验证过：用 `-PminifyDebug` 的混淆版调试包跑完了量体、制版、三维试穿和 AI 助手，
  签名后的正式包也装机检查过首页、拍摄指引、设置和 AI 助手，但没有在正式包上走需要相册的完整流程。
- 界面文案为简体中文硬编码，没有做多语言资源。
