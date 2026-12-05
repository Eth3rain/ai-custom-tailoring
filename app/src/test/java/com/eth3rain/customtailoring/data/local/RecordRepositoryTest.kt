package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.TailoringRecord
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 删除记录时，它用到的图片要一起清掉，别的记录还在用的要留下。 */
class RecordRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun repository(): Pair<RecordRepository, File> {
        val files = folder.newFolder("files")
        return RecordRepository(File(files, "records"), AppJson) to files
    }

    private fun File.image(name: String): String = File(this, name).apply { writeText("image") }.path

    @Test
    fun `deleting a record removes the images only it used, including those sent in the conversation`() = runTest {
        val (repository, files) = repository()
        val measured = files.image("measure.jpg")
        val shared = files.image("shared.jpg")
        val sketch = files.image("sketch.png")
        val reference = files.image("reference.jpg")
        val mine = TailoringRecord(
            id = "a",
            createdAt = 1,
            photoPaths = listOf(measured, shared),
            // 勾勒图记在制版结果里，参考图只出现在对话里
            pattern = FlowPattern(spec = PatternSpec(source = PatternSource.SKETCH, referencePhotoPaths = listOf(sketch)))
                .toPatternResult(),
            flow = FlowState(
                pattern = FlowPattern(spec = PatternSpec(source = PatternSource.SKETCH, referencePhotoPaths = listOf(sketch))),
                messages = listOf(
                    FlowMessage(1, FlowRole.USER, "这是我勾勒的款式", imagePaths = listOf(sketch)),
                    FlowMessage(2, FlowRole.USER, "就按照图片上的效果来", imagePaths = listOf(reference)),
                ),
            ),
        )
        val other = TailoringRecord(id = "b", createdAt = 2, photoPaths = listOf(shared))
        repository.save(mine)
        repository.save(other)

        repository.delete("a")

        assertFalse(File(measured).exists())
        assertFalse(File(sketch).exists())
        assertFalse(File(reference).exists())
        // 另一条记录还在用这张照片
        assertTrue(File(shared).exists())
        assertNull(repository.get("a"))
        assertNotNull(repository.get("b"))
    }

    @Test
    fun `deleting a record leaves files outside the app alone`() = runTest {
        val (repository, files) = repository()
        val outside = folder.newFile("outside.jpg").apply { writeText("keep") }
        val mine = TailoringRecord(
            id = "a",
            createdAt = 1,
            flow = FlowState(messages = listOf(FlowMessage(1, FlowRole.USER, "看看这张", imagePaths = listOf(outside.path)))),
        )
        repository.save(mine)

        repository.delete("a")

        assertTrue(outside.exists())
    }
}
