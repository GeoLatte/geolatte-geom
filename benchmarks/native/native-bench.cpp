// GEOS and CGAL on the same shapes and with the same checks as the Java benchmarks. See docs/benchmarks.md.
//
// Usage: native-bench <shapes folder> [Google Benchmark options]
//
// The folder is written by org.geolatte.geom.benchmark.ExportShapes. Every case is checked against the expected answer
// before anything is timed; a wrong answer stops the run.
//
// The benchmarks are named like the Java ones, so the results can be put side by side:
//   OverlayBenchmark.geosIntersection/n:1000/shape:SMOOTH
//
// Orientation reports the time of 1024 orientations; the counter "operations" says how many.

#include <benchmark/benchmark.h>
#include <geos_c.h>

#include <CGAL/Boolean_set_operations_2.h>
#include <CGAL/Delaunay_triangulation_2.h>
#include <CGAL/Exact_predicates_exact_constructions_kernel.h>
#include <CGAL/Exact_predicates_inexact_constructions_kernel.h>
#include <CGAL/Polygon_set_2.h>
#include <CGAL/version.h>

#include <cmath>
#include <cstdarg>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <functional>
#include <iostream>
#include <iterator>
#include <map>
#include <memory>
#include <sstream>
#include <stdexcept>
#include <string>
#include <vector>

namespace {

// ---------------------------------------------------------------------------------------------------------------------
// Cases

struct Case {
    std::string kind, name;
    int n = 0;
    std::map<std::string, std::string> values;

    const std::string &operator[](const std::string &key) const {
        auto it = values.find(key);
        if (it == values.end()) throw std::runtime_error(kind + " " + name + ": no " + key);
        return it->second;
    }
    double number(const std::string &key) const { return std::stod((*this)[key]); }
};

std::string folder;

std::vector<Case> read_cases() {
    std::ifstream in(folder + "/cases.txt");
    if (!in) throw std::runtime_error("Cannot read " + folder + "/cases.txt");
    std::vector<Case> cases;
    std::string line;
    while (std::getline(in, line)) {
        if (line.empty()) continue;
        std::istringstream words(line);
        Case c;
        words >> c.kind >> c.name >> c.n;
        std::string word;
        while (words >> word) {
            auto eq = word.find('=');
            c.values[word.substr(0, eq)] = word.substr(eq + 1);
        }
        cases.push_back(c);
    }
    return cases;
}

std::vector<unsigned char> read_file(const std::string &name) {
    std::ifstream in(folder + "/" + name, std::ios::binary);
    if (!in) throw std::runtime_error("Cannot read " + name);
    return {std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
}

// Benchmark name in the style of the Java ones: <Class>.<method>/n:<n>/<param>:<value>
std::string name(const std::string &cls, const std::string &method, const Case &c, const std::string &param,
                 bool with_n = true) {
    std::string result = cls + "Benchmark." + method;
    if (with_n) result += "/n:" + std::to_string(c.n);
    if (!param.empty()) result += "/" + param + ":" + c.name;
    return result;
}

void check(bool ok, const std::string &what) {
    if (!ok) throw std::runtime_error(what);
}

void check_value(const std::string &what, double ours, double expected, double tolerance) {
    if (!(std::abs(ours - expected) <= tolerance * std::abs(expected))) {
        std::ostringstream message;
        message.precision(17);
        message << what << " differs: " << ours << ", JTS " << expected;
        throw std::runtime_error(message.str());
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// GEOS

GEOSContextHandle_t geos;

void geos_message(const char *format, ...) {
    va_list args;
    va_start(args, format);
    std::vfprintf(stderr, format, args);
    std::fputc('\n', stderr);
    va_end(args);
}

struct GeosDeleter {
    void operator()(GEOSGeometry *g) const { GEOSGeom_destroy_r(geos, g); }
};
using GeosPtr = std::shared_ptr<GEOSGeometry>;

GeosPtr geos_own(GEOSGeometry *g) {
    if (!g) throw std::runtime_error("GEOS failed");
    return GeosPtr(g, GeosDeleter());
}

GeosPtr geos_read(const std::vector<unsigned char> &wkb) {
    GEOSWKBReader *reader = GEOSWKBReader_create_r(geos);
    GEOSGeometry *g = GEOSWKBReader_read_r(geos, reader, wkb.data(), wkb.size());
    GEOSWKBReader_destroy_r(geos, reader);
    return geos_own(g);
}

double geos_area(const GEOSGeometry *g) {
    double area;
    check(GEOSArea_r(geos, g, &area) == 1, "GEOS area failed");
    return area;
}

// Times a GEOS operation that returns a new geometry.
template<typename Op>
void geos_time(benchmark::State &state, Op op) {
    for (auto _: state) {
        GEOSGeometry *result = op();
        benchmark::DoNotOptimize(result);
        GEOSGeom_destroy_r(geos, result);
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// CGAL

using Epeck = CGAL::Exact_predicates_exact_constructions_kernel;
using Epick = CGAL::Exact_predicates_inexact_constructions_kernel;
using PolygonSet = CGAL::Polygon_set_2<Epeck>;
using Polygon = CGAL::Polygon_2<Epeck>;
using PolygonWithHoles = CGAL::Polygon_with_holes_2<Epeck>;

Polygon cgal_ring(const GEOSGeometry *ring, bool counterclockwise) {
    const GEOSCoordSequence *seq = GEOSGeom_getCoordSeq_r(geos, ring);
    unsigned int size;
    GEOSCoordSeq_getSize_r(geos, seq, &size);
    Polygon result;
    for (unsigned int i = 0; i + 1 < size; i++) { // the last point repeats the first
        double x, y;
        GEOSCoordSeq_getXY_r(geos, seq, i, &x, &y);
        result.push_back(Epeck::Point_2(x, y));
    }
    if (result.is_counterclockwise_oriented() != counterclockwise) result.reverse_orientation();
    return result;
}

// A polygon or multipolygon as a CGAL polygon set. Building the set is not timed: it is the input, like the GEOS
// geometry is.
PolygonSet cgal_polygons(const GEOSGeometry *g) {
    std::vector<PolygonWithHoles> polygons;
    int parts = GEOSGetNumGeometries_r(geos, g);
    for (int i = 0; i < parts; i++) {
        const GEOSGeometry *polygon = GEOSGetGeometryN_r(geos, g, i);
        Polygon outer = cgal_ring(GEOSGetExteriorRing_r(geos, polygon), true);
        std::vector<Polygon> holes;
        for (int h = 0; h < GEOSGetNumInteriorRings_r(geos, polygon); h++) {
            holes.push_back(cgal_ring(GEOSGetInteriorRingN_r(geos, polygon, h), false));
        }
        polygons.emplace_back(outer, holes.begin(), holes.end());
    }
    PolygonSet set;
    set.join(polygons.begin(), polygons.end()); // the parts may touch, so join rather than insert
    return set;
}

double cgal_area(const std::vector<PolygonWithHoles> &polygons) {
    Epeck::FT area = 0;
    for (const auto &p: polygons) {
        area += p.outer_boundary().area();
        for (const auto &hole: p.holes()) area += hole.area(); // holes are clockwise: negative area
    }
    return CGAL::to_double(area);
}

// The result as polygons, as a user would want it: this is part of the timed work.
std::vector<PolygonWithHoles> cgal_result(const PolygonSet &set) {
    std::vector<PolygonWithHoles> result;
    set.polygons_with_holes(std::back_inserter(result));
    return result;
}

std::vector<Epick::Point_2> cgal_points(const GEOSGeometry *g) {
    std::vector<Epick::Point_2> points;
    for (int i = 0; i < GEOSGetNumGeometries_r(geos, g); i++) {
        double x, y;
        const GEOSGeometry *p = GEOSGetGeometryN_r(geos, g, i);
        GEOSGeomGetX_r(geos, p, &x);
        GEOSGeomGetY_r(geos, p, &y);
        points.emplace_back(x, y);
    }
    return points;
}

// ---------------------------------------------------------------------------------------------------------------------
// Benchmarks

using Registrar = std::function<void(const std::string &, std::function<void(benchmark::State &)>)>;

void overlay(const Case &c, const Registrar &add) {
    GeosPtr a = geos_read(read_file(c["a"])), b = geos_read(read_file(c["b"]));
    double size = c.number("gridsize");
    auto geos_check = [&](const char *what, GEOSGeometry *r, const std::string &key, double tolerance) {
        GeosPtr result = geos_own(r);
        check_value(std::string("GEOS area of the ") + what, geos_area(result.get()), c.number(key), tolerance);
    };
    geos_check("intersection", GEOSIntersection_r(geos, a.get(), b.get()), "intersection", 1e-9);
    geos_check("union", GEOSUnion_r(geos, a.get(), b.get()), "union", 1e-9);
    geos_check("intersection on the grid", GEOSIntersectionPrec_r(geos, a.get(), b.get(), size), "grid", 1e-3);
    add(name("Overlay", "geosIntersection", c, "shape"), [=](benchmark::State &s) {
        geos_time(s, [&] { return GEOSIntersection_r(geos, a.get(), b.get()); });
    });
    add(name("Overlay", "geosUnion", c, "shape"), [=](benchmark::State &s) {
        geos_time(s, [&] { return GEOSUnion_r(geos, a.get(), b.get()); });
    });
    add(name("Overlay", "geosIntersectionOnGrid", c, "shape"), [=](benchmark::State &s) {
        geos_time(s, [&] { return GEOSIntersectionPrec_r(geos, a.get(), b.get(), size); });
    });

    // CGAL computes exactly, with exact constructions; it has no overlay on a grid
    auto ca = std::make_shared<PolygonSet>(cgal_polygons(a.get()));
    auto cb = std::make_shared<PolygonSet>(cgal_polygons(b.get()));
    auto intersection = [ca, cb] { PolygonSet r(*ca); r.intersection(*cb); return cgal_result(r); };
    auto union_ = [ca, cb] { PolygonSet r(*ca); r.join(*cb); return cgal_result(r); };
    check_value("CGAL area of the intersection", cgal_area(intersection()), c.number("intersection"), 1e-9);
    check_value("CGAL area of the union", cgal_area(union_()), c.number("union"), 1e-9);
    add(name("Overlay", "cgalIntersection", c, "shape"), [=](benchmark::State &s) {
        for (auto _: s) benchmark::DoNotOptimize(intersection());
    });
    add(name("Overlay", "cgalUnion", c, "shape"), [=](benchmark::State &s) {
        for (auto _: s) benchmark::DoNotOptimize(union_());
    });
}

void relate(const Case &c, const Registrar &add) {
    GeosPtr a = geos_read(read_file(c["a"])), b = geos_read(read_file(c["b"]));
    char *matrix = GEOSRelate_r(geos, a.get(), b.get());
    check(matrix && c["matrix"] == matrix, "GEOS matrix differs: " + std::string(matrix ? matrix : "?"));
    GEOSFree_r(geos, matrix);
    bool intersects = c["intersects"] == "true";
    check((GEOSIntersects_r(geos, a.get(), b.get()) == 1) == intersects, "GEOS intersects differs");
    add(name("Relate", "geosMatrix", c, "shape"), [=](benchmark::State &s) {
        for (auto _: s) {
            char *m = GEOSRelate_r(geos, a.get(), b.get());
            benchmark::DoNotOptimize(m);
            GEOSFree_r(geos, m);
        }
    });
    add(name("Relate", "geosIntersects", c, "shape"), [=](benchmark::State &s) {
        for (auto _: s) benchmark::DoNotOptimize(GEOSIntersects_r(geos, a.get(), b.get()));
    });

    // CGAL has no DE-9IM matrix. Its do_intersect asks whether the interiors meet, which equals intersects here.
    auto ca = std::make_shared<PolygonSet>(cgal_polygons(a.get()));
    auto cb = std::make_shared<PolygonSet>(cgal_polygons(b.get()));
    check(ca->do_intersect(*cb) == intersects, "CGAL do_intersect differs");
    add(name("Relate", "cgalIntersects", c, "shape"), [=](benchmark::State &s) {
        for (auto _: s) benchmark::DoNotOptimize(ca->do_intersect(*cb));
    });
}

void buffer(const Case &c, const Registrar &add) {
    // CGAL has no buffer of this kind: its offsets are curved and not comparable.
    GeosPtr g = geos_read(read_file(c["input"]));
    double distance = c.number("distance");
    GeosPtr result = geos_own(GEOSBuffer_r(geos, g.get(), distance, 8)); // 8 segments per quadrant, as JTS
    check_value("GEOS area of the buffer", geos_area(result.get()), c.number("area"), 1e-2);
    add(name("Buffer", "geos", c, "input"), [=](benchmark::State &s) {
        geos_time(s, [&] { return GEOSBuffer_r(geos, g.get(), distance, 8); });
    });
}

void delaunay(const Case &c, const Registrar &add) {
    using Triangulation = CGAL::Delaunay_triangulation_2<Epick>;
    GeosPtr g = geos_read(read_file(c["points"]));
    double triangles = c.number("triangles");
    GeosPtr result = geos_own(GEOSDelaunayTriangulation_r(geos, g.get(), 0, 0));
    // like JTS, GEOS is not exact and can miss a few triangles at the border
    check_value("GEOS number of triangles", GEOSGetNumGeometries_r(geos, result.get()), triangles, 1e-2);
    add(name("Delaunay", "geos", c, "input"), [=](benchmark::State &s) {
        geos_time(s, [&] { return GEOSDelaunayTriangulation_r(geos, g.get(), 0, 0); });
    });

    auto points = std::make_shared<std::vector<Epick::Point_2>>(cgal_points(g.get()));
    Triangulation t(points->begin(), points->end());
    check_value("CGAL number of triangles", t.number_of_faces(), triangles, 0);
    add(name("Delaunay", "cgal", c, "input"), [=](benchmark::State &s) {
        for (auto _: s) {
            Triangulation triangulation(points->begin(), points->end());
            benchmark::DoNotOptimize(triangulation.number_of_faces());
        }
    });
}

void wkb(const Case &c, const Registrar &add) {
    auto bytes = std::make_shared<std::vector<unsigned char>>(read_file(c["input"]));
    GeosPtr g = geos_read(*bytes);
    auto writer = std::shared_ptr<GEOSWKBWriter>(GEOSWKBWriter_create_r(geos),
                                                 [](GEOSWKBWriter *w) { GEOSWKBWriter_destroy_r(geos, w); });
    GEOSWKBWriter_setByteOrder_r(geos, writer.get(), GEOS_WKB_NDR);
    GEOSWKBWriter_setOutputDimension_r(geos, writer.get(), 2);
    size_t size;
    unsigned char *written = GEOSWKBWriter_write_r(geos, writer.get(), g.get(), &size);
    check(size == bytes->size() && std::memcmp(written, bytes->data(), size) == 0, "GEOS WKB differs");
    GEOSFree_r(geos, written);
    add(name("Wkb", "geosRead", c, ""), [=](benchmark::State &s) {
        // a new reader each time, as JTS does in the Java benchmark
        geos_time(s, [&] {
            GEOSWKBReader *reader = GEOSWKBReader_create_r(geos);
            GEOSGeometry *r = GEOSWKBReader_read_r(geos, reader, bytes->data(), bytes->size());
            GEOSWKBReader_destroy_r(geos, reader);
            return r;
        });
    });
    add(name("Wkb", "geosWrite", c, ""), [=](benchmark::State &s) {
        for (auto _: s) {
            size_t n;
            unsigned char *w = GEOSWKBWriter_write_r(geos, writer.get(), g.get(), &n);
            benchmark::DoNotOptimize(w);
            GEOSFree_r(geos, w);
        }
    });
}

void orientation(const Case &c, const Registrar &add) {
    std::vector<unsigned char> raw = read_file(c["triangles"]);
    auto t = std::make_shared<std::vector<double>>(raw.size() / 8);
    std::memcpy(t->data(), raw.data(), raw.size()); // little endian, as the machines this runs on
    const std::string signs = c["signs"];
    auto sign = [](int s) { return "-0+"[s + 1]; };

    auto points = std::make_shared<std::vector<Epick::Point_2>>();
    for (size_t i = 0; i < t->size(); i += 2) points->emplace_back((*t)[i], (*t)[i + 1]);
    for (size_t k = 0; k < signs.size(); k++) {
        const double *p = t->data() + 6 * k;
        check(sign(GEOSOrientationIndex_r(geos, p[0], p[1], p[2], p[3], p[4], p[5])) == signs[k],
              "GEOS orientation differs");
        const auto *q = points->data() + 3 * k;
        check(sign(CGAL::orientation(q[0], q[1], q[2])) == signs[k], "CGAL orientation differs");
    }
    const size_t count = signs.size();
    // the time of one orientation, like @OperationsPerInvocation in Java: see the counter "operations"
    add(name("Orientation", "geos", c, "kind", false), [=](benchmark::State &s) {
        for (auto _: s) {
            int sum = 0;
            for (size_t k = 0; k < count; k++) {
                const double *p = t->data() + 6 * k;
                sum += GEOSOrientationIndex_r(geos, p[0], p[1], p[2], p[3], p[4], p[5]);
            }
            benchmark::DoNotOptimize(sum);
        }
        s.counters["operations"] = count;
    });
    add(name("Orientation", "cgal", c, "kind", false), [=](benchmark::State &s) {
        for (auto _: s) {
            int sum = 0;
            for (size_t k = 0; k < count; k++) {
                const auto *q = points->data() + 3 * k;
                sum += CGAL::orientation(q[0], q[1], q[2]);
            }
            benchmark::DoNotOptimize(sum);
        }
        s.counters["operations"] = count;
    });
}

} // namespace

int main(int argc, char **argv) {
    if (argc < 2 || argv[1][0] == '-') {
        std::cerr << "Usage: native-bench <shapes folder> [Google Benchmark options]\n";
        return 2;
    }
    folder = argv[1];
    argv[1] = argv[0];
    argc--;
    argv++;
    benchmark::Initialize(&argc, argv);

    geos = GEOS_init_r();
    GEOSContext_setNoticeHandler_r(geos, geos_message);
    GEOSContext_setErrorHandler_r(geos, geos_message);
    benchmark::AddCustomContext("geos", GEOSversion());
    benchmark::AddCustomContext("cgal", CGAL_VERSION_STR);
    benchmark::AddCustomContext("compiler", "g++ " __VERSION__);

    Registrar add = [](const std::string &name, std::function<void(benchmark::State &)> fn) {
        auto *b = benchmark::RegisterBenchmark(name, fn);
        b->UseRealTime();
        b->Unit(name.rfind("Orientation", 0) == 0 ? benchmark::kNanosecond : benchmark::kMicrosecond);
    };
    try {
        for (const Case &c: read_cases()) {
            if (c.kind == "overlay") overlay(c, add);
            else if (c.kind == "relate") relate(c, add);
            else if (c.kind == "buffer") buffer(c, add);
            else if (c.kind == "delaunay") delaunay(c, add);
            else if (c.kind == "wkb") wkb(c, add);
            else if (c.kind == "orientation") orientation(c, add);
            else throw std::runtime_error("Unknown case: " + c.kind);
        }
    } catch (const std::exception &e) {
        std::cerr << "Check failed, nothing timed: " << e.what() << "\n";
        return 1;
    }
    benchmark::RunSpecifiedBenchmarks();
    benchmark::Shutdown();
    GEOS_finish_r(geos);
    return 0;
}
