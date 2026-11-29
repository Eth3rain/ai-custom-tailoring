package com.eth3rain.customtailoring.engine

import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.InferenceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineSelectorTest {

    private fun decide(
        mode: InferenceMode,
        localReady: Boolean = false,
        cloudReady: Boolean = false,
        demoAllowed: Boolean = true,
    ) = EngineSelector.decide(mode, localReady, cloudReady, demoAllowed)

    @Test
    fun `local mode uses the local engine when a model is installed`() {
        assertEquals(EngineDecision.UseLocal, decide(InferenceMode.LOCAL, localReady = true))
    }

    @Test
    fun `local mode falls back to demo when the model is missing and demo is allowed`() {
        assertEquals(EngineDecision.UseDemo, decide(InferenceMode.LOCAL, localReady = false))
    }

    @Test
    fun `local mode is rejected when the model is missing and demo is off`() {
        val decision = decide(InferenceMode.LOCAL, localReady = false, demoAllowed = false)
        assertTrue(decision is EngineDecision.Reject)
        assertEquals(EngineAction.DOWNLOAD_MODEL, (decision as EngineDecision.Reject).action)
    }

    @Test
    fun `cloud mode uses the cloud engine when the address is configured`() {
        assertEquals(EngineDecision.UseCloud, decide(InferenceMode.CLOUD, cloudReady = true))
    }

    @Test
    fun `cloud mode falls back to demo when nothing is configured`() {
        assertEquals(EngineDecision.UseDemo, decide(InferenceMode.CLOUD, cloudReady = false))
    }

    @Test
    fun `cloud mode is rejected when demo is off`() {
        val decision = decide(InferenceMode.CLOUD, cloudReady = false, demoAllowed = false)
        assertEquals(EngineAction.CONFIGURE_CLOUD, (decision as EngineDecision.Reject).action)
    }

    @Test
    fun `the user's choice between local and cloud is never overridden`() {
        // 选了云端但没配置：即使本地模型齐全，也不偷偷改用本地
        val cloudWithoutAddress = decide(InferenceMode.CLOUD, localReady = true, cloudReady = false, demoAllowed = false)
        assertEquals(EngineAction.CONFIGURE_CLOUD, (cloudWithoutAddress as EngineDecision.Reject).action)

        // 选了本地但没下载：即使云端已配置，也不偷偷改用云端
        val localWithoutModel = decide(InferenceMode.LOCAL, localReady = false, cloudReady = true, demoAllowed = false)
        assertEquals(EngineAction.DOWNLOAD_MODEL, (localWithoutModel as EngineDecision.Reject).action)
    }
}
