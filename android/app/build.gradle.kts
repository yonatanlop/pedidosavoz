import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Llave de firma de release. Vive fuera del repo; "android/keystore.properties"
// (ignorado por git) dice donde esta. Todas las versiones deben firmarse con la
// misma llave: si no, los celulares no pueden actualizar encima.
val datosFirma = Properties().apply {
    val archivo = rootProject.file("keystore.properties")
    if (archivo.exists()) archivo.inputStream().use { load(it) }
}
val hayFirma = datosFirma.getProperty("storeFile") != null

android {
    namespace = "com.pedidosavoz.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pedidosavoz.app"
        minSdk = 26
        targetSdk = 35
        // Subir versionCode en CADA version que se publique.
        versionCode = 5
        versionName = "1.2.1"
    }

    signingConfigs {
        if (hayFirma) {
            create("release") {
                storeFile = file(datosFirma.getProperty("storeFile"))
                storePassword = datosFirma.getProperty("storePassword")
                keyAlias = datosFirma.getProperty("keyAlias")
                keyPassword = datosFirma.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hayFirma) signingConfig = signingConfigs.getByName("release")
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

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// Compila el APK firmado y lo deja, junto con version.json, en deploy/apk/
// (la carpeta que el servidor publica en /descargas/).
tasks.register("publicarApk") {
    dependsOn("assembleRelease")
    doLast {
        check(hayFirma) { "Falta android/keystore.properties: no se publica un APK sin firmar" }
        val codigo = android.defaultConfig.versionCode!!
        val origen = layout.buildDirectory.file("outputs/apk/release/app-release.apk").get().asFile
        val carpeta = rootProject.file("../deploy/apk").apply { mkdirs() }
        val nombre = "pedidosavoz-$codigo.apk"
        origen.copyTo(carpeta.resolve(nombre), overwrite = true)
        val sha256 = MessageDigest.getInstance("SHA-256").digest(origen.readBytes())
            .joinToString("") { "%02x".format(it) }
        carpeta.resolve("version.json").writeText(
            """{"versionCode":$codigo,"versionName":"${android.defaultConfig.versionName}","apk":"$nombre","sha256":"$sha256"}""" + "\n"
        )
        println("Listo: ${carpeta.canonicalPath} -> $nombre y version.json")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")

    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Almacenamiento cifrado del token de sesion en el dispositivo.
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
