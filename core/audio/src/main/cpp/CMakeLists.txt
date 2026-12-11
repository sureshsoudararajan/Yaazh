cmake_minimum_required(VERSION 3.22.1)
project(yaazh_ffmpeg LANGUAGES CXX)

option(YAAZH_REQUIRE_FFMPEG "Fail build if prebuilt FFmpeg headers and shared libraries are missing" OFF)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(FFMPEG_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../ffmpeg/${ANDROID_ABI}")

if(EXISTS "${FFMPEG_ROOT}/include/libavcodec/avcodec.h")
    message(STATUS "Yaazh: Linking FFmpeg from ${FFMPEG_ROOT}")

    add_library(avutil SHARED IMPORTED)
    set_target_properties(avutil PROPERTIES IMPORTED_LOCATION "${FFMPEG_ROOT}/lib/libavutil.so")

    add_library(swresample SHARED IMPORTED)
    set_target_properties(swresample PROPERTIES IMPORTED_LOCATION "${FFMPEG_ROOT}/lib/libswresample.so")

    add_library(avcodec SHARED IMPORTED)
    set_target_properties(avcodec PROPERTIES IMPORTED_LOCATION "${FFMPEG_ROOT}/lib/libavcodec.so")

    add_library(avformat SHARED IMPORTED)
    set_target_properties(avformat PROPERTIES IMPORTED_LOCATION "${FFMPEG_ROOT}/lib/libavformat.so")

    add_library(yaazh_ffmpeg SHARED yaazh_ffmpeg_jni.cpp)
    target_include_directories(yaazh_ffmpeg PRIVATE "${FFMPEG_ROOT}/include")
    target_compile_options(yaazh_ffmpeg PRIVATE -O3)
    target_compile_definitions(yaazh_ffmpeg PRIVATE YAAZH_HAS_FFMPEG=1)
    target_link_options(yaazh_ffmpeg PRIVATE "-Wl,-z,max-page-size=16384")
    target_link_libraries(yaazh_ffmpeg
        avformat
        avcodec
        swresample
        avutil
        log
        android
    )
else()
    if(YAAZH_REQUIRE_FFMPEG)
        message(FATAL_ERROR "Yaazh: FFmpeg headers/libraries not found at ${FFMPEG_ROOT}. Run ./scripts/build_ffmpeg_android.sh first.")
    endif()
    message(WARNING "Yaazh: FFmpeg headers not found at ${FFMPEG_ROOT}; building stub library.")
    add_library(yaazh_ffmpeg SHARED yaazh_ffmpeg_jni.cpp)
    target_compile_options(yaazh_ffmpeg PRIVATE -O3)
    target_compile_definitions(yaazh_ffmpeg PRIVATE YAAZH_HAS_FFMPEG=0)
    target_link_options(yaazh_ffmpeg PRIVATE "-Wl,-z,max-page-size=16384")
    target_link_libraries(yaazh_ffmpeg log android)
endif()

target_compile_options(yaazh_ffmpeg PRIVATE "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.")
