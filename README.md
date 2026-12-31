# XeonBsDiff 2.0

基于纯 C11 核心的 **Kotlin Multiplatform** 二进制差分与合并库，支持 Android、JVM（桌面与服务端）、iOS、macOS、Linux 以及独立 C 命令行工具。

1.x 时代底层直接封装的是 2005 年原版 `bsdiff 4.3`。放到现在的工程里，大文件合并直接整包 `malloc` 容易 OOM，遇到坏补丁还会调用 `err()/exit()` 把整个宿主进程带走，32 位大文件寻址、校验和与跨端复用也都没解决。2.0 把底层推倒重来，拆出了不依赖 JNI 和 Android 的纯 C11 引擎，上层用 KMP 统一封装。

## 2.0 改了什么

- **全平台 KMP**：同一套 C11 代码同时服务 Android（JNI，默认开启 Android 15+ 16KB ELF 页对齐）、JVM 桌面与服务端（内嵌各平台动态库自动解包加载，方便后端出补丁、端侧合并）、iOS / macOS / Linux（Kotlin/Native `cinterop` 静态链接），并附带独立 `xeon-bsdiff` 命令行工具。
- **低内存流式 `bspatch`**：去掉全量 `malloc(old)` 和 `malloc(new)`，改为 64KB 分块流式读写。合并几百 MB 的大包，内存占用也能稳在几 MB 左右。
- **零崩溃与安全兜底**：彻底删掉 `err()` / `errx()` 杀进程的写法，补上 `CVE-2014-9862` 的负值与整数溢出检查。文件不存在、旧包错配、补丁截断或校验失败，全都通过密封类型 `BsDiffError` 返回。
- **双容器 + 多压缩通道**：
  - `BSDIFF40` + `BZIP2`：与 Linux / macOS / FreeBSD 系统自带的 `bsdiff` / `bspatch` 字节级互通。
  - `XBSDIF20` + `ZSTD` / `BZIP2` / `NONE`：96 字节扩展头内置旧文件前 8 字节 SHA-256 指纹与新文件完整 SHA-256，合并时看魔数自动识别并做前置和结果校验。
- **`libdivsufsort` 后缀排序**：替换旧版 `qsufsort`，索引内存降到 `4 × oldSize` 字节，差分速度明显快一截。
- **统一的协程与扩展 API**：统一 `(old, new, patch)` 与 `(old, patch, output)` 参数顺序；支持协程取消直达原生循环、6 阶段实时进度、临时文件原子替换、Android 10+ SAF `Uri` 零拷贝（`diffUri` / `patchUri` / `inspectUri`），以及不落盘的 `ByteArray` 内存接口。

---

## 目录结构

```text
├── native/              # 纯 C11 核心引擎（xeon_bsdiff_core）、JNI 桥、独立 CLI 与 C 测试
│   ├── include/         # 公开 C ABI 头文件 xeon_bsdiff.h
│   ├── src/             # 流式 diff/patch、bzip2/zstd/none 编解码、SHA-256、JNI
│   ├── cli/             # 独立命令行工具 xeon-bsdiff
│   ├── tests/           # 原生 C 自动化测试套
│   └── third_party/     # bzip2 1.0.8、libdivsufsort、zstd 1.5.7（精简单文件）
├── bsdiff/              # KMP 核心库模块（com.xeonyu:bsdiff:2.0.0）
│   ├── commonMain       # BsDiff / BsDiffEngine / DiffOptions / PatchOptions / BsDiffError
│   ├── jvmCommonMain    # Android 与 JVM 共用的 JNI 桥接（com.yzq.bsdiff.core）
│   ├── androidMain      # AndroidNativeLoader 与 SAF Uri 零拷贝扩展
│   ├── jvmMain          # 自动解包加载 META-INF/native/<os>-<arch>
│   └── nativeMain       # iOS / macOS / Linux cinterop 静态链接实现
├── sample/              # Compose Multiplatform 跨平台示例应用（MVI 业务分包）
│   ├── shared/          # 四大场景共享 UI（差分 / 对比 / 容错 / 工具：读补丁头 + 内存差分）
│   ├── androidApp/      # Android 宿主（接入系统 SAF 文件选择与 content:// Uri 自检）
│   ├── desktopApp/      # Desktop 宿主（macOS / Windows / Linux）
│   └── iosApp/          # iOS SwiftUI 挂载入口
└── .github/workflows/   # ci.yml（全平台测试 + 16KB 检查）与 release.yml（多端打包发布）
```

---

## 快速上手

### 1. 添加依赖

```kotlin
// KMP commonMain（或 Android / JVM 模块）
implementation("com.xeonyu:bsdiff:2.0.0")
```

- Android 端已通过 `consumer-rules.pro` 自带 JNI Keep 规则，`arm64-v8a`、`armeabi-v7a`、`x86_64` 三个架构的 `.so` 均已开启 16KB 页对齐（`0x4000`）。
- 正式发布的 JVM JAR 会同时打包 `macos-aarch64`、`macos-x86_64`、`linux-x86_64`、`windows-x86_64` 四个平台的原生动态库，首次调用时自动解压加载；如需加载自定义路径可先调 `JvmNativeLoader.setLibraryPath(...)`。

### 2. 生成补丁与流式合并

```kotlin
// 默认使用 XBSDIF20 + Zstd（内嵌 SHA-256）；如需兼容系统 bspatch 改用 DiffOptions.StandardBsdiff40
val diffResult = BsDiff.diff(
    oldPath = oldFilePath,
    newPath = newFilePath,
    patchPath = patchFilePath,
    options = DiffOptions.FastZstd,
) { progress ->
    println("${progress.phase}: ${(progress.fraction * 100).toInt()}%")
}

// 自动识别 BSDIFF40 / XBSDIF20；先写临时文件，SHA-256 校验通过后原子替换目标
val patchResult = BsDiff.patch(
    oldPath = oldFilePath,
    patchPath = patchFilePath,
    outputPath = outputFilePath,
    options = PatchOptions(verifyEmbeddedChecksum = true, atomicWrite = true),
)

when (patchResult) {
    is BsDiffResult.Success -> println("合并成功，SHA-256=${patchResult.value.newSha256}")
    is BsDiffResult.Failure -> println("失败：${patchResult.error}")
}
```

### 3. 读取补丁头与内存字节差分

```kotlin
// 仅读文件头，不解压正文，毫秒级获取格式、目标大小与内嵌 SHA-256
val info = BsDiff.inspect(patchFilePath)

// 不读写磁盘，直接在内存中完成 ByteArray 差分与还原
val diffOut = BsDiff.diffBytes(oldBytes, newBytes, DiffOptions.FastZstd)
val patchBytes = diffOut.getOrNull()?.patchBytes ?: return
val patchOut = BsDiff.patchBytes(oldBytes, patchBytes)
```

### 4. Android SAF `Uri` 零拷贝

```kotlin
// 直接透传 ParcelFileDescriptor 给原生层，不需要把大文件拷到私有目录
val diffRes = BsDiff.diffUri(contentResolver, oldUri, newUri, patchUri, DiffOptions.FastZstd)
val infoRes = BsDiff.inspectUri(contentResolver, patchUri)
val patchRes = BsDiff.patchUri(contentResolver, oldUri, patchUri, outputUri)
```

---

## 本地构建与验证

需要 JDK 21、Android NDK 27 与 CMake 3.22+。

```bash
# 1. 运行纯 C11 引擎测试并编译独立 CLI
cmake -S native -B build-native -DXEON_BUILD_JNI=OFF -DXEON_BUILD_CLI=ON -DXEON_BUILD_TESTS=ON
cmake --build build-native --parallel
ctest --test-dir build-native --output-on-failure

# 2. 运行 KMP 多平台单元测试、Android Release AAR 与本地发布检查
./gradlew :bsdiff:jvmTest :bsdiff:macosArm64Test :bsdiff:assembleRelease :bsdiff:publishToMavenLocal

# 3. 启动桌面示例应用
./gradlew :sample:desktopApp:run

# 4. 安装 Android 示例应用（内置 差分 / 对比 / 容错含 SAF Uri / 工具 四场景）
./gradlew :sample:androidApp:installDebug
```

### 独立 CLI 用法

```bash
xeon-bsdiff diff old.bin new.bin patch.xbsdif20 --codec zstd
xeon-bsdiff diff old.bin new.bin patch.bsdiff40 --format bsdiff40 --codec bzip2
xeon-bsdiff inspect patch.xbsdif20
xeon-bsdiff patch old.bin patch.xbsdif20 rebuilt.bin
```

---

## 发版流程（GitHub Actions）

- 推送 `v*` tag（如 `v2.0.0`）会自动触发 [.github/workflows/release.yml](.github/workflows/release.yml)：
  1. 在 `macos-15`（arm64 + x86_64）、`ubuntu-latest`、`windows-latest` 并行编译 JNI 动态库和独立 CLI 并运行 C 测试。
  2. 通过 `-Pxeon.jvmNativeDir=...` 将四端动态库汇总进 `bsdiff-jvm` JAR，同时构建 Android AAR（复查 16KB ELF 页对齐）及 Apple/Native klib。
  3. 若仓库已配置 Maven Central Portal Secrets（`MAVEN_CENTRAL_USERNAME`、`MAVEN_CENTRAL_PASSWORD`、`SIGNING_IN_MEMORY_KEY`、`SIGNING_IN_MEMORY_KEY_PASSWORD`），自动发布所有 KMP 产物，并附带各平台 CLI 二进制创建 GitHub Release。

---

## License

- 本项目自研代码采用 [Apache License 2.0](LICENSE)。
- 第三方依赖遵循各自协议：`bzip2`（BSD-style）、`libdivsufsort`（MIT）、`zstd`（BSD-3-Clause）。
