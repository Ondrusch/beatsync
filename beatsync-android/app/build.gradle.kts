plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.beatsync.app"
  compileSdk = 36
  defaultConfig {
    applicationId = "com.beatsync.app"
    minSdk = 26
    targetSdk = 35
    versionCode = (project.findProperty("vCode") as String?)?.toIntOrNull() ?: 1
    versionName = (project.findProperty("vName") as String?) ?: "2026.12.21"

    ndk {
      abiFilters += listOf("arm64-v8a")
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      signingConfig = signingConfigs.getByName("debug")
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    jniLibs {
      useLegacyPackaging = true
    }
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose & Material 3
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation("androidx.compose.material:material-icons-extended")
  implementation("androidx.documentfile:documentfile:1.0.1")
  implementation("androidx.work:work-runtime-ktx:2.9.1")
  implementation("androidx.media:media:1.7.0")

  // Imagens (capas de álbuns), HTTP & QR Code
  implementation("io.coil-kt:coil-compose:2.7.0")
  implementation("com.squareup.okhttp3:okhttp:4.12.0")
  implementation("com.google.zxing:core:3.5.3")

  // Motor nativo yt-dlp + FFmpeg no Android (ARM64 / ARMv7)
  val youtubedlAndroid = "0.18.1"
  implementation("io.github.junkfood02.youtubedl-android:library:$youtubedlAndroid")
  implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$youtubedlAndroid")

  debugImplementation(libs.androidx.compose.ui.tooling)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
}
