#!/usr/bin/env sh
CXX=$(command -v clang++ || command -v g++)
EXTRA_LIBS=""
if [ -d libs ]; then EXTRA_LIBS="-Llibs"; fi
$CXX -std=c++17 -O3 -pthread main.cpp $EXTRA_LIBS -o px_super_ai__vector_db_demo && ./px_super_ai__vector_db_demo
