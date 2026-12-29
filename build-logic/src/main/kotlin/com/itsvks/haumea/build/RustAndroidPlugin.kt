package com.itsvks.haumea.build

import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.LibraryAndroidComponentsExtension
import com.android.build.api.variant.Variant
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register

class RustAndroidPlugin : Plugin<Project> {

    override fun apply(target: Project) = with(target) {
        val rust = extensions.create<RustExtension>("rust")

        rust.crateDirectory.convention(layout.projectDirectory)
        rust.targets.convention(listOf("arm64-v8a", "x86_64"))
        rust.releaseBuildTypes.convention(listOf("release"))

        pluginManager.withPlugin("com.android.application") {
            val components = extensions.getByType<ApplicationAndroidComponentsExtension>()

            components.onVariants { variant ->
                configureVariant(
                    project = project,
                    variant = variant,
                    rust = rust,
                    ndk = components.sdkComponents.ndkDirectory
                )
            }
        }

        pluginManager.withPlugin("com.android.library") {
            val components = extensions.getByType<LibraryAndroidComponentsExtension>()

            components.onVariants { variant ->
                configureVariant(
                    project = project,
                    variant = variant,
                    rust = rust,
                    ndk = components.sdkComponents.ndkDirectory
                )
            }
        }
    }

    private fun configureVariant(
        project: Project,
        variant: Variant,
        rust: RustExtension,
        ndk: Provider<Directory>
    ) {
        val variantName = variant.name.replaceFirstChar { it.uppercaseChar() }

        val cargoTask = project.tasks.register<CargoNdkTask>("cargoNdk${variantName}Build") {
            group = "rust"
            description = "Build Rust for ${variant.name}"

            crateDirectory.set(rust.crateDirectory)
            ndkDirectory.set(ndk)
            targets.set(rust.targets)

            minSdk.set(variant.minSdk.apiLevel)
            release.set(rust.releaseBuildTypes.map { variant.buildType in it })
        }

        checkNotNull(variant.sources.jniLibs).addGeneratedSourceDirectory(
            cargoTask,
            CargoNdkTask::outputDirectory
        )
    }
}
