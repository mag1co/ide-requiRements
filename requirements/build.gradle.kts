import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

fun config(name: String) = project.findProperty(name).toString()

repositories {
    mavenCentral()
    maven { url = uri("https://packages.jetbrains.team/maven/p/ij/intellij-dependencies") }
    maven { url = uri("https://cache-redirector.jetbrains.com/intellij-repository/releases") }
    maven { url = uri("https://maven.google.com") }
}

plugins {
    java
// https://plugins.jetbrains.com/docs/intellij/using-kotlin.html#kotlin-standard-library
    kotlin("jvm") version "1.9.22"
    kotlin("plugin.serialization") version "1.9.22"
    id("org.jetbrains.intellij") version "1.16.1"
    id("org.jetbrains.gradle.plugin.idea-ext") version "1.1.7"
}

group = config("group")
version = config("version")

// We've added a manual implementation of Types.kt
// so we don't need the complex grammar generation
sourceSets {
    main {
        java {
            srcDirs("src/main/gen")
        }
    }
}

dependencies {
    compileOnly("org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.9.22")
    val serializationVersion = "1.6.2"
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:$serializationVersion")
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:$serializationVersion")
}

intellij {
    pluginName.set(config("pluginName"))
    version.set(
        if (config("platformVersion") == "eap") {
            "LATEST-EAP-SNAPSHOT"
        } else {
            config("platformVersion")
        }
    )
    type.set(config("platformType"))
    updateSinceUntilBuild.set(false)

    val usePlugins = config("usePlugins").split(',')
    for (plugin in usePlugins) {
        if (plugin.isEmpty()) {
            continue
        }
        val (name, version) = plugin.split(':')
        if (name == "python") {
            when (type.get()) {
                "PY" -> {
                    plugins.add("python")
                }

                "PC" -> {
                    plugins.add("PythonCore")
                }

                else -> {
                    plugins.add("PythonCore:${version}")
                }
            }
        } else {
            plugins.add(plugin)
        }
    }
}

fun readChangeNotes(pathname: String): String {
    val lines = file(pathname).readLines()

    val notes: MutableList<MutableList<String>> = mutableListOf()

    var note: MutableList<String>? = null

    for (line in lines) {
        if (line.startsWith('#')) {
            if (notes.size == 3) {
                break
            }
            note = mutableListOf()
            notes.add(note)
            val header = line.trimStart('#')
            note.add("<b>$header</b>")
        } else if (line.isNotBlank()) {
            note?.add(line)
        }
    }

    return notes.joinToString(
        "</p><br><p>",
        prefix = "<p>",
        postfix = "</p><br>"
    ) {
        it.joinToString("<br>")
    } +
            "See the full change notes on the <a href='" +
            config("repository") +
            "/blob/master/CHANGES.md'>github</a>"
}

tasks {
    config("jvmVersion").let {
        withType<JavaCompile> {
            sourceCompatibility = it
            targetCompatibility = it
        }
        withType<KotlinCompile> {
            kotlinOptions.jvmTarget = it
        }
    }

    wrapper {
        distributionType = Wrapper.DistributionType.ALL
        gradleVersion = config("gradleVersion")
    }

    test {
        useJUnitPlatform()

        maxHeapSize = "1G"
    }

    patchPluginXml {
        version.set(project.version.toString())
        pluginDescription.set(file("description.html").readText())
        changeNotes.set(readChangeNotes("CHANGES.md"))
        sinceBuild.set(config("platformSinceBuild"))
    }

    signPlugin {
        val signDir = file("sign")
        if (signDir.exists()) {
            val chainFile = file("sign/chain.crt")
            val privateKeyFile = file("sign/private.pem")
            if (chainFile.exists() && privateKeyFile.exists()) {
                certificateChain.set(chainFile.readText().trim())
                privateKey.set(privateKeyFile.readText().trim())
                password.set(System.getenv("PRIVATE_KEY_PASSWORD"))
            }
        }
    }

    publishPlugin {
        dependsOn("buildPlugin")
        val tokenFile = file("token.txt")
        if (tokenFile.exists()) {
            token.set(tokenFile.readLines()[0])
            channels.set(listOf(config("publishChannel")))
        }
    }
}
