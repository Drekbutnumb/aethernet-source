plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}


android {
    namespace = "com.aethernet"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aethernet"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.coroutines.FlowPreview",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.animation.ExperimentalAnimationApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi"
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }
}

dependencies {
    // ════════════════════════════════════════════════════════════════════════
    // CORE ANDROID
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.androidx.core.ktx)

    // ════════════════════════════════════════════════════════════════════════
    // LIFECYCLE & VIEWMODEL
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.livedata.ktx)

    // ════════════════════════════════════════════════════════════════════════
    // COMPOSE
    // ════════════════════════════════════════════════════════════════════════
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.animation)

    // ════════════════════════════════════════════════════════════════════════
    // MATERIAL 3 & ICONS
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    // ════════════════════════════════════════════════════════════════════════
    // NAVIGATION
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.navigation.runtime.ktx)

    // ════════════════════════════════════════════════════════════════════════
    // HILT - DEPENDENCY INJECTION
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // ════════════════════════════════════════════════════════════════════════
    // ROOM DATABASE
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // ════════════════════════════════════════════════════════════════════════
    // NETWORKING - RETROFIT & OKHTTP
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)
    implementation(libs.kotlinx.serialization.json)

    // ════════════════════════════════════════════════════════════════════════
    // COROUTINES
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // ════════════════════════════════════════════════════════════════════════
    // GOOGLE PLAY SERVICES - MESH NETWORKING
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.play.services.nearby)
    implementation(libs.play.services.location)

    // ════════════════════════════════════════════════════════════════════════
    // IMAGE LOADING
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.coil.compose)

    // ════════════════════════════════════════════════════════════════════════
    // ACCOMPANIST - PERMISSIONS & UI
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.accompanist.permissions)
    implementation(libs.accompanist.systemuicontroller)

    // ════════════════════════════════════════════════════════════════════════
    // DATASTORE
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.datastore.preferences)
    implementation(libs.datastore.core)

    // ════════════════════════════════════════════════════════════════════════
    // SECURITY & ENCRYPTION
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.security.crypto)
    implementation(libs.jbcrypt)

    // ════════════════════════════════════════════════════════════════════════
    // BIOMETRIC
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.biometric)

    // ════════════════════════════════════════════════════════════════════════
    // WORK MANAGER
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.work.runtime.ktx)

    // ════════════════════════════════════════════════════════════════════════
    // LOGGING
    // ════════════════════════════════════════════════════════════════════════
    implementation(libs.timber)

    // ════════════════════════════════════════════════════════════════════════
    // TESTING
    // ════════════════════════════════════════════════════════════════════════
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.mockk)
    testImplementation(libs.hilt.android.testing)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.navigation.testing)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)

    // ════════════════════════════════════════════════════════════════════════
    // DEBUG
    // ════════════════════════════════════════════════════════════════════════
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.leakcanary)
}
