cmake_minimum_required(VERSION 3.16)
project(BoofCPPTestAndroid CXX)

# Bit identical results with Java: never fuse multiply-add (arm64 has FMA)
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -ffp-contract=off")

# BoofCPPCommon and each variant's JNI library, built as boofcpp-android builds them
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../android ${CMAKE_CURRENT_BINARY_DIR}/boofcpp)

# Test-only JNI library for common's tests, with the JNI helpers like every JNI library
set(path_to_libs ${CMAKE_CURRENT_SOURCE_DIR}/..)
file(GLOB TEST_JNI_SRCS ${path_to_libs}/common/jni/src/test/cpp/*.cpp ${path_to_libs}/common/jni/src/main/cpp/*.cpp)
add_library(JNIBoofCPPCommonTest SHARED ${TEST_JNI_SRCS})
target_include_directories(JNIBoofCPPCommonTest PRIVATE ${path_to_libs}/common/cpp/include
        ${path_to_libs}/strict/cpp/include ${path_to_libs}/common/jni/src/main/cpp
        ${CMAKE_CURRENT_BINARY_DIR}/boofcpp/generated)
target_link_libraries(JNIBoofCPPCommonTest BoofCPPCommon log)
add_dependencies(JNIBoofCPPCommonTest BoofCPPGitVersion)
