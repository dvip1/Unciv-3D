package com.unciv.ui.audio

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.unciv.UncivGame
import yairm210.purity.annotations.Pure

/** Ambient tracks for the times and the situation of the player, in addition to those in the music folder.
 *  They play with the 3D map only. */
object PeriodMusic {
    private const val FOLDER = "music3d"
    private const val RENAISSANCE = 3
    private const val INDUSTRIAL = 4

    private class Track(val name: String, val eras: IntRange, val mood: String)

    /** Part of the game files, which cannot be searched when packed.
     *  There are none for early eras, as recordings of old instruments would be needed. */
    private val tracks = listOf(
        Track("Goldberg Variations, Aria", RENAISSANCE..RENAISSANCE, MusicMood.Peace),
        Track("Goldberg Variations, No. 13", RENAISSANCE..RENAISSANCE, MusicMood.Peace),
        Track("Goldberg Variations, No. 18", RENAISSANCE..RENAISSANCE, MusicMood.Peace),
        Track("Goldberg Variations, No. 15", RENAISSANCE..RENAISSANCE, MusicMood.War),
        Track("Goldberg Variations, No. 21", RENAISSANCE..RENAISSANCE, MusicMood.War),
        Track("Nocturne in E flat major", INDUSTRIAL..Int.MAX_VALUE, MusicMood.Peace),
        Track("Prelude in F sharp major", INDUSTRIAL..Int.MAX_VALUE, MusicMood.Peace),
        Track("Prelude in D flat major", INDUSTRIAL..Int.MAX_VALUE, MusicMood.Peace),
        Track("Nocturne in C minor", INDUSTRIAL..Int.MAX_VALUE, MusicMood.War),
        Track("Polonaise in C minor", INDUSTRIAL..Int.MAX_VALUE, MusicMood.War),
    )

    val allPaths get() = tracks.map { getPath(it) }

    @Pure
    private fun getPath(track: Track) = "$FOLDER/${track.name}.ogg"

    fun getPaths(eraNumber: Int, isAtWar: Boolean): List<String> {
        val mood = MusicMood.peaceOrWar(isAtWar)
        return tracks.filter { eraNumber in it.eras && it.mood == mood }.map { getPath(it) }
    }

    fun getFiles(): Set<FileHandle> {
        val game = UncivGame.Current
        val civ = game.worldScreen?.viewingCiv ?: return emptySet()
        if (!game.settings.worldMap3D || civ.isSpectator) return emptySet()
        return getPaths(civ.getEraNumber(), civ.isAtWar()).map { Gdx.files.internal(it) }.filterTo(HashSet()) { it.exists() }
    }
}
