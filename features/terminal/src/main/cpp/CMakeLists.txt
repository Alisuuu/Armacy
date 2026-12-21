cmake_minimum_required(VERSION 3.22.1)
project(scene_kernel LANGUAGES CXX)

add_library(scene_kernel SHARED scene_kernel.cpp)
target_compile_features(scene_kernel PRIVATE cxx_std_17)
target_compile_options(scene_kernel PRIVATE -O3 -ffast-math -fno-exceptions -fno-rtti)
