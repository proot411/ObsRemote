# NDI preview bridge (optional).
# Enable by adding ndi.sdk.dir=/path/to/ndi-sdk to ~/.gradle/gradle.properties.
# Expected NDI SDK for Android layout:
#   <ndi-sdk>/include/Processing.NDI.Lib.h
#   <ndi-sdk>/lib/android-arm64/libndi.so
#   <ndi-sdk>/lib/android-armv7/libndi.so
#   <ndi-sdk>/lib/android-x86_64/libndi.so

cmake_minimum_required(VERSION 3.22.1)
project(obsremote_ndi CXX)

set(NDI_SDK_DIR "" CACHE PATH "Path to the extracted NDI SDK for Android")

# Direct existence check instead of find_path(): the Android toolchain re-roots
# find_* searches into the NDK sysroot, so host-path HINTS never match.
if(NOT NDI_SDK_DIR)
    message(FATAL_ERROR "NDI_SDK_DIR is not set (pass -DNDI_SDK_DIR=/path/to/ndi-sdk)")
endif()

set(NDI_INCLUDE_DIR "${NDI_SDK_DIR}/include")
if(NOT EXISTS "${NDI_INCLUDE_DIR}/Processing.NDI.Lib.h")
    message(FATAL_ERROR
        "Processing.NDI.Lib.h not found in ${NDI_INCLUDE_DIR}")
endif()

set(NDI_LIB "")
foreach(candidate
        ${NDI_SDK_DIR}/lib/android-${ANDROID_ABI}/libndi.so
        ${NDI_SDK_DIR}/lib/${ANDROID_ABI}/libndi.so
        ${NDI_SDK_DIR}/lib/libndi.so)
    if(EXISTS ${candidate})
        set(NDI_LIB ${candidate})
        break()
    endif()
endforeach()

if(NOT NDI_LIB)
    message(FATAL_ERROR
        "libndi.so not found for ABI ${ANDROID_ABI}. Tried ${NDI_SDK_DIR}/lib/android-${ANDROID_ABI}/libndi.so")
endif()

add_library(obsremote_ndi SHARED ndi_bridge.cpp)

target_include_directories(obsremote_ndi PRIVATE ${NDI_INCLUDE_DIR})
target_compile_options(obsremote_ndi PRIVATE -std=c++17 -fvisibility=hidden -Wall)
target_link_libraries(obsremote_ndi ${NDI_LIB} log)
