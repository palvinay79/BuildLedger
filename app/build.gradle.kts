import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.buildledger.vkrtxq"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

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

  // Official Google AdMob test ad unit IDs (always enforced in debug builds to avoid invalid clicks).
  val googleTestBannerAdUnitId = "ca-app-pub-3940256099942544/9214589741"
  val googleTestNativeAdUnitId = "ca-app-pub-3940256099942544/2247696110"
  val googleTestInterstitialAdUnitId = "ca-app-pub-3940256099942544/1033173712"

  // BuildLedger production AdMob IDs (overrideable via .env or environment variables if rotated).
  val defaultProdAdMobAppId = "ca-app-pub-1969263485267183~2301503238"
  val defaultProdBannerAdUnitId = "ca-app-pub-1969263485267183/2253788819"
  val defaultProdNativeAdUnitId = "ca-app-pub-1969263485267183/6120881639"
  val defaultProdInterstitialAdUnitId = "ca-app-pub-1969263485267183/2246421089"

  val envFileProperties = Properties().apply {
    val envFile = rootProject.file(".env")
    if (envFile.exists()) {
      envFile.inputStream().use { load(it) }
    }
  }
  fun resolveOptionalAdMobValue(key: String): String {
    return (System.getenv(key)?.trim()?.takeIf { it.isNotEmpty() }
      ?: envFileProperties.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
      ?: "")
  }

  val configuredAppId = resolveOptionalAdMobValue("ADMOB_APP_ID")
    .takeIf { it.matches(Regex("^ca-app-pub-\\d{16}~\\d{10}$")) }
    ?: defaultProdAdMobAppId
  val configuredReleaseBannerId = resolveOptionalAdMobValue("ADMOB_BANNER_AD_UNIT_ID")
    .takeIf { it.matches(Regex("^ca-app-pub-\\d{16}/\\d{10}$")) }
    ?: defaultProdBannerAdUnitId
  val configuredReleaseNativeId = resolveOptionalAdMobValue("ADMOB_NATIVE_AD_UNIT_ID")
    .takeIf { it.matches(Regex("^ca-app-pub-\\d{16}/\\d{10}$")) }
    ?: defaultProdNativeAdUnitId
  val configuredReleaseInterstitialId = resolveOptionalAdMobValue("ADMOB_INTERSTITIAL_AD_UNIT_ID")
    .takeIf { it.matches(Regex("^ca-app-pub-\\d{16}/\\d{10}$")) }
    ?: defaultProdInterstitialAdUnitId
  val releaseUsingTestIds =
    configuredReleaseBannerId == googleTestBannerAdUnitId ||
      configuredReleaseNativeId == googleTestNativeAdUnitId ||
      configuredReleaseInterstitialId == googleTestInterstitialAdUnitId

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      manifestPlaceholders["admobAppId"] = configuredAppId
      buildConfigField("String", "ADMOB_APP_ID", "\"$configuredAppId\"")
      buildConfigField("String", "ADMOB_BANNER_AD_UNIT_ID", "\"$configuredReleaseBannerId\"")
      buildConfigField("String", "ADMOB_NATIVE_AD_UNIT_ID", "\"$configuredReleaseNativeId\"")
      buildConfigField("String", "ADMOB_INTERSTITIAL_AD_UNIT_ID", "\"$configuredReleaseInterstitialId\"")
      buildConfigField("boolean", "ADMOB_USING_TEST_IDS", releaseUsingTestIds.toString())
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Debug builds bind BuildLedger's AdMob App ID (so UMP Privacy & Messaging rules match your
      // AdMob app) while strictly enforcing Google's official test ad unit IDs so real ads are
      // never served or clicked during development and QA.
      manifestPlaceholders["admobAppId"] = configuredAppId
      buildConfigField("String", "ADMOB_APP_ID", "\"$configuredAppId\"")
      buildConfigField("String", "ADMOB_BANNER_AD_UNIT_ID", "\"$googleTestBannerAdUnitId\"")
      buildConfigField("String", "ADMOB_NATIVE_AD_UNIT_ID", "\"$googleTestNativeAdUnitId\"")
      buildConfigField("String", "ADMOB_INTERSTITIAL_AD_UNIT_ID", "\"$googleTestInterstitialAdUnitId\"")
      buildConfigField("boolean", "ADMOB_USING_TEST_IDS", "true")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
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
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("ADMOB_APP_ID")
  ignoreList.add("ADMOB_BANNER_AD_UNIT_ID")
  ignoreList.add("ADMOB_NATIVE_AD_UNIT_ID")
  ignoreList.add("ADMOB_INTERSTITIAL_AD_UNIT_ID")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Prevent benign KSP2 teardown race on AWT-EventQueue-0 (BinaryFileTypeDecompilers) from printing NPEs
tasks.matching { it.name.startsWith("ksp") }.configureEach {
  doFirst {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      val isKspAwtDisposalNpe =
        thread.name.startsWith("AWT-EventQueue") &&
          throwable is NullPointerException &&
          throwable.stackTrace.any { it.className.startsWith("ksp.com.intellij.openapi.fileTypes.BinaryFileTypeDecompilers") }
      if (!isKspAwtDisposalNpe) {
        if (previous != null) {
          previous.uncaughtException(thread, throwable)
        } else {
          throwable.printStackTrace(System.err)
        }
      }
    }
  }
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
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
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  implementation(libs.firebase.firestore)

  // Email/Password Firebase Authentication (Google Sign-In dependencies removed per user request)
  implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  implementation(libs.play.services.ads)
  implementation(libs.user.messaging.platform)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.androidx.work.testing)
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
