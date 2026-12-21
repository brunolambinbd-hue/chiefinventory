package com.chefinventory.app.utils

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Unit tests for [GlobalExceptionHandler] verifying non-chaining behavior, safe test-environment
 * handling (never killing the Gradle Test Executor JVM), and clean uninstallation.
 */
class GlobalExceptionHandlerTest {

    private var savedDefaultHandler: Thread.UncaughtExceptionHandler? = null

    /**
     * Saves the JVM default uncaught exception handler before each test.
     */
    @Before
    fun setUp() {
        savedDefaultHandler = Thread.getDefaultUncaughtExceptionHandler()
    }

    /**
     * Restores the JVM default uncaught exception handler after each test.
     */
    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(savedDefaultHandler)
    }

    /**
     * Verifies basic instantiation does not crash.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testInstantiation_ShouldNotCrash() {
        val mockContext = mock<Context>()
        val handler = GlobalExceptionHandler(mockContext)
        assertThat(handler).isNotNull()
    }

    /**
     * Verifies repeated installations unwrap previous [GlobalExceptionHandler] instances instead
     * of building a memory-leaking chain of [Context] references.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRepeatedInstallation_UnwrapsPreviousHandlerWithoutChaining() {
        val originalHandler = Thread.UncaughtExceptionHandler { _, _ -> }
        val firstHandler = GlobalExceptionHandler(mock<Context>(), previousHandler = originalHandler)
        val secondHandler = GlobalExceptionHandler(mock<Context>(), previousHandler = firstHandler)

        assertThat(firstHandler.defaultHandler).isSameInstanceAs(originalHandler)
        assertThat(secondHandler.defaultHandler).isSameInstanceAs(originalHandler)
    }

    /**
     * Verifies [GlobalExceptionHandler.uncaughtException] never invokes process termination
     * when running inside a JVM/Robolectric unit test environment.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testUncaughtException_InUnitTestEnvironment_DoesNotTerminateJvm() {
        val terminated = AtomicBoolean(false)
        val delegated = AtomicBoolean(false)
        val delegate = Thread.UncaughtExceptionHandler { _, _ -> delegated.set(true) }
        val handler = GlobalExceptionHandler(
            applicationContext = mock<Context>(),
            previousHandler = delegate,
            isUnitTestEnvironment = true,
        ) {
            terminated.set(true)
        }

        handler.uncaughtException(Thread.currentThread(), IllegalStateException("Test error"))

        assertThat(terminated.get()).isFalse()
        assertThat(delegated.get()).isTrue()
    }

    /**
     * Verifies [GlobalExceptionHandler.uninstallIfCurrent] restores the previous handler only
     * when this instance is currently installed.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testUninstallIfCurrent_RestoresOriginalHandler() {
        val originalHandler = Thread.UncaughtExceptionHandler { _, _ -> }
        Thread.setDefaultUncaughtExceptionHandler(originalHandler)

        val handler = GlobalExceptionHandler(mock<Context>())
        Thread.setDefaultUncaughtExceptionHandler(handler)
        assertThat(Thread.getDefaultUncaughtExceptionHandler()).isSameInstanceAs(handler)

        handler.uninstallIfCurrent()
        assertThat(Thread.getDefaultUncaughtExceptionHandler()).isSameInstanceAs(originalHandler)
    }
}
