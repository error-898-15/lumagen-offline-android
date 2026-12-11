cmake_minimum_required(VERSION 3.22.1)
project(sd_mobile_engine LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

include(FetchContent)

# ---------------------------------------------------------------------------
# stable-diffusion.cpp is pinned to an exact upstream commit (never "master"):
# the upstream C API changes between commits, so an unpinned checkout can break
# the build with no change on our side. This is the SAME commit that
# scripts/convert_and_quantize.py uses to build the GGUF model.
# To upgrade: change the commit here AND SD_CPP_COMMIT in the python script.
# ---------------------------------------------------------------------------
set(SD_CPP_COMMIT "9e2415c" CACHE STRING "stable-diffusion.cpp commit")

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
    GIT_TAG        ${SD_CPP_COMMIT}
    GIT_SHALLOW    FALSE
    GIT_SUBMODULES_RECURSE TRUE
)
FetchContent_MakeAvailable(stable_diffusion)

if(NOT TARGET stable-diffusion)
    message(FATAL_ERROR "stable-diffusion.cpp (${SD_CPP_COMMIT}) did not define the 'stable-diffusion' target")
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
