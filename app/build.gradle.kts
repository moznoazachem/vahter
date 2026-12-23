import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "ru.poneslas.vahter"
    compileSdk {
        version = release(37) { minorApiLevel = 0 }
    }

    defaultConfig {
        applicationId = "ru.poneslas.vahter"
        minSdk = 33
        // S24 — Android 16 (SDK 36). На 37 поднимем вместе с разрешением на локальную сеть (Архитектура, 18.0).
        targetSdk = 36
        // Версия — год.месяц.номер сборки в месяце (с 25.10.2026): 26.10.1, 26.10.2, … 26.11.1. Правится только имя,
        // код выводится из него: 26.10.1 → 261001 (растёт сам; до 99 сборок в месяц).
        versionName = "26.10.1"
        versionCode = versionName!!.split('.').map { it.toInt() }.let { (y, m, n) -> require(n in 1..99); y * 10000 + m * 100 + n }
        ndk { abiFilters += "arm64-v8a" } // распознавание: только arm64 — S24 и эмулятор на Apple Silicon
    }

    // Выпускная подпись — из local.properties (не в git): ключ лежит вне репозитория. Нет записей — выпускная сборка без подписи.
    val localProps = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
    // Вариант: vahter.release.keyProps=/путь/к/android.properties — тот же файл, что у Гига Писаря (GIGA_PISAR_RELEASE_*):
    // подпись одна на оба приложения, поэтому они доверяют друг другу (общий голос), а пароли лежат в одном месте.
    val keyProps = localProps.getProperty("vahter.release.keyProps")?.let { p -> Properties().apply { file(p).inputStream().use { load(it) } } }
    val releaseStore = keyProps?.getProperty("GIGA_PISAR_RELEASE_STORE_FILE") ?: localProps.getProperty("vahter.release.storeFile")
    signingConfigs {
        if (releaseStore != null) create("release") {
            storeFile = file(releaseStore)
            storePassword = keyProps?.getProperty("GIGA_PISAR_RELEASE_STORE_PASSWORD") ?: localProps.getProperty("vahter.release.storePassword")
            keyAlias = keyProps?.getProperty("GIGA_PISAR_RELEASE_KEY_ALIAS") ?: localProps.getProperty("vahter.release.keyAlias")
            keyPassword = keyProps?.getProperty("GIGA_PISAR_RELEASE_KEY_PASSWORD") ?: localProps.getProperty("vahter.release.keyPassword")
        }
    }

    // Нативные библиотеки (onnxruntime, 31 МБ) — сжатыми в APK: выпуск уходит файлом через Telegram-бота, у ботов лимит 50 МБ.
    // При установке Android их распаковывает; на работу распознавания не влияет.
    packaging { jniLibs { useLegacyPackaging = true } }

    // Откуда приходят обновления: свой репозиторий на GitHub («владелец/имя»), где лежат update.json и выпуски, подписанные
    // нашим ключом. Пусто — проверка выключена: чужой update.json предложил бы APK с другой подписью, Android его не поставит.
    val updateRepo = (localProps.getProperty("vahter.update.repo") ?: "").trim()
    require(updateRepo.isEmpty() || Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(updateRepo)) { "vahter.update.repo: владелец/имя" }
    buildFeatures { buildConfig = true }
    // Отпечатки (SHA-256) подписей наших приложений, с которыми делим голос и модель, через запятую — нужны, когда Писарь
    // из Google Play (подписывает Google). Приложения с той же подписью, что у Вахтёра, доверенные и без списка.
    val trustedCerts = (localProps.getProperty("vahter.trusted.certs") ?: "").replace("\"", "").trim()
    defaultConfig { buildConfigField("String", "TRUSTED_CERTS", "\"$trustedCerts\"") }

    buildTypes {
        release {
            isMinifyEnabled = false   // распознавание (onnxruntime) ходит через JNI — ужимать код без правил нельзя
            buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
            if (releaseStore != null) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            isMinifyEnabled = false
            buildConfigField("String", "UPDATE_REPO", "\"\"")   // .dev — другой пакет: выпускной APK его не обновит
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val compose = "1.10.1"
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.compose.ui:ui:$compose")
    implementation("androidx.compose.foundation:foundation:$compose")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    // Распознавание — как в Гига Писаре для Android: GigaAM v3 e2e CTC в ONNX Runtime.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.30.0")
    val camera = "1.6.2"
    implementation("androidx.camera:camera-core:$camera")
    implementation("androidx.camera:camera-camera2:$camera")
    implementation("androidx.camera:camera-lifecycle:$camera")
    implementation("androidx.camera:camera-view:$camera")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
