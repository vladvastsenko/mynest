plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.kapt")
}
android {
    namespace = "fi.vladi.mynest"
    compileSdk = 36
    defaultConfig {
        applicationId = "fi.vladi.mynest"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "0.4.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/ocr-assets"))
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
kapt { arguments { arg("room.schemaLocation", "$projectDir/schemas") } }
dependencies {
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
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    kapt("androidx.room:room-compiler:2.8.4")
    implementation("net.zetetic:sqlcipher-android:4.21.0")
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    implementation("androidx.sqlite:sqlite:2.7.0")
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
