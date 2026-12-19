cmake_minimum_required(VERSION 3.22)
project(jami_android6 LANGUAGES C CXX)

# Keep the daemon checkout pristine. Only this build supplies "aaudio" as
# a CMake target instead of a platform library (first shipped in API 26).
include(FetchContent)
FetchContent_Declare(oboe
    URL https://codeload.github.com/google/oboe/tar.gz/refs/tags/1.11.2
    URL_HASH SHA256=fcd94c23221770dd720c458c0f49794c4adbb94568ccdf5aaa05a3bcb1e46bf6
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE)
FetchContent_MakeAvailable(oboe)
add_library(aaudio INTERFACE)
target_link_libraries(aaudio INTERFACE oboe)
target_include_directories(aaudio INTERFACE "${CMAKE_CURRENT_SOURCE_DIR}/include")

if(JAMI_AUDIO_CHECK)
    add_executable(audio-check audio-check.cpp)
    target_link_libraries(audio-check PRIVATE aaudio)
    return()
endif()

set(daemon "${CMAKE_CURRENT_SOURCE_DIR}/../daemon")
# The daemon runs its contrib makefile during configuration. Pass the
# legacy network header to both C and C++ as a system header so OpenDHT's
# dependency scanner allows #include_next with -pedantic-errors.
set(ENV{EXTRA_CPPFLAGS} "-isystem${CMAKE_CURRENT_SOURCE_DIR}/net $ENV{EXTRA_CPPFLAGS}")
add_subdirectory("${daemon}" daemon)
# JNI includes aaudiolayer.h too, so it must see exactly the same types.
target_link_libraries(jami-core-jni aaudio)

# Keep the release small on the tablet. Retain JNI exports and leave the
# debug build unchanged for diagnostics.
if(NOT CMAKE_BUILD_TYPE STREQUAL "Debug")
    foreach(target jami-core jami-core-jni oboe)
        target_compile_options(${target} PRIVATE -Oz)
    endforeach()
    target_link_options(jami-core-jni PRIVATE
        -Wl,--gc-sections -Wl,--icf=safe -Wl,--exclude-libs,ALL)
endif()

# The three optional platform setter lookups must never receive an Oboe
# builder, even when running this APK on newer Android. Bind them directly
# in a build-directory copy. Fail explicitly if the upstream interface moves.
set(audio "${daemon}/src/media/audio/aaudio")
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${audio}/aaudiolayer.cpp")
file(READ "${audio}/aaudiolayer.cpp" source)
foreach(name Usage ContentType InputPreset)
    set(fn "AAudioStreamBuilder_set${name}")
    string(REPLACE "dlsym(RTLD_DEFAULT, \"${fn}\")" "&${fn}" updated "${source}")
    if(updated STREQUAL source)
        message(FATAL_ERROR "Review upstream AAudio lookup for ${fn}")
    endif()
    set(source "${updated}")
endforeach()
if(source MATCHES "dlsym[^\n]*AAudio")
    message(FATAL_ERROR "Unmapped AAudio function in daemon")
endif()
file(CONFIGURE OUTPUT aaudiolayer.cpp CONTENT "${source}" @ONLY)
set_source_files_properties("${audio}/aaudiolayer.cpp" TARGET_DIRECTORY jami-core
    PROPERTIES HEADER_FILE_ONLY TRUE)
target_sources(jami-core PRIVATE "${CMAKE_CURRENT_BINARY_DIR}/aaudiolayer.cpp")
target_include_directories(jami-core PRIVATE "${audio}")
