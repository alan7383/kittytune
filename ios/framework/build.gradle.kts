plugins { alias(libs.plugins.kotlin.multiplatform) }

// What Swift sees: this module's one function. Exporting :ios itself would hand Swift thousands of classes, some
// of them named like Kotlin's own (java.lang.Long).
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "KittyTuneKit"
            isStatic = true
        }
    }
    sourceSets { iosMain { dependencies { implementation(project(":ios")) } } }
}
