package com.eth3rain.customtailoring.modelstore

import android.content.Context
import android.os.SystemClock
import com.eth3rain.customtailoring.domain.ModelFormat
import com.eth3rain.customtailoring.domain.ModelInfo
import com.eth3rain.customtailoring.domain.ModelState
import com.eth3rain.customtailoring.domain.ModelTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/** 已下载到本机的模型。 */
data class InstalledModel(
    val info: ModelInfo,
    val file: File,
    val sizeBytes: Long,
)

/**
 * 本地模型的文件管理：下载（支持断点续传和 SHA-256 校验）、暂停、删除、扫描。
 * 目录结构：files/models/<模型 id>/ 下的 model.onnx、meta.json，下载中的文件叫 download.part。
 */
class ModelStore(
    context: Context,
    private val client: OkHttpClient,
    private val json: Json,
    private val scope: CoroutineScope,
) {
    private val rootDir = File(context.filesDir, "models")

    private val _installed = MutableStateFlow<Map<String, InstalledModel>>(emptyMap())

    /** 已安装的模型，键为模型 id。 */
    val installed: StateFlow<Map<String, InstalledModel>> = _installed.asStateFlow()

    private val _progress = MutableStateFlow<Map<String, ModelState.Downloading>>(emptyMap())
    private val _paused = MutableStateFlow<Set<String>>(emptySet())
    private val _failures = MutableStateFlow<Map<String, String>>(emptyMap())

    /** 每个模型当前的状态，按 id 索引。 */
    val states: StateFlow<Map<String, ModelState>> = combine(_installed, _progress, _paused, _failures) {
        installed, progress, paused, failures ->
        val ids = installed.keys + progress.keys + paused + failures.keys
        ids.associateWith { id ->
            progress[id]
                ?: failures[id]?.let { ModelState.Failed(it) }
                ?: if (id in paused) ModelState.Paused
                else installed[id]?.let { ModelState.Installed(it.sizeBytes) }
                ?: ModelState.NotDownloaded
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    private val jobs = ConcurrentHashMap<String, Job>()
    private val calls = ConcurrentHashMap<String, Call>()

    init {
        scope.launch(Dispatchers.IO) { scan() }
    }

    fun dirOf(id: String): File = File(rootDir, id)

    fun modelFile(info: ModelInfo): File = File(dirOf(info.id), "model.${info.format.fileExtension}")

    /** 某个任务当前可用的本地模型；没有下载或文件丢失时为 null。 */
    fun installedFor(task: ModelTask): InstalledModel? =
        _installed.value.values.firstOrNull { it.info.task == task && it.file.exists() }

    fun totalInstalledBytes(): Long = _installed.value.values.sumOf { it.sizeBytes }

    /** 重新扫描模型目录，用于启动时和外部改动文件之后。 */
    suspend fun scan() {
        val found = withContext(Dispatchers.IO) {
            rootDir.listFiles { file -> file.isDirectory }
                .orEmpty()
                .mapNotNull { dir -> readInstalled(dir) }
        }
        _installed.value = found.associateBy { it.info.id }
    }

    private fun readInstalled(dir: File): InstalledModel? {
        val meta = File(dir, META_FILE)
        if (!meta.isFile) return null
        val info = runCatching { json.decodeFromString(ModelInfo.serializer(), meta.readText()) }.getOrNull()
            ?: return null
        val file = File(dir, "model.${info.format.fileExtension}")
        if (!file.isFile) return null
        return InstalledModel(info, file, file.length())
    }

    /** 开始或继续下载。重复调用没有副作用。 */
    fun download(info: ModelInfo) {
        if (jobs[info.id]?.isActive == true) return
        jobs[info.id] = scope.launch(Dispatchers.IO) {
            _failures.update { it - info.id }
            _paused.update { it - info.id }
            try {
                val installedModel = downloadToDisk(info)
                _installed.update { it + (info.id to installedModel) }
            } catch (e: CancellationException) {
                _paused.update { it + info.id }
                throw e
            } catch (e: Exception) {
                if (info.id !in _paused.value) {
                    _failures.update { it + (info.id to (e.message ?: "下载失败")) }
                }
            } finally {
                _progress.update { it - info.id }
                calls.remove(info.id)
            }
        }
    }

    /** 暂停下载，已下载的部分保留，下次从断点继续。 */
    fun pause(id: String) {
        _paused.update { it + id }
        jobs[id]?.cancel()
        calls[id]?.cancel()
    }

    /** 删除已下载的模型和未完成的下载。 */
    fun delete(id: String) {
        pause(id)
        _failures.update { it - id }
        _paused.update { it - id }
        dirOf(id).deleteRecursively()
        _installed.update { it - id }
    }

    private suspend fun downloadToDisk(info: ModelInfo): InstalledModel {
        val dir = dirOf(info.id).apply { mkdirs() }
        // 先写下 meta.json，下载中断后下次仍能知道这个目录属于哪个模型
        File(dir, META_FILE).writeText(json.encodeToString(ModelInfo.serializer(), info))

        val part = File(dir, PART_FILE)
        val target = modelFile(info)
        // 断点文件比整个模型还大，说明是残留的坏文件，从头下载
        if (part.exists() && info.sizeBytes > 0 && part.length() > info.sizeBytes) {
            part.delete()
        }

        val call = client.newCall(requestFor(info, part))
        calls[info.id] = call
        call.execute().use { response -> copyBody(response, info, part) }
        calls.remove(info.id)

        verifyChecksum(info, part)
        if (target.exists()) target.delete()
        check(part.renameTo(target)) { "无法写入模型文件" }
        return InstalledModel(info, target, target.length())
    }

    private fun requestFor(info: ModelInfo, part: File): Request =
        Request.Builder().url(info.downloadUrl).apply {
            if (part.isFile && part.length() > 0) header("Range", "bytes=${part.length()}-")
        }.build()

    /** 把响应体写到 part 文件，边写边更新进度。 */
    private suspend fun copyBody(response: Response, info: ModelInfo, part: File) {
        // 416：断点已经不小于文件长度，视为已经下完
        if (response.code == 416 && part.isFile && part.length() > 0) return
        if (!response.isSuccessful) throw IOException("服务器返回 HTTP ${response.code}")

        val body = response.body
        val resume = response.code == 206 && part.isFile
        if (!resume && part.exists()) part.delete()

        val total = when {
            resume && body.contentLength() >= 0 -> part.length() + body.contentLength()
            body.contentLength() >= 0 -> body.contentLength()
            else -> info.sizeBytes
        }
        var downloaded = if (resume) part.length() else 0L
        publishProgress(info, downloaded, total)

        FileOutputStream(part, resume).use { output ->
            val source = body.byteStream()
            val buffer = ByteArray(64 * 1024)
            var lastPublish = 0L
            while (true) {
                coroutineContext.ensureActive()
                val read = source.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                downloaded += read
                val now = SystemClock.elapsedRealtime()
                if (now - lastPublish >= 250) {
                    publishProgress(info, downloaded, total)
                    lastPublish = now
                }
            }
            output.flush()
        }
        publishProgress(info, downloaded, total)
    }

    private fun publishProgress(info: ModelInfo, downloaded: Long, total: Long) {
        _progress.update { it + (info.id to ModelState.Downloading(downloaded, total)) }
    }

    /** 校验 SHA-256；不一致时删除已下载的文件并报错。 */
    private suspend fun verifyChecksum(info: ModelInfo, part: File) {
        val expected = info.sha256.trim().lowercase()
        if (expected.isEmpty()) return
        val actual = withContext(Dispatchers.IO) { sha256Of(part) }
        if (!actual.equals(expected, ignoreCase = true)) {
            part.delete()
            throw IOException("文件校验失败，已删除，请重新下载")
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val META_FILE = "meta.json"
        const val PART_FILE = "download.part"
    }
}
