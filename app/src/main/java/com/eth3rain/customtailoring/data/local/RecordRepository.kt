package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.domain.TailoringRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * 记录仓库。每条记录存为一个 JSON 文件，保存在应用私有目录 records/ 下。
 * 数据量很小，直接全量驻留内存，写入时先写临时文件再改名。
 */
class RecordRepository(
    recordsDir: File,
    private val json: Json,
) {
    private val dir = recordsDir.apply { mkdirs() }

    /** 应用私有根目录，删除照片时只允许删这个目录下的文件。 */
    private val filesRootPath: String = dir.parentFile?.canonicalPath ?: dir.canonicalPath

    private val mutex = Mutex()

    private val _records = MutableStateFlow<List<TailoringRecord>>(emptyList())

    /** 按更新时间倒序。 */
    val records: StateFlow<List<TailoringRecord>> = _records.asStateFlow()

    private var loaded = false

    private val serializer = TailoringRecord.serializer()

    suspend fun ensureLoaded() {
        mutex.withLock {
            if (!loaded) {
                _records.value = dir.listFiles { f -> f.isFile && f.extension == "json" }
                    .orEmpty()
                    .mapNotNull { file ->
                        runCatching { json.decodeFromString(serializer, file.readText()) }.getOrNull()
                    }
                    .sortedByDescending { it.updatedAt }
                loaded = true
            }
        }
    }

    suspend fun get(id: String): TailoringRecord? {
        ensureLoaded()
        return _records.value.firstOrNull { it.id == id }
    }

    suspend fun latest(): TailoringRecord? {
        ensureLoaded()
        return _records.value.firstOrNull()
    }

    /** 新建一条空记录。 */
    suspend fun create(): TailoringRecord {
        val now = System.currentTimeMillis()
        return save(TailoringRecord(id = UUID.randomUUID().toString(), createdAt = now))
    }

    suspend fun save(record: TailoringRecord): TailoringRecord {
        val stamped = record.copy(updatedAt = System.currentTimeMillis())
        mutex.withLock {
            writeLocked(stamped)
            _records.value = (_records.value.filterNot { it.id == stamped.id } + stamped)
                .sortedByDescending { it.updatedAt }
        }
        return stamped
    }

    suspend fun rename(id: String, name: String) {
        get(id)?.let { save(it.copy(name = name.trim())) }
    }

    /** 删除记录及其引用的照片文件。 */
    suspend fun delete(id: String) {
        mutex.withLock {
            val target = _records.value.firstOrNull { it.id == id }
            if (target != null) {
                val paths = target.photoPaths + target.pattern?.spec?.referencePhotoPaths.orEmpty()
                val stillUsed = _records.value.filter { it.id != id }
                    .flatMap { it.photoPaths + it.pattern?.spec?.referencePhotoPaths.orEmpty() }
                    .toSet()
                paths.filter { it !in stillUsed }.forEach(::deletePrivateFile)
            }
            dir.resolve("$id.json").delete()
            _records.value = _records.value.filterNot { it.id == id }
        }
    }

    private fun deletePrivateFile(path: String) {
        runCatching {
            File(path).takeIf { it.canonicalPath.startsWith(filesRootPath) }?.delete()
        }
    }

    private fun writeLocked(record: TailoringRecord) {
        val target = dir.resolve("${record.id}.json")
        val tmp = dir.resolve("${record.id}.json.tmp")
        tmp.writeText(json.encodeToString(serializer, record))
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) tmp.delete()
        }
    }
}
