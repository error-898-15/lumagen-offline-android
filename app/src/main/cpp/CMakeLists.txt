cmake_minimum_required(VERSION 3.22.1)
project(sd_mobile_engine LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

include(FetchContent)

# ---------------------------------------------------------------------------
# stable-diffusion.cpp is pinned to an exact upstream release (never "master").
# The upstream C API changes between commits (newer revisions replaced
# sd_ctx_params_t / new_sd_ctx / generate_image with an sd_opt_t based API), and
# sd_engine.cpp is written for the older sd_ctx_params_t API. Pinning keeps the
# build reproducible.
#   SD_CPP_TAG : release tag (format master-<n>-<sha>)
#   SD_CPP_SHA : same commit as short sha, used if the tag name is not found
# To upgrade: change both values AND update sd_engine.cpp to the new header.
# ---------------------------------------------------------------------------
set(SD_CPP_TAG "master-951-f89d9b1" CACHE STRING "stable-diffusion.cpp release tag")
set(SD_CPP_SHA "f89d9b1" CACHE STRING "stable-diffusion.cpp commit (fallback)")

set(SD_CPP_REF "${SD_CPP_SHA}")
find_package(Git QUIET)
if(GIT_FOUND)
    execute_process(
        COMMAND ${GIT_EXECUTABLE} ls-remote --tags https://github.com/leejet/stable-diffusion.cpp.git refs/tags/${SD_CPP_TAG}
        OUTPUT_VARIABLE SD_CPP_TAG_LOOKUP
        RESULT_VARIABLE SD_CPP_TAG_RC
        OUTPUT_STRIP_TRAILING_WHITESPACE
    )
    if(SD_CPP_TAG_RC EQUAL 0 AND SD_CPP_TAG_LOOKUP MATCHES "${SD_CPP_TAG}")
        set(SD_CPP_REF "${SD_CPP_TAG}")
    endif()
endif()
message(STATUS "stable-diffusion.cpp ref: ${SD_CPP_REF}")

# Lean Android CPU-only build: no examples / servers / GPU backends
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(SD_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(SD_BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(SD_CUDA OFF CACHE BOOL "" FORCE)
set(SD_HIPBLAS OFF CACHE BOOL "" FORCE)
set(SD_VULKAN OFF CACHE BOOL "" FORCE)
set(SD_METAL OFF CACHE BOOL "" FORCE)
set(SD_SYCL OFF CACHE BOOL "" FORCE)
set(SD_OPENCL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_CCACHE OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
    stable_diffusion
    GIT_REPOSITORY https://github.com/leejet/stable-diffusion.cpp.git
    GIT_TAG        ${SD_CPP_REF}
    GIT_SHALLOW    FALSE
    GIT_SUBMODULES_RECURSE TRUE
)
FetchContent_MakeAvailable(stable_diffusion)

if(NOT TARGET stable-diffusion)
    message(FATAL_ERROR "stable-diffusion.cpp (${SD_CPP_REF}) did not define the 'stable-diffusion' target")
endif()

add_library(
    sd_mobile_engine
    SHARED
    sd_engine.cpp
    jni_bridge.cpp
)

target_include_directories(
    sd_mobile_engine
    PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${stable_diffusion_SOURCE_DIR}/include
    ${stable_diffusion_SOURCE_DIR}
)

target_compile_options(sd_mobile_engine PRIVATE -O3 -fomit-frame-pointer)

# Android 15+ devices use 16 KB memory pages
target_link_options(sd_mobile_engine PRIVATE -Wl,-z,max-page-size=16384)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(
    sd_mobile_engine
    PRIVATE
    stable-diffusion
    ${log-lib}
    ${android-lib}
)
