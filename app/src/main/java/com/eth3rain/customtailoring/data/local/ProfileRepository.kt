package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.domain.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File

/** 个人资料仓库。只有一份资料，存为应用私有目录下的 profile.json。 */
class ProfileRepository(
    profileFile: File,
    json: Json,
) {
    private val store = JsonFileStore(profileFile, UserProfile.serializer(), json) { UserProfile() }

    private val mutex = Mutex()

    private var loaded = false

    private val _profile = MutableStateFlow(UserProfile())

    val profile: StateFlow<UserProfile> = _profile.asStateFlow()

    /** 第一次读取时把文件载入内存；之后 [profile] 一直是最新值。 */
    suspend fun ensureLoaded() = mutex.withLock { loadIfNeeded() }

    suspend fun current(): UserProfile {
        ensureLoaded()
        return _profile.value
    }

    suspend fun update(transform: (UserProfile) -> UserProfile) = mutex.withLock {
        loadIfNeeded()
        val next = transform(_profile.value)
        store.write(next)
        _profile.value = next
    }

    private suspend fun loadIfNeeded() {
        if (loaded) return
        _profile.value = store.read()
        loaded = true
    }
}
