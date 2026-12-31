# Standalone build for libpriyam_image.so (stable-diffusion.cpp).
# Alag project isliye: sd.cpp aur llama.cpp dono ggml target banate hain,
# ek hi CMake me naam takrayega. CI isko pehle bana kar jniLibs me rakhta hai.
cmake_minimum_required(VERSION 3.18)
project(priyam_image)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_C_VISIBILITY_PRESET hidden)

# sd.cpp chhota rakho: sirf library, CPU only, koi example/server/webp/webm/openssl nahi
set(SD_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(SD_OPENSSL OFF CACHE BOOL "" FORCE)
set(SD_WEBP OFF CACHE BOOL "" FORCE)
set(SD_WEBM OFF CACHE BOOL "" FORCE)
set(SD_CUDA OFF CACHE BOOL "" FORCE)
set(SD_VULKAN OFF CACHE BOOL "" FORCE)
set(SD_OPENCL OFF CACHE BOOL "" FORCE)
set(SD_METAL OFF CACHE BOOL "" FORCE)
set(SD_BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(SD_BUILD_SHARED_GGML_LIB OFF CACHE BOOL "" FORCE)
set(SD_BUILD_PCH OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../stable-diffusion.cpp
                 ${CMAKE_CURRENT_BINARY_DIR}/sd-build)

add_library(priyam_image SHARED ${CMAKE_CURRENT_SOURCE_DIR}/../priyam_image.cpp)
target_include_directories(priyam_image PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/../stable-diffusion.cpp/include)
# -Bsymbolic: apne ggml symbols apne andar hi bandho, llama wale se takraav nahi
target_link_options(priyam_image PRIVATE -Wl,-Bsymbolic)
target_link_libraries(priyam_image stable-diffusion android log)
