cmake_minimum_required(VERSION 3.22.1)
project("floatsuite")

add_library(floatsuite SHARED native-lib.cpp)

find_library(log-lib log)
target_link_libraries(floatsuite ${log-lib})
