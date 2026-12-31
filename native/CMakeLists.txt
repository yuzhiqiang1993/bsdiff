cmake_minimum_required(VERSION 3.22.1)
project(xeon_bsdiff VERSION 2.0.0 LANGUAGES C)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

option(XEON_BUILD_JNI "Build JNI shared library (Android / JVM)" ON)
option(XEON_BUILD_CLI "Build standalone CLI executable" OFF)
option(XEON_BUILD_TESTS "Build native C test suite" OFF)

# 第三方源码：bzip2 1.0.8
set(BZIP2_SOURCES
    third_party/bzip2/blocksort.c
    third_party/bzip2/bzlib.c
    third_party/bzip2/compress.c
    third_party/bzip2/crctable.c
    third_party/bzip2/decompress.c
    third_party/bzip2/huffman.c
    third_party/bzip2/randtable.c
)

# 第三方源码：libdivsufsort (MIT)
set(DIVSUFSORT_SOURCES
    third_party/libdivsufsort/divsufsort.c
    third_party/libdivsufsort/sssort.c
    third_party/libdivsufsort/trsort.c
    third_party/libdivsufsort/utils.c
)

# 第三方源码：zstd 1.5.7 (single-file minimal without dictBuilder)
set(ZSTD_SOURCES
    third_party/zstd/zstd.c
)

# 核心纯 C11 引擎（可供 Kotlin/Native cinterop、CLI、JNI 共同静态链接）
add_library(xeon_bsdiff_core STATIC
    src/xeon_sha256.c
    src/xeon_codec.c
    src/xeon_stream.c
    src/xeon_bsdiff.c
    src/xeon_bspatch.c
    ${BZIP2_SOURCES}
    ${DIVSUFSORT_SOURCES}
    ${ZSTD_SOURCES}
)

target_include_directories(xeon_bsdiff_core
    PUBLIC
        ${CMAKE_CURRENT_SOURCE_DIR}/include
    PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}/src
        ${CMAKE_CURRENT_SOURCE_DIR}/third_party/bzip2
        ${CMAKE_CURRENT_SOURCE_DIR}/third_party/libdivsufsort
        ${CMAKE_CURRENT_SOURCE_DIR}/third_party/zstd
)

target_compile_definitions(xeon_bsdiff_core
    PRIVATE
        HAVE_CONFIG_H=1
        _FILE_OFFSET_BITS=64
)

if(NOT MSVC)
    target_compile_options(xeon_bsdiff_core PRIVATE
        -O3
        -fvisibility=hidden
    )
    # 仅对自研核心文件开启严格告警
    set_source_files_properties(
        src/xeon_sha256.c
        src/xeon_codec.c
        src/xeon_stream.c
        src/xeon_bsdiff.c
        src/xeon_bspatch.c
        PROPERTIES COMPILE_OPTIONS "-Wall;-Wextra;-Wno-unused-parameter"
    )
endif()

# JNI 动态库（Android 与 JVM 桌面/服务端通用）
if(XEON_BUILD_JNI)
    add_library(xeon_bsdiff SHARED src/xeon_bsdiff_jni.c)
    target_link_libraries(xeon_bsdiff PRIVATE xeon_bsdiff_core)
    target_compile_definitions(xeon_bsdiff PRIVATE XEON_BSDIFF_BUILD_SHARED=1)

    if(ANDROID)
        find_library(log-lib log)
        target_link_libraries(xeon_bsdiff PRIVATE ${log-lib})
        # Android 15+ 16KB ELF 页对齐强制要求 + 精简导出符号
        target_link_options(xeon_bsdiff PRIVATE
            "-Wl,-z,max-page-size=16384"
        )
    else()
        find_package(JNI REQUIRED)
        target_include_directories(xeon_bsdiff PRIVATE ${JNI_INCLUDE_DIRS})
    endif()

    if(NOT MSVC)
        target_compile_options(xeon_bsdiff PRIVATE -O3 -fvisibility=hidden -Wall -Wextra)
    endif()
endif()

# 独立 CLI 工具
if(XEON_BUILD_CLI)
    add_executable(xeon-bsdiff cli/main.c)
    target_link_libraries(xeon-bsdiff PRIVATE xeon_bsdiff_core)
endif()

# 原生 C 自动化测试套
if(XEON_BUILD_TESTS)
    enable_testing()
    add_executable(test_xeon_bsdiff tests/test_xeon_bsdiff.c)
    target_link_libraries(test_xeon_bsdiff PRIVATE xeon_bsdiff_core)
    add_test(NAME xeon_bsdiff_native_tests COMMAND test_xeon_bsdiff)
endif()
