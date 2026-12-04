cmake_minimum_required(VERSION 3.16)

set(CMAKE_CXX_FLAGS_RELEASE "-O3")

# Bit identical results with Java: never fuse multiply-add (arm64 has FMA)
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -ffp-contract=off")

set(path_to_libs ${CMAKE_CURRENT_SOURCE_DIR}/../libs)
set(path_to_jni ${path_to_libs}/strict/jni/src/main/cpp)
set(path_to_common_jni ${path_to_libs}/common/jni/src/main/cpp)

file(GLOB BOOFCPP_SRCS ${path_to_libs}/strict/cpp/src/*.cpp)
file(GLOB BOOFCPP_HDRS ${path_to_libs}/common/cpp/include/boofcv/*.h ${path_to_libs}/strict/cpp/include/boofcv/*.h)

file(GLOB JNI_SRCS ${path_to_common_jni}/*.cpp ${path_to_jni}/*.cpp)
file(GLOB JNI_HDRS ${path_to_common_jni}/*.h ${path_to_jni}/*.h)

include_directories( ${path_to_libs}/common/cpp/include ${path_to_libs}/strict/cpp/include ${path_to_common_jni} ${path_to_jni} )

# Reported by native_build_info(). The git SHA is checked at every build, not only when CMake configures
set(BOOFCPP_GIT_HEADER ${CMAKE_CURRENT_BINARY_DIR}/generated/boofcpp_git.h)
add_custom_target(BoofCPPGitVersion
        COMMAND ${CMAKE_COMMAND} -DSOURCE_DIR=${CMAKE_CURRENT_SOURCE_DIR}/.. -DOUTPUT=${BOOFCPP_GIT_HEADER}
                -P ${path_to_libs}/common/cpp/git_version.cmake
        BYPRODUCTS ${BOOFCPP_GIT_HEADER})
include_directories(${CMAKE_CURRENT_BINARY_DIR}/generated)

#MESSAGE( STATUS "path_to_quirc_detector:         " ${path_to_quirc_detector} )


# Every variant's JNI library links it, so they share one thread pool
file(GLOB COMMON_SRCS ${path_to_libs}/common/cpp/src/*.cpp)
add_library(BoofCPPCommon SHARED ${COMMON_SRCS})
add_dependencies(BoofCPPCommon BoofCPPGitVersion)

add_library(JNIBoofCPP SHARED
        ${BOOFCPP_SRCS} ${BOOFCPP_HDRS}
        ${JNI_SRCS} ${JNI_HDRS})


find_library( # Sets the name of the path variable.
              log-lib

              # Specifies the name of the NDK library that
              # you want CMake to locate.
              log )

target_link_libraries( # Specifies the target library.
                       JNIBoofCPP

                       BoofCPPCommon

                       # Links the target library to the log library
                       # included in the NDK.
                       ${log-lib} )
add_dependencies(JNIBoofCPP BoofCPPGitVersion)
# Fast: results within floating point tolerance of BoofCV
set(path_to_fast_jni ${path_to_libs}/fast/jni/src/main/cpp)
# Fast uses strict's code for what it doesn't speed up
file(GLOB FAST_SRCS ${path_to_libs}/strict/cpp/src/*.cpp ${path_to_libs}/fast/cpp/src/*.cpp)
file(GLOB FAST_JNI_SRCS ${path_to_common_jni}/*.cpp ${path_to_fast_jni}/*.cpp)

add_library(JNIBoofCPPFast SHARED ${FAST_SRCS} ${FAST_JNI_SRCS})
target_include_directories(JNIBoofCPPFast PRIVATE ${path_to_libs}/fast/cpp/include)
target_link_libraries(JNIBoofCPPFast BoofCPPCommon ${log-lib})
add_dependencies(JNIBoofCPPFast BoofCPPGitVersion)
