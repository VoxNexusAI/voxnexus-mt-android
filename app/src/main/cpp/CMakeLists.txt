cmake_minimum_required(VERSION 3.22)
project(voxnexus_mt_jni LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(VOXNEXUS_MT_DIR "${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/voxnexus-mt.cpp"
    CACHE PATH "voxnexus-mt.cpp source tree")
if (NOT EXISTS "${VOXNEXUS_MT_DIR}/tools/voxnexus-mt/voxnexus-mt.h")
    message(FATAL_ERROR "voxnexus-mt.cpp not found at ${VOXNEXUS_MT_DIR}: run `git submodule update --init` "
                        "or set voxnexusMt.dir in local.properties")
endif()

# Android recipe of the voxnexus-mt.cpp README: shared libraries, one CPU backend per
# architecture level loaded at run time, the library's own threadpools (no OpenMP).
set(BUILD_SHARED_LIBS     ON  CACHE BOOL "" FORCE)
set(GGML_NATIVE           OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP           OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE        OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL       ON  CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS ON  CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL         OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES  OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP       OFF CACHE BOOL "" FORCE)

# 16 KB page alignment (required on Android 15+ devices with 16 KB pages) for every library we build
string(APPEND CMAKE_SHARED_LINKER_FLAGS " -Wl,-z,max-page-size=16384")
string(APPEND CMAKE_MODULE_LINKER_FLAGS " -Wl,-z,max-page-size=16384")

add_subdirectory(${VOXNEXUS_MT_DIR} voxnexus-mt.cpp)
# The translation library only needs llama and ggml; adding it directly avoids building every tool.
add_subdirectory(${VOXNEXUS_MT_DIR}/tools/voxnexus-mt voxnexus-mt)

add_library(voxnexus_mt_jni SHARED voxnexus_mt_jni.cpp)
target_link_libraries(voxnexus_mt_jni PRIVATE voxnexus-mt ggml android log)

# Speech input: the prebuilt VoxNexus-sherpa-mnn runtime (tools/asr/fetch_sherpa_mnn.py). Gradle packages its two
# libraries from jniLibs/; the JNI binding is plain C, so it links no C++ runtime of its own.
set(SHERPA_MNN_DIR "${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/sherpa-mnn"
    CACHE PATH "unpacked VoxNexus-sherpa-mnn Android package")
set(SHERPA_MNN_LIBS "${SHERPA_MNN_DIR}/jniLibs/${ANDROID_ABI}")
if (NOT EXISTS "${SHERPA_MNN_LIBS}/libsherpa-mnn-c-api.so")
    message(FATAL_ERROR "VoxNexus-sherpa-mnn not found in ${SHERPA_MNN_DIR}: run `python tools/asr/fetch_sherpa_mnn.py`")
endif()
add_library(sherpa-mnn-c-api SHARED IMPORTED)
set_target_properties(sherpa-mnn-c-api PROPERTIES
    IMPORTED_LOCATION "${SHERPA_MNN_LIBS}/libsherpa-mnn-c-api.so"
    INTERFACE_INCLUDE_DIRECTORIES "${SHERPA_MNN_DIR}/include")

add_library(voxnexus_asr_jni SHARED voxnexus_asr_jni.c)
target_link_libraries(voxnexus_asr_jni PRIVATE sherpa-mnn-c-api)
# libsherpa-mnn-c-api.so needs libMNN.so next to it
target_link_options(voxnexus_asr_jni PRIVATE "-Wl,-rpath-link,${SHERPA_MNN_LIBS}")
