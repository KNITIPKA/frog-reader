package com.example.frogreader.testfixtures

import java.io.File

/** A scratch folder of this test process. Parallel test processes must never share one. */
internal fun testWorkspace(name: String): File =
    File("build/tmp/tests-${ProcessHandle.current().pid()}/$name")
