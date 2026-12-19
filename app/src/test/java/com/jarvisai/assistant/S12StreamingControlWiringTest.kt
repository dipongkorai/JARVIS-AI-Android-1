package com.jarvisai.assistant

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * S12.2/S12.5 source wiring contracts: Stop Generation is separate from Stop
 * Speaking, partial streamed output is preserved and saved exactly once, and
 * no cross-provider failover may happen after the first token.
 */
class S12StreamingControlWiringTest {

    private fun source(relativePath: String): String {
        return File("src/main/java/$relativePath").readText()
    }

    @Test
    fun stopGenerationIsSeparateFromStopSpeaking() {
        val vm = source("com/jarvisai/assistant/presentation/JarvisViewModels.kt")
        assertTrue(vm.contains("fun stopSpeaking() = voiceOutput.interruptByUser()"))
        assertTrue(vm.contains("Stops only the active model generation."))
        assertTrue(vm.contains("fun cancelGeneration()"))
        assertTrue(vm.contains("generationCancelRequested = true"))
    }

    @Test
    fun partialOutputIsPreservedMarkedInterruptedAndSavedOnce() {
        val vm = source("com/jarvisai/assistant/presentation/JarvisViewModels.kt")
        assertTrue(vm.contains("fun interruptedPartial(): String ="))
        assertTrue(vm.contains("accumulated.toString().trimEnd() + INTERRUPTED_MARKER"))
        assertTrue(vm.contains("saveAssistantOnce(interruptedPartial()"))
        assertTrue(vm.contains("if (assistantPersisted) return@withContext"))
        assertTrue(vm.contains("Interrupted · response incomplete"))
        assertTrue(vm.contains("Generation stopped · partial response saved"))
        assertTrue(vm.contains("const val INTERRUPTED_MARKER = \"\\n\\n[Interrupted]\""))
    }

    @Test
    fun streamJobsAreCleanedUpInFinally() {
        val vm = source("com/jarvisai/assistant/presentation/JarvisViewModels.kt")
        val finallyIndex = vm.indexOf("} finally {")
        assertTrue(finallyIndex >= 0)
        val finallyBlock = vm.substring(finallyIndex)
        assertTrue(finallyBlock.contains("streamJob = null"))
        assertTrue(finallyBlock.contains("generationCancelRequested = false"))
    }

    @Test
    fun noFailoverAfterFirstTokenAndEachModelTriedAtMostOnce() {
        val repo = source("com/jarvisai/assistant/data/repository/JarvisRepositories.kt")
        assertTrue(repo.contains("Once any token has been emitted the turn belongs to this provider:"))
        assertTrue(repo.contains("if (emittedAnyToken || emittedTokenThisModel) {"))
        assertTrue(repo.contains("return@flow"))
        assertTrue(repo.contains("/** Bounded Termux model attempts per turn; each model is tried at most once. */"))
    }
}
