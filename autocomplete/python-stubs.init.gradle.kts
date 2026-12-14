// SPDX-License-Identifier: MIT
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.javadoc.Javadoc
import org.gradle.external.javadoc.CoreJavadocOptions
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService

val autocompleteDirectory = initscript.sourceFile!!.parentFile

gradle.projectsEvaluated {
    rootProject {
        val companion = autocompleteDirectory.parentFile
        val output = companion.resolve("build/python-stubs")
        val classes = companion.resolve("build/python-doclet/classes")
        val java = extensions.getByType(JavaPluginExtension::class.java)
        val toolchains = extensions.getByType(JavaToolchainService::class.java)
        val compileDoclet = tasks.register("compilePythonDoclet", JavaCompile::class.java) {
            source(autocompleteDirectory.resolve("src/main/java"))
            source(file("buildSrc/src/main/java/xyz/wagyourtail/FileHandler.java"))
            source(fileTree("buildSrc/src/main/java/xyz/wagyourtail/doclet/options") { include("*.java") })
            classpath = files()
            destinationDirectory.set(classes)
            javaCompiler.set(toolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(21)) })
            options.encoding = "UTF-8"
            options.release.set(21)
        }
        val generate = tasks.register("generatePythonStubs", Javadoc::class.java) {
            group = "documentation"
            description = "Generates Python autocomplete files using the companion doclet"
            dependsOn(compileDoclet, tasks.named("prepareProfileSources"))
            val sources = listOf("main", "core", "client").map { java.sourceSets.getByName(it) }
            sources.forEach { source(it.allJava) }
            classpath = files(sources.map { it.compileClasspath })
            javadocTool.set(toolchains.javadocToolFor(java.toolchain))
            setDestinationDir(output.resolve("JsMacrosAC"))
            options.doclet = "xyz.wagyourtail.doclet.pydoclet.Main"
            options.docletpath = listOf(classes)
            options.encoding = "UTF-8"
            (options as CoreJavadocOptions).addStringOption("v", project.version.toString())
            inputs.file(autocompleteDirectory.resolve("README.md"))
            inputs.file(companion.resolve("licenses/MPL-2.0.txt"))
            outputs.file(output.resolve("README.md"))
            outputs.file(output.resolve("LICENSE"))
            doFirst { output.deleteRecursively() }
            doLast {
                autocompleteDirectory.resolve("README.md").copyTo(output.resolve("README.md"), overwrite = true)
                companion.resolve("licenses/MPL-2.0.txt").copyTo(output.resolve("LICENSE"), overwrite = true)
            }
        }
        tasks.register("validatePythonStubs", Exec::class.java) {
            group = "verification"
            dependsOn(generate)
            commandLine("python3", "-I", autocompleteDirectory.resolve("validate.py"), output)
        }
    }
}
