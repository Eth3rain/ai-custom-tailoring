package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.serializer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JsonFileStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun file() = File(folder.root, "value.json")

    private fun store() = JsonFileStore(file(), String.serializer(), AppJson) { "default" }

    @Test
    fun `a value survives writing and reading back`() = runTest {
        val store = store()

        store.write("hello")

        assertEquals("hello", store.read())
    }

    @Test
    fun `a later write replaces the earlier value`() = runTest {
        val store = store()
        store.write("first")
        store.write("second")

        assertEquals("second", store.read())
    }

    @Test
    fun `a missing file gives the default`() = runTest {
        assertEquals("default", store().read())
    }

    @Test
    fun `a damaged file gives the default instead of crashing`() = runTest {
        file().writeText("{not json")

        assertEquals("default", store().read())
    }
}
