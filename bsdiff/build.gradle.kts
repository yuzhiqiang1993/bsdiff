import org.gradle.internal.os.OperatingSystem
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import java.io.File

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.vanniktech.publish)
}

group = "com.xeonyu"
version = "2.0.0"

val nativeRootDir = rootProject.file("native")

val nativeCoreSources = listOf(
    "src/xeon_sha256.c",
    "src/xeon_codec.c",
    "src/xeon_stream.c",
    "src/xeon_bsdiff.c",
    "src/xeon_bspatch.c",
    "third_party/bzip2/blocksort.c",
    "third_party/bzip2/bzlib.c",
    "third_party/bzip2/compress.c",
    "third_party/bzip2/crctable.c",
    "third_party/bzip2/decompress.c",
    "third_party/bzip2/huffman.c",
    "third_party/bzip2/randtable.c",
    "third_party/libdivsufsort/divsufsort.c",
    "third_party/libdivsufsort/sssort.c",
    "third_party/libdivsufsort/trsort.c",
    "third_party/libdivsufsort/utils.c",
    "third_party/zstd/zstd.c",
).map { File(nativeRootDir, it) }

val nativeIncludeDirs = listOf(
    "include",
    "src",
    "third_party/bzip2",
    "third_party/libdivsufsort",
    "third_party/zstd",
).map { File(nativeRootDir, it) }

fun resolveCmakeExecutable(): File {
    val pathEnv = System.getenv("PATH").orEmpty().split(File.pathSeparator)
    val candidates = mutableListOf<File>()
    val binName = if (OperatingSystem.current().isWindows) "cmake.exe" else "cmake"
    pathEnv.forEach { dir ->
        if (dir.isNotBlank()) candidates.add(File(dir, binName))
    }
    val sdkRoots = listOfNotNull(
        System.getenv("ANDROID_SDK_ROOT"),
        System.getenv("ANDROID_HOME"),
        File(System.getProperty("user.home"), "Library/Android/sdk").absolutePath,
        File(System.getProperty("user.home"), "Android/Sdk").absolutePath,
    ).distinct()
    sdkRoots.forEach { sdk ->
        val cmakeBase = File(sdk, "cmake")
        if (cmakeBase.isDirectory) {
            cmakeBase.listFiles()
                ?.filter { it.isDirectory }
                ?.sortedByDescending { it.name }
                ?.forEach { verDir ->
                    candidates.add(File(verDir, "bin/$binName"))
                }
        }
    }
    return candidates.firstOrNull { it.isFile && it.canExecute() }
        ?: error("Unable to locate CMake executable. Install CMake or Android SDK CMake.")
}

fun hostOsArchClassifier(): Pair<String, String> {
    val os = OperatingSystem.current()
    val osName = when {
        os.isMacOsX -> "macos"
        os.isLinux -> "linux"
        os.isWindows -> "windows"
        else -> error("Unsupported host OS: ${os.name}")
    }
    val rawArch = System.getProperty("os.arch").lowercase()
    val archName = when {
        rawArch.contains("aarch64") || rawArch.contains("arm64") -> "aarch64"
        rawArch.contains("x86_64") || rawArch.contains("amd64") -> "x86_64"
        else -> rawArch
    }
    return osName to archName
}

val jvmNativeResourcesDir = layout.buildDirectory.dir("generated/jvm-native")
val prebuiltJvmNativeDir = providers.gradleProperty("xeon.jvmNativeDir")
    .orElse(providers.environmentVariable("XEON_JVM_NATIVE_DIR"))
    .map { path -> rootProject.file(path) }

val buildJvmNativeLib = tasks.register("buildJvmNativeLib") {
    group = "build"
    description = "Compiles the JNI shared library for the current JVM host OS/arch and packages it as resources."

    inputs.files(nativeCoreSources)
    inputs.file(File(nativeRootDir, "src/xeon_bsdiff_jni.c"))
    inputs.file(File(nativeRootDir, "CMakeLists.txt"))
    inputs.dir(File(nativeRootDir, "include"))
    inputs.property(
        "prebuiltJvmNativeDir",
        prebuiltJvmNativeDir.map { dir -> dir.absolutePath }.orElse(""),
    )
    outputs.dir(jvmNativeResourcesDir)

    doLast {
        val cmakeExe = resolveCmakeExecutable()
        val ninjaExe = File(cmakeExe.parentFile, if (OperatingSystem.current().isWindows) "ninja.exe" else "ninja")
        val cmakeBuildDir = layout.buildDirectory.dir("native-jvm").get().asFile
        cmakeBuildDir.mkdirs()

        val configArgs = mutableListOf(
            cmakeExe.absolutePath,
            "-S", nativeRootDir.absolutePath,
            "-B", cmakeBuildDir.absolutePath,
            "-DCMAKE_BUILD_TYPE=Release",
            "-DXEON_BUILD_JNI=ON",
            "-DXEON_BUILD_CLI=OFF",
            "-DXEON_BUILD_TESTS=OFF",
        )
        if (ninjaExe.isFile && ninjaExe.canExecute()) {
            configArgs += listOf("-G", "Ninja", "-DCMAKE_MAKE_PROGRAM=${ninjaExe.absolutePath}")
        }

        val configureProc = ProcessBuilder(configArgs)
            .apply {
                environment()["JAVA_HOME"] = System.getProperty("java.home")
                inheritIO()
            }
            .start()
        check(configureProc.waitFor() == 0) { "CMake configure failed for JVM native library" }

        val buildProc = ProcessBuilder(
            cmakeExe.absolutePath,
            "--build", cmakeBuildDir.absolutePath,
            "--target", "xeon_bsdiff",
            "--config", "Release",
            "--parallel",
        ).inheritIO().start()
        check(buildProc.waitFor() == 0) { "CMake build failed for JVM native library" }

        val (osName, archName) = hostOsArchClassifier()
        val libFileName = when (osName) {
            "macos" -> "libxeon_bsdiff.dylib"
            "linux" -> "libxeon_bsdiff.so"
            "windows" -> "xeon_bsdiff.dll"
            else -> error("Unsupported OS: $osName")
        }
        val builtLib = listOf(
            File(cmakeBuildDir, libFileName),
            File(cmakeBuildDir, "Release/$libFileName"),
        ).firstOrNull { it.isFile }
            ?: error("Built JVM native library not found: $libFileName in ${cmakeBuildDir.absolutePath}")

        val destDir = jvmNativeResourcesDir.get().asFile.resolve("META-INF/native/$osName-$archName")
        destDir.mkdirs()
        builtLib.copyTo(File(destDir, libFileName), overwrite = true)

        // 汇总 CI 多端预编译的原生库（如 linux-x86_64、windows-x86_64、macos-x86_64）一并打入 JVM JAR
        val extraDir = prebuiltJvmNativeDir.orNull
        if (extraDir != null && extraDir.isDirectory) {
            val nativeTargetRoot = jvmNativeResourcesDir.get().asFile.resolve("META-INF/native")
            extraDir.walkTopDown()
                .filter { file -> file.isFile }
                .forEach { file ->
                    val relPath = file.relativeTo(extraDir).path.removePrefix("META-INF/native/")
                    val target = File(nativeTargetRoot, relPath)
                    target.parentFile.mkdirs()
                    file.copyTo(target, overwrite = true)
                }
        }
    }
}

val prebuiltNativeStaticDir = providers.gradleProperty("xeon.nativeStaticDir")
    .orElse(providers.environmentVariable("XEON_NATIVE_STATIC_DIR"))
    .map { path -> rootProject.file(path) }

fun hasPrebuiltStaticLib(targetName: String): Boolean {
    val base = prebuiltNativeStaticDir.orNull ?: return false
    return File(base, "$targetName/libxeon_bsdiff_core.a").isFile
}

fun canBuildStaticTarget(targetName: String, sdkName: String?): Boolean {
    if (hasPrebuiltStaticLib(targetName)) {
        return true
    }
    val os = OperatingSystem.current()
    return if (sdkName != null) {
        os.isMacOsX
    } else {
        os.isLinux
    }
}

fun registerStaticLibTask(
    targetName: String,
    sdkName: String?,
    arch: String,
    minVersionFlag: String?,
): TaskProvider<Task> {
    val outDir = layout.buildDirectory.dir("native-static/$targetName")
    val outLib = outDir.map { it.file("libxeon_bsdiff_core.a") }
    val objDir = layout.buildDirectory.dir("native-static/$targetName/obj")

    return tasks.register("buildNativeStaticLib_${targetName}") {
        group = "build"
        description = "Builds or stages static C11 core library for Kotlin/Native target $targetName."

        inputs.files(nativeCoreSources)
        inputs.dir(File(nativeRootDir, "include"))
        inputs.dir(File(nativeRootDir, "src"))
        inputs.property(
            "prebuiltNativeStaticDir",
            prebuiltNativeStaticDir.map { dir -> dir.absolutePath }.orElse(""),
        )
        outputs.file(outLib)

        onlyIf { canBuildStaticTarget(targetName, sdkName) }

        doLast {
            val outputArchive = outLib.get().asFile
            outputArchive.parentFile.mkdirs()

            val prebuilt = prebuiltNativeStaticDir.orNull
                ?.let { dir -> File(dir, "$targetName/libxeon_bsdiff_core.a") }
                ?.takeIf { file -> file.isFile }
            if (prebuilt != null) {
                prebuilt.copyTo(outputArchive, overwrite = true)
                return@doLast
            }

            val objectsDir = objDir.get().asFile
            objectsDir.mkdirs()

            val ccCmd = if (sdkName != null) {
                listOf("xcrun", "--sdk", sdkName, "clang")
            } else {
                listOf("cc")
            }
            val arCmd = if (sdkName != null) {
                listOf("xcrun", "--sdk", sdkName, "ar")
            } else {
                listOf("ar")
            }

            val objFiles = mutableListOf<File>()
            nativeCoreSources.forEach { src ->
                val relSafeName = src.relativeTo(nativeRootDir).path.replace('/', '_').replace('\\', '_')
                val objFile = File(objectsDir, "$relSafeName.o")
                objFiles.add(objFile)

                val args = mutableListOf<String>()
                args.addAll(ccCmd)
                args.addAll(
                    listOf(
                        "-std=c11",
                        "-O3",
                        "-fPIC",
                        "-DHAVE_CONFIG_H=1",
                        "-D_FILE_OFFSET_BITS=64",
                        "-D_POSIX_C_SOURCE=200809L",
                        "-D_GNU_SOURCE",
                    )
                )
                if (sdkName != null) {
                    args.addAll(listOf("-arch", arch))
                }
                if (minVersionFlag != null) {
                    args.add(minVersionFlag)
                }
                nativeIncludeDirs.forEach { inc ->
                    args.add("-I${inc.absolutePath}")
                }
                args.addAll(listOf("-c", src.absolutePath, "-o", objFile.absolutePath))

                val proc = ProcessBuilder(args).inheritIO().start()
                check(proc.waitFor() == 0) { "Failed compiling ${src.name} for $targetName" }
            }

            if (outputArchive.exists()) {
                outputArchive.delete()
            }
            val arArgs = arCmd + listOf("rcs", outputArchive.absolutePath) + objFiles.map { it.absolutePath }
            val arProc = ProcessBuilder(arArgs).inheritIO().start()
            check(arProc.waitFor() == 0) { "Failed archiving static lib for $targetName" }
        }
    }
}

fun KotlinNativeTarget.configureXeonCInterop(
    sdkName: String?,
    arch: String,
    minVersionFlag: String?,
) {
    val targetName = name
    val staticTask = registerStaticLibTask(targetName, sdkName, arch, minVersionFlag)
    val staticDir = layout.buildDirectory.dir("native-static/$targetName")

    compilations.getByName("main").cinterops.create("xeonbsdiff") {
        definitionFile.set(project.file("src/nativeInterop/cinterop/xeon_bsdiff.def"))
        includeDirs(File(nativeRootDir, "include"))
        extraOpts("-libraryPath", staticDir.get().asFile.absolutePath)
    }
    tasks.matching { candidate ->
        candidate.name.contains(targetName, ignoreCase = true) &&
            candidate.name != staticTask.name
    }.configureEach {
        if (this.name.startsWith("cinteropXeonbsdiff")) {
            dependsOn(staticTask)
        }
        onlyIf { canBuildStaticTarget(targetName, sdkName) }
    }
}

kotlin {
    explicitApi()

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("jvmCommon") {
                withAndroidTarget()
                withJvm()
            }
        }
    }

    androidTarget {
        publishLibraryVariants("release")
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    macosArm64 {
        configureXeonCInterop(sdkName = "macosx", arch = "arm64", minVersionFlag = "-mmacosx-version-min=12.0")
    }
    macosX64 {
        configureXeonCInterop(sdkName = "macosx", arch = "x86_64", minVersionFlag = "-mmacosx-version-min=12.0")
    }
    iosArm64 {
        configureXeonCInterop(sdkName = "iphoneos", arch = "arm64", minVersionFlag = "-miphoneos-version-min=13.0")
    }
    iosSimulatorArm64 {
        configureXeonCInterop(sdkName = "iphonesimulator", arch = "arm64", minVersionFlag = "-mios-simulator-version-min=13.0")
    }
    iosX64 {
        configureXeonCInterop(sdkName = "iphonesimulator", arch = "x86_64", minVersionFlag = "-mios-simulator-version-min=13.0")
    }
    linuxX64 {
        configureXeonCInterop(sdkName = null, arch = "x86_64", minVersionFlag = null)
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmMain {
            resources.srcDir(jvmNativeResourcesDir)
        }
    }
}

tasks.named("jvmProcessResources") {
    dependsOn(buildJvmNativeLib)
}

android {
    namespace = "com.yzq.bsdiff"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }

        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DXEON_BUILD_JNI=ON",
                    "-DXEON_BUILD_CLI=OFF",
                    "-DXEON_BUILD_TESTS=OFF",
                )
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("../native/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

mavenPublishing {
    publishToMavenCentral(automaticRelease = true)
    if (providers.gradleProperty("signingInMemoryKey").isPresent ||
        providers.gradleProperty("signing.keyId").isPresent
    ) {
        signAllPublications()
    }
    coordinates(group.toString(), "bsdiff", version.toString())

    pom {
        name.set("XeonBsDiff")
        description.set("Modern Kotlin Multiplatform binary diff/patch engine with streaming low-memory bspatch, libdivsufsort, BSDIFF40 compatibility, and Zstd support.")
        url.set("https://github.com/yuzhiqiang1993/bsdiff")
        licenses {
            license {
                name.set("The Apache Software License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            }
        }
        developers {
            developer {
                id.set("yuzhiqiang1993")
                name.set("yuzhiqiang")
                url.set("https://github.com/yuzhiqiang1993")
            }
        }
        scm {
            url.set("https://github.com/yuzhiqiang1993/bsdiff")
            connection.set("scm:git:https://github.com/yuzhiqiang1993/bsdiff.git")
            developerConnection.set("scm:git:ssh://git@github.com:yuzhiqiang1993/bsdiff.git")
        }
    }
}
