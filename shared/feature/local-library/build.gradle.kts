plugins {
    id("jellyplay.kmp.library.compose")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "com.raulshma.jellyplay.shared.feature.locallibrary"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared:core:model"))
            implementation(project(":shared:core:designsystem"))
            implementation(project(":shared:core:data"))
            implementation(project(":shared:core:datastore"))
            implementation(project(":shared:core:ui"))
            implementation(project(":shared:core:concurrency"))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.coil.compose)
        }
        getByName("jvmTest").dependencies {
            implementation(libs.coroutines.test)
            implementation(project(":shared:core:test-fixtures"))
            implementation(libs.mockk)
        }
        getByName("androidMain").dependencies {
            implementation(libs.androidx.activity.compose)
        }
    }
}

jellyplay {
    resPackage = "com.raulshma.jellyplay.feature.locallibrary.generated.resources"
}
