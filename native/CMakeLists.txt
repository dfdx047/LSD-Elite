cmake_minimum_required(VERSION 3.22)
project(lsd_qnn_sd)

# Caminho pro SDK QNN (QAIRT) da Qualcomm — baixado manualmente em qpm.qualcomm.com.
# Passe com -DQNN_SDK_ROOT=/caminho/do/qairt/<versão> ou exporte a variável de ambiente.
if(NOT DEFINED QNN_SDK_ROOT)
    set(QNN_SDK_ROOT $ENV{QNN_SDK_ROOT})
endif()
if(NOT QNN_SDK_ROOT)
    message(FATAL_ERROR "Defina QNN_SDK_ROOT apontando para o SDK QAIRT da Qualcomm")
endif()

add_library(lsd_qnn_sd SHARED
    lsd_qnn_sd.cpp
)

target_include_directories(lsd_qnn_sd PRIVATE
    ${QNN_SDK_ROOT}/include/QNN
)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(lsd_qnn_sd
    ${log-lib}
    ${android-lib}
)

# libQnnHtp.so etc. NÃO são linkadas estaticamente: o app carrega libQnnHtp.so em
# runtime via dlopen (padrão QNN — o backend é plugável). Elas só precisam existir
# em app/src/main/jniLibs/arm64-v8a/ junto com esta .so.
target_compile_options(lsd_qnn_sd PRIVATE -Wall -Wextra -fexceptions)
