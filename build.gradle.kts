// SPDX-License-Identifier: MIT
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    kotlin("jvm") version "2.1.20"
}

group = "io.github.grepsedawk"
version = "1.0.1"
val modVersion = version.toString()

repositories {
    mavenCentral()
    exclusiveContent {
        forRepository { maven("https://maven.fabricmc.net/") }
        filter { includeGroup("net.fabricmc") }
    }
}

kotlin {
    jvmToolchain(21)
}

val graalVersion = "24.0.1"
val baseGraal by configurations.creating
val pythonGraal by configurations.creating
val profilerSources by configurations.creating {
    isTransitive = false
}
val baseRoots = listOf(
    "org.graalvm.sdk:graal-sdk",
    "org.graalvm.truffle:truffle-api",
    "org.graalvm.truffle:truffle-runtime",
    "org.graalvm.regex:regex",
    "org.graalvm.polyglot:js-community",
)
val pythonRoots = listOf(
    "org.graalvm.polyglot:python-community",
    "org.graalvm.polyglot:llvm-native-community",
)

dependencies {
    baseRoots.forEach { baseGraal("$it:$graalVersion") }
    pythonRoots.forEach { pythonGraal("$it:$graalVersion") }
    profilerSources("org.graalvm.tools:profiler-tool:$graalVersion:sources")
    testImplementation(kotlin("test"))
    testImplementation("net.fabricmc:fabric-loader:0.19.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val nestedDirectory = layout.buildDirectory.dir("generated/nested")
val generatedResources = layout.buildDirectory.dir("generated/resources")
val prepareNestedJars by tasks.registering {
    inputs.files(baseGraal, pythonGraal)
    inputs.property("version", modVersion)
    outputs.dir(nestedDirectory)
    outputs.dir(generatedResources)
    doLast {
        val baseCoordinates = baseGraal.resolvedConfiguration.resolvedArtifacts.map { it.moduleVersion.id }.toSet()
        val artifacts = pythonGraal.resolvedConfiguration.resolvedArtifacts
            .filter { it.moduleVersion.id !in baseCoordinates }.sortedBy { it.moduleVersion.id.toString() }
        check(artifacts.isNotEmpty()) { "No Python dependencies resolved" }
        val nested = nestedDirectory.get().asFile.apply { deleteRecursively(); mkdirs() }
        val resources = generatedResources.get().asFile.apply { deleteRecursively(); mkdirs() }
        val coordinates = mutableListOf<String>()
        val ids = mutableSetOf<String>()
        val jars = artifacts.map { artifact ->
            val module = artifact.moduleVersion.id
            check(!module.group.startsWith("org.graalvm") || module.version == graalVersion) { "Unexpected Graal version: $module" }
            check("enterprise" !in module.name && "managed" !in module.name) { "Non-community dependency: $module" }
            val id = "${module.group.replace('.', '_')}_${module.name.replace('-', '_')}"
            check(ids.add(id)) { "Duplicate Fabric dependency ID: $id" }
            val name = "${module.group}-${module.name}-${module.version}.jar"
            ZipFile(artifact.file).use { original ->
                check(original.getEntry("fabric.mod.json") == null) { "Unexpected upstream Fabric metadata: $module" }
                val entries = original.entries().asSequence().filter { !it.isDirectory }.sortedBy { it.name }.toList()
                ZipOutputStream(nested.resolve(name).outputStream().buffered()).use { output ->
                    fun write(path: String, bytes: ByteArray) {
                        output.putNextEntry(ZipEntry(path).apply { time = 0 })
                        output.write(bytes)
                        output.closeEntry()
                    }
                    for (entry in entries) {
                        original.getInputStream(entry).use { write(entry.name, it.readBytes()) }
                    }
                    write("fabric.mod.json", JsonOutput.toJson(mapOf(
                        "schemaVersion" to 1,
                        "id" to id,
                        "version" to module.version,
                        "name" to "${module.group}:${module.name}",
                        "custom" to mapOf("fabric-loom:generated" to true),
                    )).toByteArray())
                }
            }
            coordinates += "$module -> $id -> META-INF/jars/$name"
            mapOf("file" to "META-INF/jars/$name")
        }
        val metadata = mapOf(
            "schemaVersion" to 1,
            "id" to "jsmacros-python",
            "version" to modVersion,
            "name" to "JsMacros Python",
            "description" to "GraalPy support for JsMacros 26+.",
            "icon" to "assets/jsmacros-python/icon.png",
            "environment" to "client",
            "license" to "MIT",
            "contact" to mapOf(
                "homepage" to "https://jsmacros.com/languages/python/",
                "sources" to "https://github.com/grepsedawk/jsmacros-python",
                "issues" to "https://github.com/grepsedawk/jsmacros-python/issues",
            ),
            "depends" to mapOf(
                "fabricloader" to ">=0.19.3",
                "java" to ">=25",
                "jsmacros" to ">=2.5.0-0 <2.6.0",
                "org_graalvm_truffle_truffle_api" to graalVersion,
            ),
            "jars" to jars,
        )
        resources.resolve("fabric.mod.json").writeText(JsonOutput.prettyPrint(JsonOutput.toJson(metadata)) + "\n")
        resources.resolve("META-INF").mkdirs()
        resources.resolve("META-INF/bundled-dependencies.txt").writeText(coordinates.joinToString("\n", postfix = "\n"))
    }
}

tasks.processResources {
    dependsOn(prepareNestedJars)
    from(generatedResources)
}

tasks.jar {
    dependsOn(prepareNestedJars)
    from(nestedDirectory) { into("META-INF/jars") }
    from(profilerSources) { into("META-INF/sources") }
    from("LICENSE", "THIRD-PARTY-NOTICES.txt")
    from("licenses") { into("META-INF/licenses") }
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.test {
    dependsOn(tasks.jar)
    useJUnitPlatform()
    inputs.files(baseGraal)
    systemProperty("polyglot.engine.WarnInterpreterOnly", "false")
    doFirst {
        systemProperty("companion.jar", tasks.jar.get().archiveFile.get().asFile.absolutePath)
        systemProperty("base.graal.classpath", baseGraal.asPath)
    }
}

val verifyArtifact by tasks.registering {
    group = "verification"
    dependsOn(tasks.jar)
    inputs.file(tasks.jar.flatMap { it.archiveFile })
    doLast {
        ZipFile(tasks.jar.get().archiveFile.get().asFile).use { jar ->
            fun read(path: String) = jar.getInputStream(jar.getEntry(path)).bufferedReader().use { it.readText() }
            val metadata = JsonSlurper().parseText(read("fabric.mod.json")) as Map<*, *>
            check(metadata["id"] == "jsmacros-python")
            check(metadata["version"] == modVersion)
            check(metadata["icon"] == "assets/jsmacros-python/icon.png")
            check("entrypoints" !in metadata)
            check(jar.getEntry("assets/jsmacros-python/icon.png") != null) { "Missing mod icon" }
            val depends = metadata["depends"] as Map<*, *>
            check(depends["org_graalvm_truffle_truffle_api"] == graalVersion)
            check(depends["java"] == ">=25")
            check(depends["fabricloader"] == ">=0.19.3")
            check(jar.getEntry("jsmacros.extension.json") == null)
            for (path in listOf("LICENSE", "THIRD-PARTY-NOTICES.txt", "META-INF/licenses/UPL-1.0.txt", "META-INF/licenses/GPL-2.0-with-classpath-exception.txt")) {
                check(jar.getEntry(path) != null) { "Missing legal file: $path" }
            }
            val declared = (metadata["jars"] as List<*>).map { (it as Map<*, *>)["file"] as String }.toSet()
            val actual = jar.entries().asSequence().map { it.name }.filter { it.startsWith("META-INF/jars/") && it.endsWith(".jar") }.toSet()
            check(declared == actual && declared.isNotEmpty()) { "Nested jar inventory mismatch" }
            check(jar.getEntry("META-INF/sources/profiler-tool-$graalVersion-sources.jar") != null) { "Missing profiler sources" }
            val baseNames = baseGraal.resolvedConfiguration.resolvedArtifacts.map { it.moduleVersion.id.toString() }.toSet()
            val inventory = read("META-INF/bundled-dependencies.txt").lines().filter { it.isNotEmpty() }
            check(inventory.none { it.substringBefore(" -> ") in baseNames }) { "Base Graal dependency bundled twice" }
            check(inventory.any { "org.graalvm.python:python-language:$graalVersion" in it })
            check(inventory.any { "org.graalvm.llvm:llvm-language-native:$graalVersion" in it })
        }
    }
}

tasks.check {
    dependsOn(verifyArtifact)
}
