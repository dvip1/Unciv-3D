package com.unciv.app.desktop

import com.unciv.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class DataFolderTest {
    private val home = File("home").absolutePath
    private val elsewhere = File("elsewhere").absolutePath

    private fun find(osName: String, vararg environment: Pair<String, String>) =
        DataFolder.find(osName, home, mapOf(*environment)::get)

    @Test
    fun `each system has its usual place`() {
        assertEquals(File(home, "AppData/Roaming/${AppInfo.name}"), find("Windows 11"))
        assertEquals(File(home, ".local/share/${AppInfo.name}"), find("Linux"))
        assertEquals(File(home, "Library/Application Support/${AppInfo.name}"), find("Mac OS X"))
    }

    @Test
    fun `follows what the system says about its folders`() {
        assertEquals(File(elsewhere, AppInfo.name), find("Windows 11", "APPDATA" to elsewhere))
        assertEquals(File(elsewhere, AppInfo.name), find("Linux", "XDG_DATA_HOME" to elsewhere))
    }

    @Test
    fun `ignores places that depend on where the game was started`() {
        assertEquals(File(home, ".local/share/${AppInfo.name}"), find("Linux", "XDG_DATA_HOME" to "relative"))
        assertEquals(File(home, "AppData/Roaming/${AppInfo.name}"), find("Windows 11", "APPDATA" to ""))
    }
}
