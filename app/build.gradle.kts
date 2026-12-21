import java.security.MessageDigest
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.kapt")
}
val admobAppId = providers.gradleProperty("MYNEST_ADMOB_APP_ID").orElse("ca-app-pub-3940256099942544~3347511713")
val admobBanner = providers.gradleProperty("MYNEST_ADMOB_BANNER_ID").orElse("ca-app-pub-3940256099942544/6300978111")
val admobInterstitial = providers.gradleProperty("MYNEST_ADMOB_INTERSTITIAL_ID").orElse("ca-app-pub-3940256099942544/1033173712")
val playKey = providers.gradleProperty("MYNEST_PLAY_LICENSE_KEY").orElse("")
val testReviewDigest = "338536da6454aa97e410d67f4da466f10b3d73eaadc87c13603bf6c3ecdcb9cb" // Instrumentation fixture, never allowed in release.
val optimizedDebug = providers.gradleProperty("MYNEST_OPTIMIZED_DEBUG").orElse("false").map { it.toBoolean() }
val debugAbi = providers.gradleProperty("MYNEST_TEST_ABI")
val reviewCodeDigest = providers.gradleProperty("MYNEST_REVIEW_CODE_SHA256").orElse("").map {
    require(it.isEmpty() || it.matches(Regex("[0-9a-f]{64}"))) { "Invalid MyNest review digest format" }
    it
}
val expectedPrivacyPolicyUrl = "https://vladi.fi/mynest/privacy/"
val privacyPolicyUrl = providers.gradleProperty("MYNEST_PRIVACY_POLICY_URL")
    .map { if (it == expectedPrivacyPolicyUrl) it else "" }.orElse("")
android {
    namespace = "fi.vladi.mynest"
    compileSdk = 36
    // The Settings picker must work offline even when the device uses another language.
    bundle {
        language { enableSplit = false }
    }
    defaultConfig {
        applicationId = "fi.vladi.mynest"
        minSdk = 26
        targetSdk = 36
        versionCode = 45
        versionName = "0.7.14"
        manifestPlaceholders["admobAppId"] = admobAppId.get()
        buildConfigField("String", "ADMOB_BANNER_ID", "\""+admobBanner.get()+"\"")
        buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\""+admobInterstitial.get()+"\"")
        buildConfigField("String", "PLAY_LICENSE_KEY", "\""+playKey.get()+"\"")
        buildConfigField("String", "REVIEW_CODE_SHA256", "\"" + reviewCodeDigest.get() + "\"")
        buildConfigField("String", "PREMIUM_PRODUCT_ID", "\"mynest_premium\"")
        buildConfigField("String", "PRIVACY_POLICY_URL", "\""+privacyPolicyUrl.get()+"\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        getByName("debug") {
            debugAbi.orNull?.let { abi -> require(abi in setOf("arm64-v8a","armeabi-v7a","x86_64","x86")); ndk.abiFilters.add(abi) }
            isMinifyEnabled = optimizedDebug.get()
            isShrinkResources = optimizedDebug.get()
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            manifestPlaceholders["admobAppId"] = "ca-app-pub-3940256099942544~3347511713"
            buildConfigField("String", "ADMOB_BANNER_ID", "\"ca-app-pub-3940256099942544/6300978111\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"ca-app-pub-3940256099942544/1033173712\"")
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/ocr-assets"))
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
kapt { arguments { arg("room.schemaLocation", "$projectDir/schemas") } }
dependencies {
    // Use the full Guava artifact already required by the ads runtime, not a duplicate ListenableFuture JAR.
    implementation("com.google.guava:guava:31.1-android")
    implementation("com.android.billingclient:billing:9.2.1")
    implementation("com.google.android.gms:play-services-ads:25.5.0")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("com.google.zxing:core:3.5.4")
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    kapt("androidx.room:room-compiler:2.8.4")
    implementation("net.zetetic:sqlcipher-android:4.21.0")
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    implementation("androidx.sqlite:sqlite:2.7.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("junit:junit:4.13.2")
}

val prepareOcrModels by tasks.registering(Exec::class) {
    val output = layout.buildDirectory.dir("generated/ocr-assets")
    inputs.file(rootProject.file("scripts/prepare_ocr.py"))
    outputs.dir(output)
    workingDir(rootProject.projectDir)
    commandLine("python3", rootProject.file("scripts/prepare_ocr.py"), output.get().asFile)
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareOcrModels) }

tasks.register("auditPlayNativeDependencies") {
    doLast {
        val artifacts = configurations.getByName("releaseRuntimeClasspath").resolvedConfiguration.resolvedArtifacts
        val files = artifacts.filter { it.file.extension == "aar" || it.file.extension == "jar" }.map { it.file.absolutePath }
        check(files.isNotEmpty())
        val output = layout.buildDirectory.file("play-runtime-artifacts.txt").get().asFile
        output.parentFile.mkdirs()
        output.writeText(files.distinct().sorted().joinToString("\n"))
    }
}

val verifyReleaseMonetization by tasks.registering {
    doLast {
        check(!debugAbi.isPresent && !optimizedDebug.get()) { "Do not pass MyNest QA build options to release" }
        val app = admobAppId.get()
        check(app.matches(Regex("ca-app-pub-[0-9]{16}~[0-9]{10}")) && !app.contains("3940256099942544")) {
            "Configure the real MyNest AdMob app ID for release"
        }
        val publisher = app.substringBefore('~')
        val units = listOf(admobBanner.get(), admobInterstitial.get())
        check(units.distinct().size == 2 && units.all { it.matches(Regex("$publisher/[0-9]{10}")) }) {
            "Configure distinct MyNest AdMob units from the app publisher"
        }
        val keyIsValid = runCatching {
            val encoded = Base64.getDecoder().decode(playKey.get())
            KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(encoded))
        }.isSuccess
        check(keyIsValid) { "Configure the MyNest Play licensing RSA public key" }
        check(privacyPolicyUrl.get().isNotEmpty()) { "Configure the public MyNest privacy policy URL" }
        check(reviewCodeDigest.get() != testReviewDigest) { "Reviewer CI fixture must never ship in MyNest release" }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyReleaseMonetization) }


val verifyReleaseBranding by tasks.registering {
    doLast {
        val expected = mapOf(
            "app/src/main/res/drawable-nodpi/mynest_brand_icon.png" to "696d0064146bc3db9395de9eae300f9cef40d74052ed03413c589c630966cfb6",
            "app/src/main/res/drawable-nodpi/mynest_welcome.png" to "cf141f3e4338aaeb73983e9125d3e9730303253334c7661fd51ab24096afc828",
            "docs/branding/mynest_promo.png" to "68574f7f347bc44cdab9c19bd3f5cb7f4b9443ef8787b5078bb440d3ff0edf7b"
        )
        expected.forEach { (path, hash) ->
            val image = rootProject.file(path)
            check(image.isFile) { "Import approved MyNest artwork: $path" }
            val digest = MessageDigest.getInstance("SHA-256").digest(image.readBytes()).joinToString("") { "%02x".format(it) }
            check(digest == hash) { "Approved MyNest artwork changed: $path" }
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyReleaseBranding) }
