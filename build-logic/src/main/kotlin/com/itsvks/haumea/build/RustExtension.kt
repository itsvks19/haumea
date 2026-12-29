package com.itsvks.haumea.build

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty

abstract class RustExtension {
    abstract val crateDirectory: DirectoryProperty
    abstract val targets: ListProperty<String>
    abstract val releaseBuildTypes: ListProperty<String>
}
