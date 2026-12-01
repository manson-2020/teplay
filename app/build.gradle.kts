import java.util.zip.ZipFile
import org.gradle.work.DisableCachingByDefault

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Local provisioning stays out of version control. An environment override takes precedence.
val localAuthenticationAssets = providers.environmentVariable("TEPLAY_AUTH_ASSETS_DIR")
    .orNull?.let { file(it).canonicalFile }
    ?: rootProject.file(".local/auth-assets").takeIf { it.exists() }?.canonicalFile

// Optional provisioned HTTPS identity (.local/https_cert.zip with fullchain.pem + privkey.pem);
// builds without the file ship only the self-signed default certificate.
val localHttpsCertZip = rootProject.file(".local/https_cert.zip").takeIf { it.exists() }
val httpsCertAssets = file(layout.buildDirectory.get().asFile.resolve("generated/https-cert-assets"))
val copyHttpsCert by tasks.registering(Copy::class) {
    localHttpsCertZip?.let { from(it) }
    into(httpsCertAssets)
}

// mitmproxy-style combined PEM: one unencrypted CA key, then an ordered certificate path.
// Only this explicit file is copied; the containing directory is never added to assets.
val localHttpsCa = providers.environmentVariable("TEPLAY_HTTPS_CA_PEM")
    .orNull?.let { rootProject.file(it).canonicalFile }
    ?: rootProject.file(".local/https-ca/emudhra-ca.pem").takeIf { it.exists() }?.canonicalFile

// Signing is opt-in: all four variables must be non-blank. CI exports them even when the
// repository secrets are missing, and an empty keystore path must not enable signing.
val hasSigningEnvironment = listOf(
    "ANDROID_KEYSTORE_PATH",
    "ANDROID_KEYSTORE_PASSWORD",
    "ANDROID_KEY_ALIAS",
    "ANDROID_KEY_PASSWORD",
).all { !providers.environmentVariable(it).orNull.isNullOrBlank() }

@DisableCachingByDefault(because = "Contains locally provisioned CA private key material")
abstract class BundleHttpsCa : DefaultTask() {
    @get:InputFile @get:Optional @get:PathSensitive(PathSensitivity.NONE)
    abstract val sourcePem: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun bundle() {
        val destination = outputDirectory.get().asFile
        check(!destination.exists() || destination.deleteRecursively()) {
            "Could not clear generated HTTPS CA assets"
        }
        destination.mkdirs()
        val source = sourcePem.orNull?.asFile ?: return
        check(source.length() in 1..(2 * 1024 * 1024).toLong()) {
            "HTTPS CA PEM must be nonempty and at most 2 MiB"
        }
        val bytes = source.readBytes()
        try {
            val text = bytes.toString(Charsets.UTF_8)
            check(Regex("-----BEGIN (?:RSA |EC )?PRIVATE KEY-----").findAll(text).count() == 1 &&
                "-----BEGIN CERTIFICATE-----" in text && "ENCRYPTED" !in text) {
                "HTTPS CA PEM must contain one unencrypted RSA/EC private key and a CA certificate chain"
            }
            destination.resolve("web-tls/emudhra-ca.pem").apply {
                parentFile.mkdirs()
                writeBytes(bytes)
            }
        } finally { bytes.fill(0) }
    }
}

val bundleHttpsCa by tasks.registering(BundleHttpsCa::class) {
    group = "build"
    description = "Bundle an optional locally provisioned HTTPS signing CA."
    localHttpsCa?.let { sourcePem.set(it) }
    outputDirectory.set(layout.buildDirectory.dir("generated/https-ca/assets"))

}

android {
    namespace = "com.manson.teplay"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        // teplay owns its applicationId; the debug variant appends ".debug" so both can coexist.
        applicationId = "com.manson.teplay"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // The CarPlay engine ships arm64 only; keeping other ABIs would install but fail on
        // System.loadLibrary("teplay-rtc"). Matching the filter also trims ~15 MB of unused libs.
        ndk { abiFilters += listOf("arm64-v8a") }

    }


    localAuthenticationAssets?.let { sourceSets.getByName("main").assets.srcDir(it) }
    sourceSets.getByName("main").assets.srcDir(httpsCertAssets)

    signingConfigs {
        create("release") {
            // Empty strings are not valid paths; fall back to a placeholder that only fails
            // if signing is actually requested (release builds without the env stay readable).
            storeFile = file(
                providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull
                    ?.takeIf { it.isNotBlank() }
                    ?: "missing-release-keystore.jks",
            )
            storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull.orEmpty()
            keyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").orNull.orEmpty()
            keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull.orEmpty()
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // CI exports these four even when the secrets are unset, which leaves them as empty
            // strings; an empty value still counts as "present", so check for non-blank instead.
            if (hasSigningEnvironment) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            optimization {
                enable = false
            }
            signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(bundleHttpsCa, BundleHttpsCa::outputDirectory)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(project(":host"))
    implementation(project(":engine"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Only explicitly provisioned authentication assets and the generated HTTPS CA are allowed.
val credentialAssets = files(android.sourceSets.flatMap { source ->
    source.assets.directories.map { directory ->
        fileTree(directory) {
            include("**/offline-mfi/**", "**/*.pk8", "**/*.p7b", "**/*.key",
                "**/*.pem", "**/*.p12", "**/*.pfx", "**/*.jks", "**/*.keystore")
        }
    }
}, bundleHttpsCa.map { it.outputDirectory.asFileTree })
val rejectBundledCredentials by tasks.registering {
    group = "verification"
    description = "Reject unexpected credential files in APK assets."
    val filesToCheck = credentialAssets
    val allowedAuthentication = localAuthenticationAssets?.let { dir ->
        listOf("identity.pk8", "certificate.p7b").map { dir.resolve("offline-mfi/$it").canonicalFile }.toSet()
    } ?: emptySet()
    val allowed = allowedAuthentication + if (localHttpsCa != null) setOf(
        bundleHttpsCa.get().outputDirectory.get().asFile.resolve("web-tls/emudhra-ca.pem").canonicalFile
    ) else emptySet()
    dependsOn(bundleHttpsCa)
    inputs.files(filesToCheck)
    dependsOn(copyHttpsCert)
    doLast {
        check(allowed.all { it.isFile }) { "Explicit local runtime assets are incomplete" }
        val unexpected = filesToCheck.files.filter { it.canonicalFile !in allowed }
        check(unexpected.isEmpty()) { "Unexpected credential files in APK assets" }
    }
}
tasks.named("preBuild") { dependsOn(rejectBundledCredentials, copyHttpsCert) }

// Source-only builds remain useful for CI; device delivery must verify the actual ZIP.
// Debug and release share the same check: the CarPlay identity must be byte-identical to the
// locally provisioned copy, otherwise the phone cannot pair with the iPhone.
fun provisionedApkTask(buildType: String) {
    val capitalized = buildType.replaceFirstChar { it.uppercase() }
    tasks.register("assembleProvisioned$capitalized") {
        group = "build"
        description = "Build the $buildType APK and verify its locally provisioned authentication assets."
        dependsOn("assemble$capitalized")
        val assetDirectory = localAuthenticationAssets
        val apk = layout.buildDirectory.file("outputs/apk/$buildType/app-$buildType.apk")
        inputs.files(credentialAssets)
        inputs.file(apk)
        doLast {
            check(assetDirectory != null) {
                "Set TEPLAY_AUTH_ASSETS_DIR or provide .local/auth-assets before delivering this APK"
            }
            check(apk.get().asFile.isFile) { "Missing $buildType APK at ${apk.get().asFile}" }
            ZipFile(apk.get().asFile).use { archive ->
                for (name in listOf("identity.pk8", "certificate.p7b")) {
                    val source = assetDirectory.resolve("offline-mfi/$name")
                    val entry = archive.getEntry("assets/offline-mfi/$name")
                    check(source.isFile && entry != null) {
                        "$capitalized APK is missing a provisioned authentication asset"
                    }
                    val packaged = archive.getInputStream(entry).use { it.readBytes() }
                    check(packaged.isNotEmpty() && packaged.contentEquals(source.readBytes())) {
                        "$capitalized APK authentication asset does not match local provisioning"
                    }
                }
            }
            logger.lifecycle("Verified $buildType APK runtime authentication assets.")
        }
    }
}

provisionedApkTask("debug")
provisionedApkTask("release")
