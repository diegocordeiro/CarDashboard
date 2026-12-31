plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.cardashboard.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.cardashboard.app"
        minSdk = 34
        targetSdk = 36
        // Cada build do GitHub tem numero maior, para o Android aceitar como atualizacao.
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = build
        versionName = "0.1.$build"
    }
    // A chave vem do segredo ASSINATURA do GitHub. Ela nunca fica no repositorio.
    val chave = System.getenv("CHAVE_ARQUIVO")?.takeIf { it.isNotEmpty() }
    signingConfigs {
        if (chave != null) create("fixa") {
            storeFile = file(chave)
            storeType = "PKCS12"
            storePassword = System.getenv("CHAVE_SENHA")
            keyAlias = "cardashboard"
            keyPassword = System.getenv("CHAVE_SENHA")
        }
    }
    buildTypes {
        // Outro identificador: o build de desenvolvimento instala ao lado, sem mexer nos dados reais.
        debug { applicationIdSuffix = ".dev" }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("fixa")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { abortOnError = false }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// Sem bibliotecas externas: o app usa só a API do Android.
dependencies {
    implementation(project(":nucleo"))
    testImplementation("junit:junit:4.13.2") // só nos testes, como no nucleo
}
