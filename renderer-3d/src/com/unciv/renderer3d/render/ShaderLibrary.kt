package com.unciv.renderer3d.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.utils.Disposable
import java.io.File

/** Compiles shaders from the classpath, or from [sourceDir] with hot reload during look-dev */
class ShaderLibrary(private val sourceDir: File? = null) : Disposable {
    private val programs = HashMap<Pair<String, String>, ShaderProgram>()

    private val includePattern = Regex("#include \"(.+)\"")

    /** Compiler output of the last failed reload */
    var error: String? = null
        private set

    private fun read(name: String): String {
        val text = if (sourceDir != null) File(sourceDir, name).readText()
            else Gdx.files.classpath("shaders3d/$name").readString()
        return includePattern.replace(text) { read(it.groupValues[1]) }
    }

    private fun compile(vertex: String, fragment: String): ShaderProgram {
        val program = ShaderProgram(read(vertex), read(fragment))
        if (program.isCompiled) return program
        val log = program.log
        program.dispose()
        throw IllegalStateException("$vertex + $fragment: $log")
    }

    fun get(name: String) = get("$name.vert", "$name.frag")
    fun get(vertex: String, fragment: String) = programs.getOrPut(vertex to fragment) { compile(vertex, fragment) }

    /** Recompiles everything, keeping the previous version of programs that fail */
    fun reload() {
        error = null
        for ((key, old) in programs.entries.toList().map { it.key to it.value }) {
            try {
                programs[key] = compile(key.first, key.second)
                old.dispose()
            } catch (ex: IllegalStateException) {
                error = ex.message
            }
        }
    }

    override fun dispose() {
        programs.values.forEach { it.dispose() }
        programs.clear()
    }
}
