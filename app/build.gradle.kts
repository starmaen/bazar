plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// رقم البناء يأتي من GitHub Actions (-PbuildNumber=...) فيزداد مع كل بناء ويُثبَّت التحديث فوق القديم
val buildNumber = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1

// مفتاح الترخيص العام والمفتاح الخاص المشفّر (حجرة المالك) يأتيان من أسرار المستودع، ولا يُخزَّنان في الكود.
// بدونهما (بناء محلي/تطوير) يعمل التطبيق بلا ترخيص.
val licensePubKey = System.getenv("BAZAR_LICENSE_PUBKEY") ?: ""
val ownerBlob = System.getenv("BAZAR_OWNER_BLOB") ?: ""

android {
    namespace = "com.bazar.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bazar.app"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        buildConfigField("String", "LICENSE_PUBKEY", "\"$licensePubKey\"")
        buildConfigField("String", "OWNER_BLOB", "\"$ownerBlob\"")
    }

    // توقيع ثابت للتطبيق: يلزم ليتحدّث التطبيق فوق النسخة السابقة دون حذفها وفقدان البيانات.
    // يُقرأ من أسرار المستودع (GitHub Secrets) داخل Actions؛ وبدونها يُستخدم توقيع debug.
    val keystorePath = System.getenv("BAZAR_KEYSTORE_PATH")
    signingConfigs {
        if (keystorePath != null && File(keystorePath).exists()) {
            create("bazar") {
                storeFile = File(keystorePath)
                storePassword = System.getenv("BAZAR_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BAZAR_KEY_ALIAS")
                keyPassword = System.getenv("BAZAR_KEY_PASSWORD")
            }
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    buildTypes {
        debug {
            signingConfigs.findByName("bazar")?.let { signingConfig = it }
        }
        release {
            signingConfig = signingConfigs.findByName("bazar") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    testImplementation("junit:junit:4.13.2")
}
