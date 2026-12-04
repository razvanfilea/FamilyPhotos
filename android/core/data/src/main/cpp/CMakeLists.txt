cmake_minimum_required(VERSION 3.22.1)
project(blake3jni C)

# BLAKE3 1.8.9, from https://github.com/BLAKE3-team/BLAKE3/tree/1.8.9/c
add_library(blake3jni SHARED
        blake3_jni.c
        blake3/blake3.c
        blake3/blake3_dispatch.c
        blake3/blake3_portable.c
)

if (ANDROID_ABI STREQUAL "arm64-v8a")
    target_sources(blake3jni PRIVATE blake3/blake3_neon.c)
else ()
    # Only the emulator runs x86_64, so it doesn't need the SIMD implementations
    target_compile_definitions(blake3jni PRIVATE
            BLAKE3_NO_SSE2 BLAKE3_NO_SSE41 BLAKE3_NO_AVX2 BLAKE3_NO_AVX512)
endif ()

target_compile_options(blake3jni PRIVATE -O3)
