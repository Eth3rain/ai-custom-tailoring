package com.eth3rain.customtailoring.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 一个 JSON 文件承载的一份数据（个人资料、登录状态等）。
 * 写入时先写临时文件再改名，不会因为中途退出留下半个文件。
 */
class JsonFileStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val json: Json,
    private val default: () -> T,
) {
    private val mutex = Mutex()

    /** 读出文件内容；文件不存在或已经损坏时返回默认值。 */
    suspend fun read(): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching { json.decodeFromString(serializer, file.readText()) }.getOrElse { default() }
        }
    }

    suspend fun write(value: T) = withContext(Dispatchers.IO) {
        mutex.withLock {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(serializer, value))
            if (!tmp.renameTo(file)) {
                file.delete()
                if (!tmp.renameTo(file)) tmp.delete()
            }
        }
    }
}
