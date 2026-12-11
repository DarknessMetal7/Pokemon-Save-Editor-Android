cmake_minimum_required(VERSION 3.22.1)
project(pksmbridge CXX C)

# PKSM-Core: clonado SOMENTE no CI para core/ (commit fixado no
# workflow; ver README). Os diretorios de fontes sao os mesmos do
# Makefile 3DS do Editor V2: source e subdiretorios + memecrypto.
set(CORE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/core)
if(NOT EXISTS ${CORE_DIR}/include/sav/Sav.hpp)
    message(FATAL_ERROR
        "PKSM-Core nao encontrado em app/src/main/cpp/core. "
        "Ele e clonado pelo CI (.github/workflows/build.yml); "
        "nao commite o core neste repositorio.")
endif()

file(GLOB CORE_SOURCES
    ${CORE_DIR}/source/*.cpp
    ${CORE_DIR}/source/i18n/*.cpp
    ${CORE_DIR}/source/personal/*.cpp
    ${CORE_DIR}/source/pkx/*.cpp
    ${CORE_DIR}/source/sav/*.cpp
    ${CORE_DIR}/source/utils/*.cpp
    ${CORE_DIR}/source/wcx/*.cpp
    ${CORE_DIR}/memecrypto/*.c
    ${CORE_DIR}/memecrypto/*.cpp
)

add_library(pksmbridge SHARED
    jni_bridge.cpp
    pksmcore_wrap.cpp
    ${CORE_SOURCES}
)

# Includes: nosso PKSMCORE_CONFIG.h primeiro; depois core/include E
# TODOS os subdiretorios (o core inclui headers sem prefixo, ex.:
# "GameVersion.hpp" de include/enums) + memecrypto. Mesmo esquema
# do Makefile 3DS / Makefile do proprio PKSM.
target_include_directories(pksmbridge PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/include
    ${CORE_DIR}/include
    ${CORE_DIR}/include/enums
    ${CORE_DIR}/include/personal
    ${CORE_DIR}/include/pkx
    ${CORE_DIR}/include/sav
    ${CORE_DIR}/include/utils
    ${CORE_DIR}/include/wcx
    ${CORE_DIR}/memecrypto
)
# pcg-cpp (submodulo do core) e header-only; inclui se existir.
if(EXISTS ${CORE_DIR}/pcg-cpp/include)
    target_include_directories(pksmbridge PRIVATE ${CORE_DIR}/pcg-cpp/include)
endif()

target_compile_features(pksmbridge PRIVATE cxx_std_20)
target_compile_definitions(pksmbridge PRIVATE _GNU_SOURCE=1)
# -w: o core e compilado sem warnings tambem no 3DS (CFLAGS -w);
# excecoes/RTTI ficam LIGADOS (o shim usa try/catch na fronteira).
target_compile_options(pksmbridge PRIVATE -w -fexceptions -frtti)

find_library(log-lib log)
target_link_libraries(pksmbridge ${log-lib})
