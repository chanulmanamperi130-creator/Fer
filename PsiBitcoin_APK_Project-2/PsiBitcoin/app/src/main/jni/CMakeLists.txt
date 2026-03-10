cmake_minimum_required(VERSION 3.22.1)
project("psi_bitcoin")

# Ψ-MATHEMATICS native library
add_library(
    psi_miner
    SHARED
    psi_miner.c
)

# Ψ-Physical limit compilation flags
target_compile_options(psi_miner PRIVATE
    -O3
    -ffast-math
    -funroll-loops
    -Wall
)

# Link Android log
find_library(log-lib log)
target_link_libraries(psi_miner ${log-lib})
