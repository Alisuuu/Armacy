package com.rk.terminal

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GradleMonitorTest {
    @Test
    fun parseGradleTranscript_detectsActiveBuildAndStats() {
        val raw =
            """
            bash ./gradlew assembleDebug --max-workers=2
            > Configure project :app
            25% CONFIGURING
            > Task :app:preBuild UP-TO-DATE
            > Task :app:compileDebugKotlin
            w: Some deprecation warning
            65% EXECUTING
            """.trimIndent()

        val state = GradleMonitor.parseGradleTranscript(raw, sessionId = "main")
        assertEquals("main", state.sessionId)
        assertEquals("gradlew assembleDebug --max-workers=2", state.command)
        assertEquals(":app:compileDebugKotlin", state.currentTask)
        assertEquals(65, state.progressPercent)
        assertEquals(2, state.tasksExecuted)
        assertEquals(1, state.upToDateCount)
        assertEquals(1, state.warningCount)
        assertEquals(0, state.errorCount)
        assertTrue(state.transcriptActive)
        assertFalse(state.finishedSuccess)
        assertFalse(state.finishedFailed)
    }

    @Test
    fun parseGradleTranscript_detectsBuildFailed() {
        val raw =
            """
            ./gradlew assembleRelease
            > Task :app:compileReleaseKotlin
            e: Unresolved reference: foo
            FAILURE: Build failed with an exception.
            BUILD FAILED in 12s
            """.trimIndent()

        val state = GradleMonitor.parseGradleTranscript(raw, sessionId = null)
        assertTrue(state.finishedFailed)
        assertFalse(state.finishedSuccess)
        assertFalse(state.transcriptActive)
        assertTrue(state.errorCount >= 2)
    }

    @Test
    fun parseGradleTasks_parsesGroupsAndDescriptions() {
        val output =
            """
            > Task :tasks

            Build tasks
            -----------
            assembleDebug - Assembles main outputs and builds debug APK.
            clean

            Verification tasks
            ------------------
            testDebugUnitTest - Run unit tests for the debug build.
            """.trimIndent()

        val tasks = GradleMonitor.parseGradleTasks(output)
        assertEquals(3, tasks.size)
        assertEquals("assembleDebug", tasks[0].name)
        assertEquals("Build", tasks[0].group)
        assertEquals("Assembles main outputs and builds debug APK.", tasks[0].description)
        assertEquals("clean", tasks[1].name)
        assertEquals("", tasks[1].description)
        assertEquals("testDebugUnitTest", tasks[2].name)
        assertEquals("Verification", tasks[2].group)
    }

    @Test
    fun resolveGradleProjectDir_findsDirectSubdirAndParent() {
        val root = Files.createTempDirectory("gradle-resolve-test").toFile()
        try {
            val proj = File(root, "projeto").apply { mkdirs() }
            val gw = File(proj, "gradlew").apply { writeText("#!/bin/sh\n") }
            val nested = File(proj, "app/src").apply { mkdirs() }

            assertEquals(proj.canonicalPath, GradleMonitor.resolveGradleProjectDir(proj.absolutePath)?.canonicalPath)
            assertEquals(proj.canonicalPath, GradleMonitor.resolveGradleProjectDir(root.absolutePath)?.canonicalPath)
            assertEquals(proj.canonicalPath, GradleMonitor.resolveGradleProjectDir(nested.absolutePath)?.canonicalPath)

            gw.delete()
            assertNull(GradleMonitor.resolveGradleProjectDir(root.absolutePath))
            assertNotNull(proj)
        } finally {
            root.deleteRecursively()
        }
    }
}
