package com.eth3rain.customtailoring.di

import android.app.Application
import android.content.Context
import com.eth3rain.customtailoring.agent.AgentRouter
import com.eth3rain.customtailoring.agent.DemoAgentGateway
import com.eth3rain.customtailoring.agent.OpenAiAgentGateway
import com.eth3rain.customtailoring.data.local.AccountRepository
import com.eth3rain.customtailoring.data.local.LocalCommunityRepository
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.data.local.ProfileRepository
import com.eth3rain.customtailoring.data.local.RecordRepository
import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.data.mock.MockMeasurementEngine
import com.eth3rain.customtailoring.data.mock.CommunityDemoImages
import com.eth3rain.customtailoring.data.mock.DemoAccountApi
import com.eth3rain.customtailoring.data.mock.DemoPhotoReviewer
import com.eth3rain.customtailoring.data.mock.MockPatternEngine
import com.eth3rain.customtailoring.data.remote.AccountApiRouter
import com.eth3rain.customtailoring.data.remote.CloudApi
import com.eth3rain.customtailoring.data.remote.CloudMeasurementEngine
import com.eth3rain.customtailoring.data.remote.CloudPatternEngine
import com.eth3rain.customtailoring.data.remote.ConnectionTester
import com.eth3rain.customtailoring.data.remote.HttpAccountApi
import com.eth3rain.customtailoring.data.remote.HttpPhotoReviewer
import com.eth3rain.customtailoring.engine.EngineRouter
import com.eth3rain.customtailoring.engine.PhotoReviewRouter
import com.eth3rain.customtailoring.render.PatternPreviewRenderer
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** 手动依赖容器，生命周期与 Application 一致。 */
class AppContainer(app: Application) {

    /** 应用级 Context，保存截图等需要 Context 的地方使用。 */
    val appContext: Context = app.applicationContext

    val json = AppJson

    /** 全应用共用的 HTTP 客户端。 */
    val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    val settings = SettingsRepository(app)

    val records = RecordRepository(File(app.filesDir, "records"), json)

    val photos = PhotoStore(app, File(app.filesDir, "photos"))

    /** 个人资料。 */
    val profile = ProfileRepository(File(app.filesDir, "profile.json"), json)

    private val accountApi = AccountApiRouter(
        settings = settings,
        cloud = HttpAccountApi(http, json) { settings.settings.first().cloudBaseUrl },
        demo = DemoAccountApi(File(app.filesDir, "demo-accounts.json"), json),
    )

    private val communityDir = File(app.filesDir, "community")

    /** 社区动态的配图单独存放，不和量体记录的照片混在一起。 */
    val postPhotos = PhotoStore(app, communityDir)

    /** 社区数据。后端接口给出之前只有本机实现。 */
    val community = LocalCommunityRepository(
        communityFile = File(communityDir, "community.json"),
        json = json,
        deleteImage = postPhotos::delete,
        demoImages = { CommunityDemoImages.generate(File(communityDir, "demo")) },
    )

    /** 账户：默认是本地账户，注册云端账户后保存登录状态。 */
    val account = AccountRepository(File(app.filesDir, "account.json"), json, accountApi) { accountApi.usesDemo() }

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

    /** 量体和制版引擎的选择入口。 */
    val engines = EngineRouter(
        settings = settings,
        dependencies = EngineRouter.Dependencies(
            cloudMeasurement = cloudMeasurement,
            cloudPattern = cloudPattern,
            demoMeasurement = demoMeasurement,
            demoPattern = demoPattern,
        ),
    )

    /** 照片合规检查的选择入口：点「下一步」时先过这一道。 */
    val photoReviews = PhotoReviewRouter(
        settings = settings,
        cloud = HttpPhotoReviewer(cloudApi) { settings.settings.first().cloudBaseUrl },
        demo = DemoPhotoReviewer(),
    )

    /** 使用向导（接入的大模型）的选择入口。 */
    val agent = AgentRouter(
        settings = settings,
        cloud = OpenAiAgentGateway(http, json, settings),
        demo = DemoAgentGateway(),
    )
}
