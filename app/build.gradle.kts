plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "br.app.guardasenhas"
    compileSdk = 37

    defaultConfig {
        applicationId = "br.app.guardasenhas"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Chave própria, fora do git, para um APK novo poder atualizar o anterior. Sem ela, vale a padrão.
    val ownKey = file("debug.keystore")
    if (ownKey.exists()) signingConfigs { getByName("debug") { storeFile = ownKey } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // Lista português, inglês e espanhol em Configurações → Idioma do app (Android 13+).
    androidResources { generateLocaleConfig = true }
}

// O histórico do esquema fica no git: é com ele que as próximas versões migram o cofre sem perder dados.
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.sqlcipher.android)
    implementation(libs.tink.android)
    implementation(libs.bouncycastle)
    // Só para a pessoa autorizar o acesso à pasta escondida do Drive.
    implementation(libs.play.services.auth)
    // Lê o QR code da extensão do Chrome no próprio aparelho. O leitor do Google traria telemetria junto.
    implementation(libs.zxing.android)
    // Diz se uma senha é fácil de adivinhar, sem internet.
    implementation(libs.zxcvbn)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
