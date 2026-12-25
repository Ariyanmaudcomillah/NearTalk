// import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

import java.security.MessageDigest
import java.util.Base64
import java.util.regex.Matcher

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  // alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.neartalk.kxmpzq"
    minSdk = 26
    targetSdk = 36
    versionCode = 8
    versionName = "2.6"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
    create("compact") {
      initWith(getByName("debug"))
      isDebuggable = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      ndk {
        abiFilters += listOf("arm64-v8a", "armeabi-v7a")
      }
      matchingFallbacks += listOf("release", "debug")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        val sdk36Dir = file("/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7")
        val sdk36Jar = file("${sdk36Dir}/android-all-instrumented-16-robolectric-13921718-i7.jar")
        if (sdk36Jar.exists()) {
          it.systemProperty("robolectric.offline", "true")
          it.systemProperty("robolectric.dependency.dir", sdk36Dir.absolutePath)
        }
      }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  packaging {
    jniLibs {
      useLegacyPackaging = true
    }
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

// googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.concentus)
  // implementation(libs.mlkit.translate)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)
  implementation(libs.osmdroid.android)
  implementation(libs.zxing.core)
  // implementation(libs.webrtc.sdk)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // implementation(libs.firebase.firestore)
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

tasks.register("exportSplitApk") {
  dependsOn("assembleCompact")
  val apkFile = layout.buildDirectory.file("outputs/apk/compact/app-compact.apk")
  val rootDirLayout = rootProject.layout.projectDirectory
  val releaseDir = rootDirLayout.dir("apk_release")
  val partsDir = releaseDir.dir("parts")
  val htmlFile = releaseDir.file("JOIN_APK_OFFLINE.html")
  val verName = android.defaultConfig.versionName ?: "2.4"

  inputs.file(apkFile)
  outputs.dir(partsDir)
  outputs.upToDateWhen { false }

  doLast {
    // Delete ALL direct .apk and .zip files from workspace root and apk_release (strictly .bin parts only)
    rootDirLayout.asFile.listFiles()
      ?.filter { it.isFile && (it.name.endsWith(".apk", ignoreCase = true) || it.name.endsWith(".zip", ignoreCase = true)) }
      ?.forEach { it.delete() }
    releaseDir.asFile.listFiles()
      ?.filter { it.isFile && (it.name.endsWith(".apk", ignoreCase = true) || it.name.endsWith(".zip", ignoreCase = true)) }
      ?.forEach { it.delete() }

    val srcApk = apkFile.get().asFile
    require(srcApk.exists() && srcApk.length() > 0L) {
      "Compact APK not found at ${srcApk.absolutePath}"
    }

    val partsOutDir = partsDir.asFile
    if (partsOutDir.exists()) {
      partsOutDir.listFiles()?.forEach { it.deleteRecursively() }
    } else {
      partsOutDir.mkdirs()
    }

    val chunkBytes = 512 * 1024 // 512 KB raw binary (~700 KB pure UTF-8 ASCII Base64 per .bin part)
    val buffer = ByteArray(chunkBytes)
    val digest = MessageDigest.getInstance("SHA-256")
    val b64Mime = Base64.getMimeEncoder(76, byteArrayOf('\n'.code.toByte()))
    val headerBytes = "NTB64V1\n".toByteArray(Charsets.US_ASCII)
    var partIndex = 0
    var totalBytes = 0L

    srcApk.inputStream().use { input ->
      while (true) {
        var filled = 0
        while (filled < chunkBytes) {
          val read = input.read(buffer, filled, chunkBytes - filled)
          if (read <= 0) break
          filled += read
        }
        if (filled <= 0) break
        partIndex++
        totalBytes += filled
        val rawSlice = buffer.copyOf(filled)
        digest.update(rawSlice)
        val encodedBody = b64Mime.encode(rawSlice)
        val partName = "NEAR_TALK_v${verName}.part%03d.bin".format(partIndex)
        partsDir.file(partName).asFile.outputStream().use { out ->
          out.write(headerBytes)
          out.write(encodedBody)
          out.write('\n'.code)
        }
      }
    }

    val sha256Hex = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    val joiner = htmlFile.asFile
    if (joiner.exists()) {
      val content = joiner.readText()
      val updatedMeta = """
        /*__SPLIT_META_START__*/
        const SPLIT_META = {
          apkName: "NEAR_TALK_v${verName}.apk",
          totalBytes: $totalBytes,
          partCount: $partIndex,
          sha256: "$sha256Hex"
        };
        /*__SPLIT_META_END__*/
      """.trimIndent()
      val replaced = content.replace(
        Regex("/\\*__SPLIT_META_START__\\*/.*?/\\*__SPLIT_META_END__\\*/", RegexOption.DOT_MATCHES_ALL),
        Matcher.quoteReplacement(updatedMeta),
      )
      joiner.writeText(replaced)
    }
    println("Exported $partIndex UTF-8 Base64 .bin parts for v$verName (${"%.2f".format(totalBytes / 1048576.0)} MB raw APK), SHA-256=$sha256Hex")
  }
}
