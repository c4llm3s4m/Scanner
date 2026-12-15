import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.siam.perpradarscanner"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.siam.perpradarscanner"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**", "okhttp3.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }

    testOptions {
        managedDevices {
            localDevices {
                create("emulatorApi37") {
                    device = "Medium Phone"
                    apiLevel = 37
                    systemImageSource = "google-atd"
                    testedAbi = "x86_64"
                }
            }
        }
    }
}

val protectedPhysicalModelTokens = listOf("23043rp34g", "pipa", "c6d4df")
val localPropsFile = rootProject.file("local.properties")
val sdkDirFromLocalProps: String? = if (localPropsFile.exists()) {
    localPropsFile.readLines()
        .firstOrNull { it.startsWith("sdk.dir=") }
        ?.substringAfter("sdk.dir=")
        ?.replace("\\\\", "\\")
        ?.replace("\\:", ":")
        ?.trim()
} else {
    null
}
val sdkDirEnv: String? = providers.environmentVariable("ANDROID_SDK_ROOT").orNull
    ?: providers.environmentVariable("ANDROID_HOME").orNull
val resolvedAdbCommand: String = run {
    val sdkPath = sdkDirFromLocalProps ?: sdkDirEnv
    val isWindows = System.getProperty("os.name").lowercase().contains("win")
    val exeName = if (isWindows) "adb.exe" else "adb"
    val candidate = sdkPath?.let { File(it, "platform-tools/$exeName") }
    if (candidate != null && candidate.exists()) candidate.absolutePath else "adb"
}
val allowEmulatorDeviceTargetProp: String? =
    providers.gradleProperty("allowEmulatorDeviceTarget").orNull
val approvedEmulatorSerialProp: String? =
    providers.gradleProperty("approvedEmulatorSerial").orNull
val androidSerialEnv: String? =
    providers.environmentVariable("ANDROID_SERIAL").orNull

tasks.matching { task ->
    val n = task.name
    n.startsWith("connected") ||
        n.startsWith("install") ||
        n.startsWith("uninstall") ||
        n == "deviceAndroidTest" ||
        n == "deviceCheck"
}.configureEach {
    val taskName = name
    val adbCmd = resolvedAdbCommand
    val allowFlag = allowEmulatorDeviceTargetProp
    val approvedSerial = approvedEmulatorSerialProp
    val envSerial = androidSerialEnv
    val forbiddenTokens = protectedPhysicalModelTokens
    doFirst {
        if (!allowFlag.equals("true", ignoreCase = true)) {
            throw GradleException(
                "DEVICE SAFETY GUARD: Unrestricted device task '$taskName' is blocked to protect " +
                    "physical tablet 23043RP34G. Use GMD ':app:emulatorApi37DebugAndroidTest', or " +
                    "explicitly pass -PallowEmulatorDeviceTarget=true " +
                    "-PapprovedEmulatorSerial=<emulator-serial> with matching ANDROID_SERIAL=<emulator-serial>."
            )
        }
        val approved = approvedSerial?.trim().orEmpty()
        val envTarget = envSerial?.trim().orEmpty()
        if (approved.isEmpty() || envTarget.isEmpty()) {
            throw GradleException(
                "DEVICE SAFETY GUARD: Ambiguous or implicit device selection for '$taskName'. " +
                    "Both -PapprovedEmulatorSerial and ANDROID_SERIAL must be explicitly set to the same emulator serial."
            )
        }
        if (approved != envTarget) {
            throw GradleException(
                "DEVICE SAFETY GUARD: Target mismatch for '$taskName': " +
                    "-PapprovedEmulatorSerial='$approved' != ANDROID_SERIAL='$envTarget'."
            )
        }
        val lowerSerial = approved.lowercase()
        if (!lowerSerial.startsWith("emulator-") || forbiddenTokens.any { lowerSerial.contains(it) }) {
            throw GradleException(
                "DEVICE SAFETY GUARD: Rejected non-emulator or protected device serial '$approved' for '$taskName'."
            )
        }

        fun runAdb(vararg args: String): String {
            val proc = ProcessBuilder(listOf(adbCmd) + args.toList())
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader().use { it.readText() }
            val code = proc.waitFor()
            if (code != 0) {
                throw GradleException(
                    "DEVICE SAFETY GUARD: adb ${args.joinToString(" ")} failed (exit $code): $output"
                )
            }
            return output
        }

        val devicesOut = runAdb("devices", "-l")
        val matchingLines = devicesOut.lineSequence()
            .map { it.trim() }
            .filter { line -> line.startsWith(approved) && line.split(Regex("\\s+")).getOrNull(1) == "device" }
            .toList()
        if (matchingLines.size != 1) {
            throw GradleException(
                "DEVICE SAFETY GUARD: Expected exactly 1 connected 'device' entry for '$approved', found ${matchingLines.size}.\n$devicesOut"
            )
        }
        val deviceLine = matchingLines.single().lowercase()
        if (forbiddenTokens.any { deviceLine.contains(it) }) {
            throw GradleException(
                "DEVICE SAFETY GUARD: Protected physical tablet token detected on target line '$deviceLine'."
            )
        }

        val qemuProp = runAdb("-s", approved, "shell", "getprop", "ro.kernel.qemu").trim()
        val modelProp = runAdb("-s", approved, "shell", "getprop", "ro.product.model").trim().lowercase()
        val deviceProp = runAdb("-s", approved, "shell", "getprop", "ro.product.device").trim().lowercase()
        if (qemuProp != "1" || forbiddenTokens.any { modelProp.contains(it) || deviceProp.contains(it) }) {
            throw GradleException(
                "DEVICE SAFETY GUARD: Target '$approved' failed emulator verification " +
                    "(ro.kernel.qemu='$qemuProp', model='$modelProp', device='$deviceProp')."
            )
        }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
