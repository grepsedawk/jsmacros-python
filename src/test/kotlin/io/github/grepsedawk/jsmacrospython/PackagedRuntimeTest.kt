// SPDX-License-Identifier: MIT
package io.github.grepsedawk.jsmacrospython

import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.util.zip.ZipFile
import net.fabricmc.loader.api.Version
import net.fabricmc.loader.api.metadata.version.VersionPredicate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PackagedRuntimeTest {
    @Test
    fun `Fabric version range accepts dev builds within the supported minor`() {
        val range = VersionPredicate.parse(">=2.5.0-0 <2.6.0")
        for (version in listOf("2.5.0-dev-abc1234", "2.5.0", "2.5.1")) {
            assertTrue(range.test(Version.parse(version)), version)
        }
        for (version in listOf("2.4.0", "2.6.0", "3.0.0")) {
            assertFalse(range.test(Version.parse(version)), version)
        }
    }

    @Test
    fun `packaged languages are discovered and execute together`() {
        val directory = Files.createTempDirectory("jsmacros-python-test").toFile()
        val previousLoader = Thread.currentThread().contextClassLoader
        try {
            val nested = ZipFile(System.getProperty("companion.jar")).use { companion ->
                companion.entries().asSequence().filter { it.name.startsWith("META-INF/jars/") && it.name.endsWith(".jar") }.map { entry ->
                    directory.resolve(entry.name.substringAfterLast('/')).also { file ->
                        companion.getInputStream(entry).use { input -> file.outputStream().use(input::copyTo) }
                        ZipFile(file).use { jar ->
                            assertTrue(jar.getEntry("fabric.mod.json") != null)
                        }
                    }
                }.toList()
            }
            assertTrue(nested.isNotEmpty())
            val base = System.getProperty("base.graal.classpath").split(File.pathSeparator).map(::File)
            URLClassLoader((base + nested).map { it.toURI().toURL() }.toTypedArray(), ClassLoader.getPlatformClassLoader()).use { loader ->
                Thread.currentThread().contextClassLoader = loader
                val engineClass = loader.loadClass("org.graalvm.polyglot.Engine")
                val engine = engineClass.getMethod("create").invoke(null)
                try {
                    val languages = engineClass.getMethod("getLanguages").invoke(engine) as Map<*, *>
                    assertTrue(languages.keys.containsAll(listOf("python", "llvm", "js")), languages.keys.toString())
                } finally {
                    engineClass.getMethod("close").invoke(engine)
                }
                val contextClass = loader.loadClass("org.graalvm.polyglot.Context")
                val builder = contextClass.getMethod("newBuilder", Array<String>::class.java)
                    .invoke(null, arrayOf("python", "js"))
                builder.javaClass.getMethod("allowAllAccess", Boolean::class.javaPrimitiveType).invoke(builder, true)
                val context = builder.javaClass.getMethod("build").invoke(builder)
                try {
                    val eval = contextClass.getMethod("eval", String::class.java, CharSequence::class.java)
                    val python = eval.invoke(context, "python", "import math, struct, zlib\nassert zlib.decompress(zlib.compress(b'hello')) == b'hello'\nint(math.sqrt(1764))")
                    assertEquals(42, python.javaClass.getMethod("asInt").invoke(python))
                    val js = eval.invoke(context, "js", "21 * 2")
                    assertEquals(42, js.javaClass.getMethod("asInt").invoke(js))
                } finally {
                    contextClass.getMethod("close").invoke(context)
                }
            }
        } finally {
            Thread.currentThread().contextClassLoader = previousLoader
            directory.deleteRecursively()
        }
    }
}
