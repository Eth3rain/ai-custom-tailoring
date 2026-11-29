# AI 量体成衣 · Android 前端

AI 驱动的量体成衣项目的 Android 客户端。用户上传照片，由 AI 测量身体数据；
再按参考款式或由 AI 自主设计来制版；最后在按本人身材生成的三维人体上试穿。
支持本地模型（离线）和云端模型两种推理方式，并内置一个可接入 LLM Agent 的 AI 助手。

> 后端的模型、云端接口和 Agent 服务都还没有给出。前端已经把全部界面和流程做通，
> 没有真实模型和接口时用**演示引擎**走流程，界面会明确标出「演示结果」。
> 接入真实后端时只需要填写地址和模型清单，不需要改界面代码。

## 功能

| 模块 | 内容 |
|---|---|
| 工作台 | 三步流程入口与状态、推理方式切换（本地 / 云端）、最近记录 |
| AI 量体 | 拍摄指引 → 拍照或相册多选 → 辅助信息（性别、身高、体重、年龄）→ 分析进度 → 结果，可逐项微调或删除 |
| 智能制版 | 「AI 自主设计」（品类、风格、面料、版型、颜色、文字要求）或「参考款式示例」→ 生成 → 规格表、推荐尺码、制版说明、版型预览图 |
| 三维试穿 | 按身体数据生成的参数化人体，穿着制版得到的服装；正面 / 侧面 / 背面视角，旋转缩放，换色，显示测量标注，截图保存到相册 |
| 模型 | 本地 / 云端切换，模型下载（断点续传、SHA-256 校验、暂停、删除），推理通路自检 |
| 记录 | 每次量体与设计保存在本机，可回看、重命名、删除、继续制版或试穿 |
| 设置 | 主题、默认推理方式、演示模式、云端地址、模型清单地址、AI 助手配置、连接测试 |
| AI 助手 | 流式对话，按当前状态给出快捷提问；回复可带「操作卡片」，点击后跳转页面或切换推理方式 |

## 技术栈

- Kotlin 2.4.21、Jetpack Compose（BOM 2026.11.01，Material 3）、单 Activity + Navigation Compose
- AGP 9.4.1、Gradle 9.6.1、JDK 17 及以上（Android Studio 自带的 JBR 25 可用）、minSdk 26、compileSdk 37.1
- 三维：SceneView 4.76.0（Filament 1.81）
- 本地推理：ONNX Runtime Android 1.32.0
- 网络：OkHttp 5（REST + SSE 流式）；序列化：kotlinx.serialization
- 存储：DataStore（设置）+ JSON 文件（记录）；图片加载：Coil 3

单模块 `app`，按功能分包，手动依赖注入（`di/AppContainer.kt`），没有引入 Hilt 或 Room。

## 目录

```
app/src/main/java/com/eth3rain/customtailoring/
  domain/        数据模型与三个引擎接口（量体、制版、Agent）
  engine/        制版规格推算 PatternMath、引擎选择规则 EngineSelector / EngineRouter
  engine/local/  ONNX 本地引擎、张量工具、通路自检
  data/mock/     演示引擎
  data/remote/   云端引擎、连接测试
  data/local/    设置、记录、照片导入
  modelstore/    模型下载与清单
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

## 接入真实后端

### 1. 云端接口

在设置页填写「云端服务地址」，前端会请求：

| 接口 | 请求 | 响应 |
|---|---|---|
| `POST {base}/v1/measure` | multipart：`photos`（一到多张 jpg）+ `hints`（`MeasurementHints` 的 JSON） | `{"measurements": BodyMeasurements}` 或直接返回 `BodyMeasurements` |
| `POST {base}/v1/pattern` | 有参考图：multipart `photos` + `spec`；否则 JSON `{measurements, sex, spec}` | `{sizeSpec, suggestedSize, notes, previewImageUrl, garmentModelUrl}`，字段都可选 |

字段定义见 `data/remote/CloudApi.kt` 顶部的注释和 `domain/Models.kt`。
地址末尾带不带 `/v1` 都可以。调试包允许访问 `http://` 地址，正式包只允许 `https://`。

### 2. 本地模型

模型清单是一个 JSON 数组，每个元素的字段见 `domain/ModelInfo.kt`：

```json
{
  "id": "body-measure-v1", "task": "MEASUREMENT", "name": "人体测量模型", "version": "1.0",
  "sizeBytes": 52000000, "downloadUrl": "https://example.com/body-measure-v1.onnx",
  "sha256": "<模型文件的 sha256>",
  "format": "ONNX", "input": "IMAGE", "inputWidth": 256, "inputHeight": 384,
  "mean": [0.485, 0.456, 0.406], "std": [0.229, 0.224, 0.225], "layoutNCHW": true,
  "bindings": [{"index": 0, "element": 0, "measure": "HEIGHT", "multiplier": 1.0}]
}
```

- `task` 取 `MEASUREMENT`、`PATTERN` 或 `SELF_TEST`（只用于通路自检）。
- `input` 是 `IMAGE`（照片）或 `MEASUREMENTS`（身体数据向量，按 `MeasureId` 顺序，数值除以 100）。
- `bindings` 描述输出：第 `index` 个输出张量展平后第 `element` 个值，乘 `multiplier` 加 `offset` 得到 `measure` 对应的厘米数。
- 用户在设置页填写「模型清单地址」后，模型页会拉取清单；留空时使用 `modelstore/BuiltInModels.kt` 里的内置清单。
  **内置清单里两个模型的下载地址目前是空的**，等后端提供后填进去即可。

三维试穿的服装模型（GLB）约定：米制单位、y 轴向上、原点在脚底、面朝 +z。后端在制版接口里返回 `garmentModelUrl` 即可使用；没有模型时前端按品类生成一件服装外壳。

### 3. AI 助手

在设置页填写 OpenAI 兼容的服务地址、API Key 和模型名。前端请求 `POST {base}/chat/completions`（`stream: true`），
每次请求都会在系统提示里附上当前页面、推理方式和最近一条记录的进度。

如果希望助手的回答能带动应用操作，约定在回复的最末尾附加一个代码块：

````
```actions
[{"type":"NAVIGATE","target":"measure","label":"开始量体"}]
```
````

`type` 取 `NAVIGATE`（`target` 为 `home` / `measure` / `records` / `models` / `settings`）、
`SET_MODE`（`target` 为 `local` 或 `cloud`）或 `CONTINUE_RECORD`（`target` 为记录 id，留空表示最近一条）。
前端会把它们渲染成按钮；带 `"requiresConfirm": true` 的操作会先弹窗确认。协议实现在 `agent/` 目录。

### 4. 演示模式

设置页的「演示模式」打开时，所选引擎的条件不满足（本地模型未下载、云端地址未配置）会自动改用演示引擎，
界面标出「演示结果」。关闭后，条件不满足会直接提示并引导去下载模型或配置地址。
用户选的推理方式不会被悄悄改到另一种（本地 ↔ 云端之间不互相顶替）。

## 测试

```bash
./gradlew.bat testDebugUnitTest
```

覆盖人体尺寸经验公式、制版规格与尺码推算、引擎选择规则、Agent 操作协议解析、参数化人体与服装几何、张量展平等。

## 已知限制

- **中文路径**：工程路径含中文目录名。已加 `android.overridePathCheck=true`，并且 `gradle.properties` 里把构建进程的默认编码设为
  `COMPAT`（系统本地编码），否则单元测试会找不到类。把工程移到纯英文路径后这两项都可以去掉。
- **尚未验证的部分**：拍照（系统相机）和相册多选依赖系统界面，本次走查用的是直接注入的照片；
  云端接口和真实的 Agent 服务没有可用的后端，只验证了请求格式和错误提示；
  后端返回的 GLB 服装模型的朝向和比例需要实际联调。
- **正式包**：`assembleRelease` 生成的是已签名的包（需要本机有密钥库），只含 arm64-v8a，32 位手机装不了。
  混淆规则已在真机上验证过：用 `-PminifyDebug` 的混淆版调试包跑完了量体、制版、三维试穿和 AI 助手，
  签名后的正式包也装机检查过首页、拍摄指引、模型、设置和 AI 助手，但没有在正式包上走需要相册的完整流程。
- 界面文案为简体中文硬编码，没有做多语言资源。
