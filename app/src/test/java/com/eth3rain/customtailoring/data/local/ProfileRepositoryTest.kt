package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.UserProfile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProfileRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun file() = File(folder.root, "profile.json")

    private fun repository() = ProfileRepository(file(), AppJson)

    @Test
    fun `a profile starts out as the default`() = runTest {
        assertEquals(UserProfile(), repository().profile.value)
    }

    @Test
    fun `changes are visible right away and saved for the next launch`() = runTest {
        val repository = repository()

        repository.update { it.copy(nickname = "阿裁", sex = Sex.MALE, heightCm = 172.5) }

        assertEquals("阿裁", repository.profile.value.nickname)
        // 新实例只认文件：确认真的写进了磁盘
        assertEquals(UserProfile(nickname = "阿裁", sex = Sex.MALE, heightCm = 172.5), repository().current())
    }

    @Test
    fun `editing before the file was loaded does not wipe what was saved earlier`() = runTest {
        repository().update { it.copy(nickname = "阿裁", weightKg = 60.0) }

        val fresh = repository()
        fresh.update { it.copy(age = 31) }

        assertEquals(UserProfile(nickname = "阿裁", weightKg = 60.0, age = 31), fresh.current())
    }

    @Test
    fun `a profile file from an older version with unknown fields still loads`() = runTest {
        file().writeText("""{"nickname":"老用户","avatarUrl":"https://example.com/a.png"}""")

        assertEquals("老用户", repository().current().displayName)
    }
}
