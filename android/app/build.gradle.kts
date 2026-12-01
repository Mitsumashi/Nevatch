plugins {
    id("com.android.application")
}

// The version comes from ../VERSION, like the Windows programs. versionCode is 1.5.7 -> 10507: it only ever goes up,
// and the app updates itself when the server's APK has a higher one.
val nevatchVersion = rootProject.layout.projectDirectory.file("../VERSION").asFile.readText().trim()
val nevatchVersionCode = nevatchVersion.split(".").map { it.toInt() }.let { (major, minor, patch) ->
    major * 10000 + minor * 100 + patch
}

android {
    namespace = "com.nevatch.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.nevatch.app"
        minSdk = 24
        targetSdk = 37
        versionCode = nevatchVersionCode
        versionName = nevatchVersion
        // Phones (64- and 32-bit ARM) and the x86_64 emulator. Leaving out 32-bit x86 saves ~15 MB.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    buildTypes {
        debug {
            // Signed with the SDK's debug key, so it installs anywhere as a normal APK.
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The ad list for "Block ads" (made by server/setup.js, shared with the Windows app).
    sourceSets["main"].assets.srcDir("../../shared/adblock")

    androidResources {
        // libv2ray brings Xray's geoip.dat and geosite.dat (28 MB), which Nevatch never uses: its rules name sites
        // and addresses directly, and ads.dat is its own. Leaving them out makes the APK about 8 MB smaller. (The rest is the default.)
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:<dir>_*:!CVS:!thumbs.db:!picasa.ini:!*~" +
            ":!geoip.dat:!geosite.dat:!geoip-only-cn-private.dat"
    }

    packaging {
        // Xray's native library must be extracted to disk to be loaded on older Android versions.
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    // Xray-core for Android (gomobile), from https://github.com/2dust/AndroidLibXrayLite/releases
    implementation(files("libs/libv2ray.aar"))
    // QR code scanner (Apache-2.0)
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("androidx.core:core:1.13.1") // the scanner needs it (it only declares it compileOnly)
}

// assembleDebug also copies the APK to android/dist/Nevatch-<version>.apk, and to ../client/dist/Nevatch-Android.apk
// with Nevatch-Android.json (its version) next to it: that's where the server offers it to the Android apps as their
// update, so building it publishes it, like client\build.cmd does for Nevatch.exe.
val apkFile = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
val copyApk = tasks.register<Copy>("copyApk") {
    from(apkFile)
    into(rootProject.layout.projectDirectory.dir("dist"))
    rename { "Nevatch-$nevatchVersion.apk" }
}
val publishApk = tasks.register<Copy>("publishApk") {
    val clientDist = rootProject.layout.projectDirectory.dir("../client/dist")
    val info = "{\"version\": \"$nevatchVersion\", \"versionCode\": $nevatchVersionCode}\n"
    from(apkFile)
    into(clientDist)
    rename { "Nevatch-Android.apk" }
    doLast { clientDist.file("Nevatch-Android.json").asFile.writeText(info) }
}
tasks.matching { it.name == "assembleDebug" }.configureEach { finalizedBy(copyApk, publishApk) }
