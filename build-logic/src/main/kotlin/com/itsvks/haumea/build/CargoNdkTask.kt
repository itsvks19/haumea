package com.itsvks.haumea.build

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import javax.inject.Inject

@DisableCachingByDefault(because = "Cargo manages incremental compilation")
abstract class CargoNdkTask : DefaultTask() {

    @get:Internal
    abstract val crateDirectory: DirectoryProperty

    @get:Internal
    abstract val ndkDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Input
    abstract val targets: ListProperty<String>

    @get:Input
    abstract val release: Property<Boolean>

    @get:Input
    abstract val minSdk: Property<Int>

    @get:Inject
    abstract val execOperations: ExecOperations

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun build() {
        val output = outputDirectory.get().asFile
        if (output.exists()) check(output.deleteRecursively())

        output.mkdirs()

        val command = buildList {
            add("cargo")
            add("ndk")

            targets.get().forEach { target ->
                add("-t")
                add(target)
            }

            add("--platform")
            add(minSdk.get().toString())

            add("-o")
            add(output.absolutePath)

            add("build")
            if (release.get()) {
                add("--release")
            }
        }

        execOperations.exec {
            workingDir(crateDirectory.get().asFile)
            environment(
                "ANDROID_NDK_HOME",
                ndkDirectory.get().asFile.absolutePath
            )
            commandLine(command)
        }
    }
}
