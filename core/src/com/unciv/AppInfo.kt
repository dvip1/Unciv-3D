package com.unciv

import com.unciv.models.translations.tr

/**
 *  What this app is called and where it lives - the one place to change either (and `appName` in `BuildConfig.kt`).
 *
 *  [UncivGame.VERSION] and [Constants.uncivRepoURL] are about Unciv, which this app is based on:
 *  that version also decides which saves can be read, so it changes only when we take over a newer Unciv.
 */
object AppInfo {
    const val name = "NoCiv"
    const val version = "0.1.0"

    /** URL to the root of our own repository, including trailing slash */
    const val repoURL = "https://github.com/dvip1/Unciv-3D/"
    const val issuesURL = "${repoURL}issues"

    /** For error reports and the like */
    val fullVersion get() = "$name $version, based on Unciv ${UncivGame.VERSION.toNiceString()}"

    /** Translates a [text] which calls the game "Unciv", and puts our [name] there.
     *  This way we keep Unciv's texts and all of their translations unchanged. */
    fun translateWithOurName(text: String) = text.tr().replace("Unciv", name)
}
