# GEOS and CGAL benchmarks, on the shapes that ExportShapes writes. See docs/benchmarks.md.
#
# The library versions are those of Debian trixie; the benchmark output records them.
FROM debian:trixie-slim

RUN apt-get update -qq \
    && apt-get install -y -qq --no-install-recommends g++ libc6-dev libgeos-dev libcgal-dev libbenchmark-dev >/dev/null \
    && rm -rf /var/lib/apt/lists/*

COPY native-bench.cpp /src/
# NDEBUG and CGAL_NDEBUG turn off the assertions; with them, CGAL is several times slower.
# -O2 without -march, as Debian builds GEOS.
RUN g++ -std=c++17 -O2 -DNDEBUG -DCGAL_NDEBUG -o /usr/local/bin/native-bench /src/native-bench.cpp \
        -lgeos_c -lbenchmark -lpthread -lgmp -lmpfr

ENTRYPOINT ["native-bench"]
