plugins {
    `kotlin-dsl`
    `java-gradle-plugin`
}

dependencies {
    implementation("com.android.tools.build:gradle:${libs.versions.agp.get()}")
}

gradlePlugin {
    plugins {
        register("rustAndroid") {
            id = "editor.rust-android"
            implementationClass = "com.itsvks.haumea.build.RustAndroidPlugin"
        }
    }
}
