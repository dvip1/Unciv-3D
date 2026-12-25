package com.unciv

import com.unciv.testing.BaseTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(BaseTestRunner::class)
class AppInfoTest {
    /** Tests run in the assets folder */
    @Test
    fun `the build uses the same name`() {
        val buildConfig = File("../../buildSrc/src/main/kotlin/BuildConfig.kt").readText()
        assertEquals(AppInfo.name, Regex("appName = \"(.*)\"").find(buildConfig)!!.groupValues[1])
    }

    @Test
    fun `links can be continued`() {
        assertTrue(AppInfo.repoURL.endsWith('/'))
    }
}
