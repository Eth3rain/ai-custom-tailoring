package com.eth3rain.customtailoring.di

import android.app.Application
import android.content.Context
import com.eth3rain.customtailoring.agent.AgentRouter
import com.eth3rain.customtailoring.agent.DemoAgentGateway
import com.eth3rain.customtailoring.agent.OpenAiAgentGateway
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.data.local.RecordRepository
import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.data.mock.MockMeasurementEngine
import com.eth3rain.customtailoring.data.mock.MockPatternEngine
import com.eth3rain.customtailoring.data.remote.CloudApi
import com.eth3rain.customtailoring.data.remote.CloudMeasurementEngine
import com.eth3rain.customtailoring.data.remote.CloudPatternEngine
import com.eth3rain.customtailoring.data.remote.ConnectionTester
import com.eth3rain.customtailoring.domain.ModelTask
import com.eth3rain.customtailoring.engine.EngineRouter
import com.eth3rain.customtailoring.engine.local.OnnxMeasurementEngine
import com.eth3rain.customtailoring.engine.local.OnnxPatternEngine
import com.eth3rain.customtailoring.modelstore.ModelRepository
import com.eth3rain.customtailoring.render.PatternPreviewRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** 手动依赖容器，生命周期与 Application 一致。 */
class AppContainer(app: Application) {

    /** 应用级 Context，保存截图等需要 Context 的地方使用。 */
    val appContext: Context = app.applicationContext

    /** 比页面生命周期更长的协程作用域，用于模型下载等后台任务。 */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    /** 全应用共用的 HTTP 客户端。 */
    val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    val settings = SettingsRepository(app)

    val records = RecordRepository(File(app.filesDir, "records"), json)

    val photos = PhotoStore(app, File(app.filesDir, "photos"))

    val models = ModelRepository(app, http, json, settings, appScope)

    val connectionTester = ConnectionTester(http)

    private val previewsDir = File(app.filesDir, "previews")

    private val cloudDownloadsDir = File(app.filesDir, "cloud")

    private val cloudApi = CloudApi(http, json)

    private val demoMeasurement = MockMeasurementEngine()

    private val demoPattern = MockPatternEngine(PatternPreviewRenderer(previewsDir))

    private val cloudMeasurement = CloudMeasurementEngine(cloudApi) { settings.settings.first().cloudBaseUrl }

    private val cloudPattern = CloudPatternEngine(
        cloudApi,
        { settings.settings.first().cloudBaseUrl },
        cloudDownloadsDir,
    )

    private val localMeasurement = OnnxMeasurementEngine(models)

    private val localPattern = OnnxPatternEngine(models, previewsDir)

    /** 量体和制版引擎的选择入口。 */
    val engines = EngineRouter(
        settings = settings,
        dependencies = EngineRouter.Dependencies(
            localMeasurement = { localMeasurement.takeIf { models.installed(ModelTask.MEASUREMENT) != null } },
            localPattern = { localPattern.takeIf { models.installed(ModelTask.PATTERN) != null } },
            cloudMeasurement = cloudMeasurement,
            cloudPattern = cloudPattern,
            demoMeasurement = demoMeasurement,
            demoPattern = demoPattern,
        ),
    )

    /** AI 助手的选择入口。 */
    val agent = AgentRouter(
        settings = settings,
        cloud = OpenAiAgentGateway(http, json, settings),
        demo = DemoAgentGateway(),
    )
}
