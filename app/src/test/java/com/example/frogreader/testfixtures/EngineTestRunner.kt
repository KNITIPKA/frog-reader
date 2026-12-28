package com.example.frogreader.testfixtures

import org.junit.runners.model.FrameworkMethod
import org.robolectric.RobolectricTestRunner
import org.robolectric.internal.bytecode.InstrumentationConfiguration

/**
 * Robolectric with the Rust engine. A native library belongs to one class loader for the life of the process, and
 * Robolectric has its own: whoever came first would leave the others without the engine. Here both share it.
 */
class EngineTestRunner(testClass: Class<*>) : RobolectricTestRunner(testClass) {
    override fun createClassLoaderConfig(method: FrameworkMethod): InstrumentationConfiguration =
        InstrumentationConfiguration.Builder(super.createClassLoaderConfig(method))
            .doNotAcquirePackage("com.example.frogreader.engine.")
            .build()
}
