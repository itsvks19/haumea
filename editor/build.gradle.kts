plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    id("editor.rust-android")
    id("com.vanniktech.maven.publish") version "0.37.0"
}

rust {
    targets = listOf("arm64-v8a", "x86_64")
}

android {
    ndkVersion = "30.0.16248370"
    namespace = "com.itsvks.haumea"

    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 28
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.startup.runtime)

    api(libs.kotlinx.serialization.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.serialization.json)

    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

kotlin {
    compilerOptions {
        optIn.addAll(
            "com.itsvks.haumea.editor.InternalHaumeaApi",
            "com.itsvks.haumea.editor.ExperimentalHaumeaApi",
            "com.itsvks.haumea.editor.diff.DirectDiffStateAccess",
            "com.itsvks.haumea.editor.merge.DirectMergeStateAccess",
        )
    }
}

mavenPublishing {
    publishToMavenCentral()
    signAllPublications()

    coordinates("io.github.itsvks19", "haumea", "0.1.0")

    pom {
        name.set("Haumea")
        description.set("A Jetpack Compose code editor library powered by Rust and Tree-sitter.")
        url.set("https://github.com/itsvks19/haumea")

        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            }
        }

        developers {
            developer {
                id.set("itsvks19")
                name.set("Vivek")
                url.set("https://github.com/itsvks19")
            }
        }

        scm {
            url.set("https://github.com/itsvks19/haumea")
            connection.set("scm:git:git://github.com/itsvks19/haumea.git")
            developerConnection.set("scm:git:ssh://git@github.com/itsvks19/haumea.git")
        }
    }
}
