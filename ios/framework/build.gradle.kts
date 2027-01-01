plugins { alias(libs.plugins.kotlin.multiplatform) }

// What Swift sees: this module's one function. Exporting :ios itself would hand Swift thousands of classes, some
// of them named like Kotlin's own (java.lang.Long).
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "KittyTuneKit"
            isStatic = true
            // Every thread keeps pages of its own for each size of object, and the app has dozens of threads:
            // at the usual 256 KB a page, most of the memory taken was never used.
            binaryOption("fixedBlockPageSize", "16")
        }
    }
    sourceSets { iosMain { dependencies { implementation(project(":ios")) } } }
}
