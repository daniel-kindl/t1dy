package org.t1dy.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** The dependency directions of R-042 (AC-042). The modules :core and :share cannot see Android at all. */
class ArchitectureTest {
    /** A folder and the packages that its files must not import. */
    private val forbidden =
        mapOf(
            "../core/src/main" to listOf("android", "androidx", "org.t1dy.share", "org.t1dy.app"),
            "../share/src/main" to listOf("android", "androidx", "org.t1dy.app"),
            "src/main/kotlin/org/t1dy/app/ui" to listOf("org.t1dy.share", "org.t1dy.app.data", "org.t1dy.app.platform"),
            "src/main/kotlin/org/t1dy/app/data" to listOf("org.t1dy.app.ui", "org.t1dy.app.platform"),
            "src/main/kotlin/org/t1dy/app/platform" to listOf("org.t1dy.app.ui", "org.t1dy.app.data", "org.t1dy.share"),
        )

    private fun violations(source: String, packages: List<String>) =
        Regex("""^import (\S+)""", RegexOption.MULTILINE)
            .findAll(source)
            .map { it.groupValues[1] }
            .filter { name -> packages.any { name.startsWith("$it.") } }
            .toList()

    @Test
    fun `no file imports a forbidden package`() {
        val found =
            forbidden.flatMap { (folder, packages) ->
                val files = File(folder).walk().filter { it.extension == "kt" }.toList()
                check(files.isNotEmpty()) { "No Kotlin files in $folder" }
                files.flatMap { file -> violations(file.readText(), packages).map { "${file.name}: $it" } }
            }
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun `a forbidden import is found`() {
        val fixture = "package org.t1dy.app.ui\n\nimport org.t1dy.core.Screen\nimport org.t1dy.share.ShareSource\n"
        assertEquals(listOf("org.t1dy.share.ShareSource"), violations(fixture, listOf("org.t1dy.share")))
    }
}
