cmake_minimum_required(VERSION 3.22.1)
project("kittytune_audio_dsp")

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(ebur128 STATIC
    ebur128/ebur128.c
)

target_include_directories(ebur128 PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/ebur128
    ${CMAKE_CURRENT_SOURCE_DIR}/ebur128/queue
)

target_compile_options(ebur128 PRIVATE
    -O3
)

if(ANDROID)
    target_compile_definitions(ebur128 PRIVATE ANDROID)
endif()

add_library(kittytune_audio_dsp SHARED
    KittyTuneAudioDSP.cpp
)

target_include_directories(kittytune_audio_dsp PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/ebur128
)

target_compile_options(kittytune_audio_dsp PRIVATE
    -O3
)

target_link_options(kittytune_audio_dsp PRIVATE
    "-Wl,-z,max-page-size=16384"
)

target_link_libraries(kittytune_audio_dsp
    ebur128
    android
    log
)

file(GLOB BYE_DPI_SRC byedpi/byedpi/*.c)
list(REMOVE_ITEM BYE_DPI_SRC ${CMAKE_CURRENT_SOURCE_DIR}/byedpi/byedpi/win_service.c)

add_library(byedpi SHARED
    ${BYE_DPI_SRC}
    byedpi/native-lib.c
    byedpi/utils.c
)
target_include_directories(byedpi PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/byedpi/byedpi
    ${CMAKE_CURRENT_SOURCE_DIR}/byedpi
)
target_compile_options(byedpi PRIVATE -std=c99 -O2 -D_XOPEN_SOURCE=500)
target_compile_definitions(byedpi PRIVATE ANDROID_APP)
target_link_options(byedpi PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(byedpi PRIVATE android log)

add_library(kittytune_automix SHARED
    automix/analyzer/resampler.cpp
    automix/analyzer/mel_spectrogram.cpp
    automix/automix_jni.cpp
)
target_include_directories(kittytune_automix PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/automix
    ${CMAKE_CURRENT_SOURCE_DIR}/automix/third_party
)
target_compile_options(kittytune_automix PRIVATE -O3 -fvisibility=hidden -Wno-unused-parameter)
target_link_options(kittytune_automix PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(kittytune_automix PRIVATE log)
