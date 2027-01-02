plugins {
    id("com.android.application") version "9.2.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20"
    id("com.google.devtools.ksp") version "2.3.9"
}

android {
    namespace = "sh.shoaib.chupi"
    compileSdk = 36
    defaultConfig {
        applicationId = "sh.shoaib.chupi"
        minSdk = 33
        targetSdk = 36
        versionCode = 8
        versionName = "0.1.6"
        ndk { abiFilters += "arm64-v8a" }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("personal") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.02.00"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.room:room-runtime:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.14.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}

val checkOfflineFiles by tasks.registering {
    val bundle = listOf("bn.tzf.gz","en-ru-uk.tzf.gz","tinylid.bin.gz","silero_vad.onnx.gz")
    val inputs = bundle.map { file("src/main/assets/models/$it") } + file("src/main/jniLibs/arm64-v8a/libchupi.so")
    doLast { check(inputs.all { it.isFile }) { "Run scripts/prepare.sh to build TinyASR and fetch its models." } }
}
tasks.named("preBuild").configure { dependsOn(checkOfflineFiles) }
