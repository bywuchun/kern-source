import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Explicit isolated native x86_64 preview; normal ARM64 APK remains the default.
val qaX86 = providers.gradleProperty("kernQaX86").orNull == "true"
val qaUniversal = providers.gradleProperty("kernQaUniversal").orNull == "true"
val qaAllAbis = providers.gradleProperty("kernQaAllAbis").orNull == "true"
require(listOf(qaX86,qaUniversal,qaAllAbis).count { it } <= 1) { "只能选择一种独立诊断包" }
val runtimeAbis = when {
    qaAllAbis -> listOf("armeabi-v7a","arm64-v8a","x86","x86_64")
    qaUniversal -> listOf("arm64-v8a","x86_64")
    qaX86 -> listOf("x86_64")
    else -> listOf("arm64-v8a")
}
val runtimeAbi = if (runtimeAbis.size > 1) "multi" else runtimeAbis.single()
val preparedRuntimeDir = if ("x86_64" in runtimeAbis) {
    require(providers.gradleProperty("kernPreview").orNull == "true" &&
        providers.gradleProperty("kernTest").orNull != "true" &&
        providers.gradleProperty("kernPure").orNull != "false") {
        "多架构和 x86_64 诊断仅允许显式纯净预览构建"
    }
    val key=if(qaAllAbis)"kernQaAllRuntimeDir" else "kernQaX86RuntimeDir"
    val configured = providers.gradleProperty(key).orNull
        ?: error("请先准备经过固定校验的对应原生运行库：$key")
    file(configured).also { dir ->
        val expected = mapOf(
            "x86_64" to mapOf(
                "libproot.so" to "0c08f4264430a1e0ad4c2ec4ee6f4342989d123b5a406672a052a7e3d6de0d26",
                "libloader.so" to "a836b0569c84b1661333d16bacf6b396ff08fea816a5c936a82e08ddeeca8341",
                "libtalloc.so" to "55a7bca674cb1dc0ed5630d777684fab7a66831ad4550af5d11ddce242c4ff42",
                "libandroid-shmem.so" to "092926060298acd3778e6239033d7aef1280dcb59aebe021a3719612e6a3465f"),
            "armeabi-v7a" to mapOf(
                "libproot.so" to "10413103ddc33a9ddc7f3e8797e238430bdbc34ca84a2b1af339aaee7d537a8c",
                "libloader.so" to "7c3d9f74b8c8a87c46766d8bbeebeabf24cc4de507690ab04ba7f0190a598500",
                "libtalloc.so" to "f3a40659215acfd5df2557a75b759efa8a0d304da41d0b4654987792234de591",
                "libandroid-shmem.so" to "ef35602fa6c8bca9081af1594fabeacbd98b6e8921dd6be54484291933b8040f"),
            "x86" to mapOf(
                "libproot.so" to "a73e4c15fbe761aac36cf74129cbb4514b5616fd83a22ac25902c2412b5de5f3",
                "libloader.so" to "8edc6f1cf6d0fe8bd9f47c416a2e770fd046bf3fd81f2739e2826344fab1d947",
                "libtalloc.so" to "9cd36e5f56c3f0b4b2ea7faddc628632afdca5909190d57ea64683f25b5a4940",
                "libandroid-shmem.so" to "85e80294b21e90cf02024d27a1f76fb37c81b633a6e532015db943cb27e92445")
        ).filterKeys { it in runtimeAbis }
        val allLibs=File(dir,"jniLibs")
        require(allLibs.listFiles()?.map { it.name }?.toSet()==expected.keys){"运行库架构目录缺失或包含未知文件"}
        expected.forEach { (abi,binaries) ->
            val libs = File(allLibs,abi)
            require(libs.isDirectory && libs.canonicalFile.parentFile==allLibs.canonicalFile)
            require(libs.listFiles()?.map { it.name }?.toSet() == binaries.keys) { "运行库缺失或包含未知文件：$abi" }
            binaries.forEach { (name,digest) ->
                val binary = File(libs,name)
                require(binary.isFile && binary.canonicalFile.parentFile==libs.canonicalFile)
                val actual=MessageDigest.getInstance("SHA-256").digest(binary.readBytes())
                    .joinToString(""){"%02x".format(it.toInt() and 255)}
                require(actual==digest){"运行库校验失败：$abi/$name"}
            }
        }
        require(File(dir,"assets/runtime-x86-provenance.json").isFile){"缺少 x86_64 运行库来源记录"}
        if(qaAllAbis)require(File(dir,"assets/runtime-four-abi-provenance.json").isFile){"缺少四架构运行库来源记录"}
    }
} else null

val ptyDir = layout.buildDirectory.dir("generated/kernPty")
val buildKernPtyTargets = runtimeAbis.map { abi ->
    tasks.register<Exec>("buildKernPty_" + abi.replace('-','_')) {
        val src = file("src/main/cpp/pty.c")
        val script = rootProject.file("tools/build_pty.py")
        val output = ptyDir.get().file("$abi/libkernpty.so").asFile
        inputs.files(src, script)
        inputs.property("runtimeAbi", abi)
        outputs.file(output)
        val ndk = providers.environmentVariable("ANDROID_NDK_HOME").orNull
            ?: File(android.sdkDirectory, "ndk/26.1.10909125").absolutePath
        commandLine("python3", script, ndk, output, abi)
    }
}
val buildKernPty by tasks.registering { dependsOn(buildKernPtyTargets) }
tasks.named("preBuild").configure { dependsOn(buildKernPty) }

// Pure distribution excludes the optional legacy offline Alpine image by default.
// Keep the original resources available for explicit compatibility builds.
val pureBuild = providers.gradleProperty("kernPure").map { it != "false" }.orElse(true)
val pureAssets = layout.buildDirectory.dir("generated/kernPureAssets")
val prepareKernPureAssets by tasks.registering(Sync::class) {
    from("src/main/assets") { exclude("alpine.zip", "layout.json") }
    into(pureAssets)
}
if (pureBuild.get()) tasks.named("preBuild").configure { dependsOn(prepareKernPureAssets) }

// Small compile-only SDK bundle. Separate project, no host runtime classes or business plugins.
val sdkBundle by tasks.registering(Zip::class) {
    dependsOn(":sdk-stubs:jar")
    from(rootProject.file("sdk-stubs/build/libs/kern-trusted-api-v1.jar"))
    from(rootProject.file("sdk-stubs/README.md"))
    from(rootProject.file("sdk/可信内部插件协议-v1.md"))
    from(rootProject.file("sdk/动态卡片和参数表单-v1.md"))
    from(rootProject.file("sdk/C++原生插件开发-v3.md"))
    archiveFileName.set("kern-trusted-sdk-v1.zip")
    destinationDirectory.set(layout.buildDirectory.dir("generated/sdkBundle"))
    isPreserveFileTimestamps=false
    isReproducibleFileOrder=true
}
val sdkAssets=layout.buildDirectory.dir("generated/kernSdkAssets")
val prepareKernSdkAssets by tasks.registering(Sync::class){
    dependsOn(sdkBundle)
    from(sdkBundle.flatMap{it.archiveFile}){into("sdk")}
    into(sdkAssets)
}
tasks.named("preBuild").configure{dependsOn(prepareKernSdkAssets)}

android {
    if (pureBuild.get()) sourceSets.getByName("main").assets.setSrcDirs(listOf(pureAssets))
    sourceSets.getByName("main").assets.srcDir(sdkAssets)
    sourceSets.getByName("main").jniLibs.srcDir(ptyDir)
    preparedRuntimeDir?.let { dir ->
        sourceSets.getByName("main").jniLibs.srcDir(File(dir,"jniLibs"))
        sourceSets.getByName("main").assets.srcDir(File(dir,"assets"))
    }
    namespace = "com.kern.agent"
    compileSdk = 35

    defaultConfig {
        val preview = providers.gradleProperty("kernPreview").orNull == "true"
        val testPackage = providers.gradleProperty("kernTest").orNull == "true"
        require(!(preview && testPackage)) { "测试包与预览包不能同时选择" }
        applicationId = when { qaAllAbis -> "com.kern.agent.qa.fourabi"; qaUniversal -> "com.kern.agent.qa.universal"; qaX86 -> "com.kern.agent.qa.x86"; testPackage -> "com.kern.agent.test"; preview -> "com.kern.agent.preview.test06"; else -> "com.kern.agent" }
        manifestPlaceholders["kernLabel"] = when { qaAllAbis -> "KERN Four ABI QA"; qaUniversal -> "KERN Universal QA"; qaX86 -> "KERN x86 QA"; testPackage -> "KERN 测试版"; preview -> "KERN test06"; else -> "KERN" }
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = if (testPackage) 14 else if (preview) 22 else 9
        versionName = when { testPackage -> "0.5.1-test05"; preview -> "0.1.0-test06"; else -> "0.5.0" }
        ndk { abiFilters.addAll(runtimeAbis) }
        buildConfigField("String","KERN_RUNTIME_ABI","\"$runtimeAbi\"")
        buildConfigField("String","KERN_RUNTIME_ABIS","\""+runtimeAbis.joinToString(",")+"\"")
    }

    if (providers.gradleProperty("kernTest").orNull == "true") {
        // The independently approved test key is restored privately outside this project.
        // No fallback to a newly generated key, no production signing key or credentials in source.
        val keyPath = providers.environmentVariable("KERN_TEST_KEYSTORE").orNull
            ?: error("请设置已批准的独立测试签名文件 KERN_TEST_KEYSTORE")
        val keyFile = File(keyPath)
        require(keyFile.isFile) { "独立测试签名文件未恢复" }
        signingConfigs.getByName("debug") { storeFile = keyFile }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging.jniLibs {
        useLegacyPackaging = true
        keepDebugSymbols += "**/*.so"
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// Diagnostic-only multi-ABI/native x86 variants must never produce a release build.
if(qaX86 || qaUniversal || qaAllAbis) {
    androidComponents {
        beforeVariants(selector().withBuildType("release")) { variant -> variant.enable = false }
    }
}

// Keep Kotlin bytecode aligned with Android Java compileOptions regardless of host JDK.
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Optional Shizuku/Sui connection and permission status, official version pinned.
    // No privileged binder, UserService or process execution exposed to Agent/plugin APIs.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // Native offline voice recognition. Model downloaded only at user request.
    implementation("com.alphacephei:vosk-android:0.3.75") { exclude(group="net.java.dev.jna",module="jna") }
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    // Isolated 16 KiB diagnostic candidate: preserve existing Compose/Haze versions.
    implementation("androidx.graphics:graphics-path:1.1.0")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    // Haze 1.1.1 matches Kotlin 2.0.21 and Compose 1.7; actual source-backed blur, Apache-2.0.
    implementation("dev.chrisbanes.haze:haze-android:1.1.1") {
        // Android-specific artifact already uses our real AndroidX Compose UI/foundation.
        exclude(group="org.jetbrains.compose.ui",module="ui")
        exclude(group="org.jetbrains.compose.foundation",module="foundation")
    }
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test.espresso:espresso-core:3.5.1")
}
