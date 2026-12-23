plugins {
    id("jellyplay.kmp.library.compose")
}

kotlin {
    android {
        namespace = "com.raulshma.jellyplay.feature.book"
        withHostTest {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    sourceSets {
        // android + desktop share the document/back-end layer verbatim: the
        // CBZ pager (java.util.zip.ZipFile + natural sort) and the OkHttp
        // reader-cache fetcher carry java.* bodies, while the page decoders
        // and PDF back-ends split per platform behind commonMain seams.
        // (The jvmShared middle source set comes from the convention plugin.)

        commonMain.dependencies {
            implementation(project(":shared:core:model"))
            implementation(project(":shared:core:designsystem"))
            implementation(project(":shared:core:data"))
            implementation(project(":shared:core:datastore"))
            implementation(project(":shared:core:ui"))
            // The shared player-chrome policies (controlsAutoHideTimeoutMs —
            // the TV doubling the reader's auto-hide timeout also folds
            // through; one implementation for every auto-hiding surface).
            implementation(project(":shared:core:player-contract"))
            // NetworkQualifiers.streamingHttpClient — the reader-cache fetcher
            // rides the same streaming client the players use.
            implementation(project(":shared:core:network"))
            // Cancellation-safe suspend wrappers for the book session loader
            // and the platform document/prober back-ends.
            implementation(project(":shared:core:concurrency"))
            // okio.Path is the commonMain file handle the document/opener
            // seams pass around.
            implementation(libs.okio)
        }
        getByName("jvmShared").dependencies {
            // Plain GET streaming for the reader cache (BookContentResolver).
            implementation(libs.okhttp)
            // Apache-2.0 zip/tar/7z (CBZ zero-copy + CBT/CB7 extraction).
            implementation(libs.commons.compress)
            // 0BSD LZMA/LZMA2 codec backing SevenZFile for CB7.
            implementation(libs.tukaani.xz)
            // (junrar dropped: RAR extraction went behind the public
            // RarEntryReaderFactory seam — hosts bind their own adapter, so
            // the UnRAR-licensed code stays out of the fdroid classpath. The
            // store line binds app/src/store's JunrarRarEntryReader; the
            // desktop host its own twin in apps/desktop.)
        }
        getByName("jvmTest").dependencies {
            // (kotlin("test") comes from the convention plugin.)
            implementation(libs.coroutines.test)
            // The shared MainDispatcherRule fixture, replacing this lane's
            // hand-inlined setMain/resetMain boilerplate (test-scoped only —
            // see the fixtures module's house rules).
            implementation(project(":shared:core:test-fixtures"))
            implementation(libs.mockk)
            // Compose UI regression for the TOC tick rail (ReaderTocRailUiTest):
            // injected tap/drag through the real gesture detectors. The UI
            // test needs a real skia scene: currentOs pulls the skiko-awt
            // runtime (native lib) the ui-test scene renders with.
            @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
            implementation(compose.uiTest)
            implementation(compose.desktop.currentOs)
        }
        getByName("androidMain").dependencies {
            // WindowCompat / WindowInsetsControllerCompat for the immersive
            // reader window ops.
            implementation(libs.androidx.core.ktx)
            // PDF outline (TOC) parsing — pages still raster through the
            // platform PdfRenderer; pdfbox-android is only the outline walk.
            implementation(libs.pdfbox.android)
        }
        getByName("jvmMain").dependencies {
            // Desktop PDF rendering. Android intentionally uses the platform
            // android.graphics.pdf.PdfRenderer (no dependency there).
            implementation(libs.pdfbox)
            // Windows SAPI read-aloud (ISpVoice via late-bound IDispatch; the
            // desktop TtsBinding). jna-platform carries the COM plumbing the
            // raw jna artifact (libmpv) lacks.
            implementation(libs.jna.platform)
            // Desktop EPUB host — KCEF/Chromium; the screen owns KCEF.init and
            // shows the first-run CEF download progress.
            implementation(libs.compose.webview.multiplatform)
        }
    }
}

// The convention plugin derives `compose.resources.packageOfResClass` from the
// module path (`...feature.player.book.generated.resources`), but this
// module's legacy Res package predates that convention: the generated
// accessors land in `...feature.book.generated.resources` (the legacy module
// had already collapsed the `player` segment — the namespace carries the same
// legacy shape). Explicit override:
jellyplay {
    resPackage = "com.raulshma.jellyplay.feature.book.generated.resources"
}

// AGP 9 withHostTest materializes androidHostTest in afterEvaluate — wire its
// dependencies via configureEach (core:data precedent).
kotlin.sourceSets.configureEach {
    if (name == "androidHostTest") {
        dependencies {
            implementation(kotlin("test"))
            implementation(libs.junit)
            implementation(libs.robolectric)
            implementation(libs.androidx.junit)
            implementation(libs.androidx.test.core)
            implementation(libs.coroutines.test)
        }
    }
}

tasks.withType<Test>().matching { it.name.contains("AndroidHostTest") || it.name == "testAndroidHostTest" }.configureEach {
    forkEvery = 1
}
