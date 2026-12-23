plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val engineVersion = "0.18.1"
val releaseKeystore: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "io.github.sshcsbb.clipcrate"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.sshcsbb.clipcrate"
        minSdk = 29
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Without a release key (forks, local builds) fall back to the debug key.
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
        }
    }

    // One APK per CPU type: the bundled Python and FFmpeg are large.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    packaging {
        jniLibs {
            // The engine runs executables from the native library directory,
            // so the libraries must be extracted at install time.
            useLegacyPackaging = true
            keepDebugSymbols += "**/*.so"
            pickFirsts += "**/libc++_shared.so"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("cxxShared"))
}

/**
 * The bundled FFmpeg needs libc++_shared.so but does not ship it, which breaks it on some
 * phones (yausername/youtubedl-android#369). Copy it from an installed NDK.
 */
val copyCxxShared by tasks.registering(Copy::class) {
    val triples = mapOf(
        "arm64-v8a" to "aarch64-linux-android",
        "armeabi-v7a" to "arm-linux-androideabi",
        "x86_64" to "x86_64-linux-android"
    )
    val ndkRoot = android.sdkDirectory.resolve("ndk")
    val ndk = ndkRoot.listFiles()?.filter { it.isDirectory }?.maxByOrNull { dir ->
        dir.name.substringBefore('.').toIntOrNull() ?: 0
    }
    val prebuilt = ndk?.resolve("toolchains/llvm/prebuilt")?.listFiles()?.firstOrNull { it.isDirectory }
    doFirst {
        checkNotNull(prebuilt) { "Install any NDK (SDK Manager > SDK Tools > NDK) into $ndkRoot" }
    }
    if (prebuilt != null) {
        triples.forEach { (abi, triple) ->
            from(prebuilt.resolve("sysroot/usr/lib/$triple/libc++_shared.so")) { into(abi) }
        }
    }
    into(layout.buildDirectory.dir("cxxShared"))
}
tasks.named("preBuild") { dependsOn(copyCxxShared) }

dependencies {
    implementation("io.github.junkfood02.youtubedl-android:library:$engineVersion")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$engineVersion")

    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
