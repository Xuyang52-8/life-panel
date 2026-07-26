plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// /mnt/agents 为 FUSE 卷（不支持硬链接，AGP 资源合并会报 "No such file or directory"），
// 构建产物目录重定向到 /tmp（原生文件系统）
layout.buildDirectory.set(File("/tmp/panel_build/app"))

android {
    namespace = "com.systempanel.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.systempanel.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "0.3.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Room autoMigration（v5→v6）需要导出 schema JSON 到源码目录
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Compose UI + Material3
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Room（KSP 生成代码）
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // DataStore Preferences：保存 API key 等设置
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // WorkManager：每日结算任务
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    // Glance 桌面小组件
    implementation("androidx.glance:glance-appwidget:1.1.1")

    // 网络与 JSON
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Health Connect：自动化第一层（睡眠/运动/步数同步）
    implementation("androidx.health.connect:connect-client:1.1.0")

    // 定位：念叨模式可选地点（GMS FusedLocation，运行时失败自动降级 LocationManager）
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // Coil：图片附件缩略图/大图加载（v0.3.1 §2，纯本地文件）
    implementation("io.coil-kt:coil-compose:2.7.0")
}
