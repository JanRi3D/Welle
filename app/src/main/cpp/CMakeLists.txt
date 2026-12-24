# Builds IRT's DAB library, the only native code in Welle. It stays a shared library of its
# own, so that it can be exchanged without touching the app (LGPL). What Welle changed in it
# is listed in irtdab/WELLE-PATCHES.md.
cmake_minimum_required(VERSION 3.18)
project(welle_native LANGUAGES C CXX)

set(DAB "${CMAKE_CURRENT_SOURCE_DIR}/irtdab")
file(GLOB DAB_SOURCES CONFIGURE_DEPENDS "${DAB}/*.cpp" "${DAB}/platformspecific/android/*.cpp")
file(GLOB FEC_SOURCES CONFIGURE_DEPENDS "${DAB}/thirdparty/fec/*.c")

add_library(irtdab SHARED ${DAB_SOURCES} ${FEC_SOURCES})
set_target_properties(irtdab PROPERTIES CXX_STANDARD 14 CXX_STANDARD_REQUIRED ON)
target_include_directories(irtdab PRIVATE "${DAB}" "${DAB}/platformspecific/android" "${DAB}/thirdparty/fec")
target_compile_options(irtdab PRIVATE $<$<COMPILE_LANGUAGE:CXX>:-frtti -fexceptions> -Wno-everything)
target_link_libraries(irtdab PRIVATE log)

# New 64-bit devices may use memory pages of 16 KB.
if(ANDROID_ABI MATCHES "64")
    target_link_options(irtdab PRIVATE "-Wl,-z,max-page-size=16384")
endif()
