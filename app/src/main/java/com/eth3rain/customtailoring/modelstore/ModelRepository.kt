package com.eth3rain.customtailoring.modelstore

import android.content.Context
import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.ModelEntry
import com.eth3rain.customtailoring.domain.ModelInfo
import com.eth3rain.customtailoring.domain.ModelState
import com.eth3rain.customtailoring.domain.ModelTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * 模型仓库：把「内置清单 + 服务器清单」和「本机的下载状态」合并成页面要用的列表。
 */
class ModelRepository(
    context: Context,
    private val client: OkHttpClient,
    private val json: Json,
    private val settings: SettingsRepository,
    scope: CoroutineScope,
) {
    val store = ModelStore(context, client, json, scope)

    private val _remote = MutableStateFlow<List<ModelInfo>>(emptyList())

    private val _registryError = MutableStateFlow<String?>(null)

    /** 服务器清单获取失败时的原因；为空表示没有出错。 */
    val registryError: StateFlow<String?> = _registryError.asStateFlow()

    /** 全部模型及其状态，同一 id 以服务器清单为准。 */
    val entries: StateFlow<List<ModelEntry>> = combine(_remote, store.states) { remote, states ->
        val infos = (remote.filter { it.id.isNotBlank() } + BuiltInModels.all).distinctBy { it.id }
        infos.map { ModelEntry(it, states[it.id] ?: ModelState.NotDownloaded) }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        scope.launch { refreshRegistry() }
    }

    /** 从设置里的「模型清单地址」拉取清单；地址为空时只用内置清单。 */
    suspend fun refreshRegistry() {
        val url = settings.settings.first().modelRegistryUrl
        if (url.isBlank()) {
            _remote.value = emptyList()
            _registryError.value = null
            return
        }
        try {
            val fetched = withContext(Dispatchers.IO) {
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val body = response.body.string()
                    json.decodeFromString(ListSerializer(ModelInfo.serializer()), body)
                }
            }
            _remote.value = fetched
            _registryError.value = null
        } catch (e: Exception) {
            _registryError.value = "模型清单获取失败：${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun installed(task: ModelTask): InstalledModel? = store.installedFor(task)

    fun totalInstalledBytes(): Long = store.totalInstalledBytes()

    fun download(info: ModelInfo) = store.download(info)

    fun pause(id: String) = store.pause(id)

    fun delete(id: String) = store.delete(id)
}
