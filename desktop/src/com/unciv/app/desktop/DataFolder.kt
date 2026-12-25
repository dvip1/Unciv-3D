package com.unciv.app.desktop

import com.unciv.AppInfo
import com.unciv.utils.Log
import java.io.File

/** The folder for saves, settings and mods of an installed game, which does not depend on where the game is started from */
object DataFolder {
    /** @return the path of the folder, which exists, or `null` if it can't be created */
    fun getOrCreate(): String? {
        val folder = find(System.getProperty("os.name").orEmpty(), System.getProperty("user.home").orEmpty(), System::getenv)
        folder.mkdirs()
        if (folder.isDirectory) return folder.path
        Log.error("Can't create the folder %s, saves will be kept in the current one", folder)
        return null
    }

    fun find(osName: String, home: String, getEnvironment: (String) -> String?): File {
        // Per the XDG specification, relative paths are to be ignored
        fun fromEnvironment(name: String) = getEnvironment(name)?.let(::File)?.takeIf { it.isAbsolute }
        val parent = when {
            osName.startsWith("Windows") -> fromEnvironment("APPDATA") ?: File(home, "AppData/Roaming")
            osName.startsWith("Mac") -> File(home, "Library/Application Support")
            else -> fromEnvironment("XDG_DATA_HOME") ?: File(home, ".local/share")
        }
        return File(parent, AppInfo.name)
    }
}
