package com.unciv

import com.unciv.models.TutorialTrigger
import com.unciv.models.ruleset.RulesetCache
import com.unciv.testing.BaseTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.screens.civilopediascreen.FormattedLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(BaseTestRunner::class)
class AppInfoTest {
    @Before
    fun loadRulesets() {
        TestGame() // For translating
        RulesetCache.loadRulesets(noMods = true)
    }

    /** Tests run in the assets folder */
    @Test
    fun `the build uses the same name`() {
        val buildConfig = File("../../buildSrc/src/main/kotlin/BuildConfig.kt").readText()
        assertEquals(AppInfo.name, Regex("appName = \"(.*)\"").find(buildConfig)!!.groupValues[1])
    }

    @Test
    fun `tutorials call the game by our name and do not send players to Unciv`() {
        val ruleset = RulesetCache.getVanillaRuleset()
        val lines = ruleset.tutorials.values.flatMap { it.assembleCivilopediaText(ruleset).civilopediaText }
        assertTrue(lines.any { AppInfo.name in it.text })
        assertEquals(emptyList<FormattedLine>(), lines.filter { "Unciv" in it.text || "yairm210" in it.link })
    }

    @Test
    fun `each tutorial that is shown while playing exists`() {
        val tutorials = RulesetCache.getVanillaRuleset().tutorials
        for (trigger in TutorialTrigger.entries)
            assertTrue(trigger.name, trigger.value.replace('_', ' ').trimStart() in tutorials)
    }

    @Test
    fun `links can be continued`() {
        assertTrue(AppInfo.repoURL.endsWith('/'))
    }
}
