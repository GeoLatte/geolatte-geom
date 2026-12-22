[![Build Status](https://github.com/GeoLatte/geolatte-geom/actions/workflows/java-ci.yml/badge.svg)](https://github.com/GeoLatte/geolatte-geom/actions/workflows/java-ci.yml)
[![javadoc](https://javadoc.io/badge2/org.geolatte/geolatte-geom/javadoc.svg)](https://javadoc.io/doc/org.geolatte/geolatte-geom)

# Geolatte-geom

A geometry model for Java with:

* immutable data structures
* support for 2D, 3D, 2DM and 3DM geometries
* A DSL for creating Geometries
* support for several dialects of WKT/WKB (SFA 1.1.0 and 1.2.1, Postgis, MySQL, SAP HANA, and DB2 for WKT only)
* Codecs for translating from/to native database formats for Postgis, MySQL, Oracle (`SDO_GEOMETRY`), Microsoft SQL
  Server (`GEOMETRY` and `GEOGRAPHY`), and DB2 (as used by Hibernate Spatial).
* Pluggable, extendable Geometry operations
* Exact spatial predicates (DE-9IM), validity and simplicity tests, robust against rounding errors, correctly
  rounded area, centroid, distance and length, and exact set operations (intersection, union, difference) and
  buffers with snap rounding to the double grid or a fixed precision grid
* The same exact operations for geographic (longitude/latitude) geometries on the ellipsoid: predicates, validity,
  set operations and buffers (on the double grid or a fixed grid in degrees), convex hulls, and geodesic length, area and distance
  in metres, with polygons that may contain a pole, cross the antimeridian or be larger than a hemisphere
* Coordinate reference system aware
* space filling curves

The library's geometry model is largely based on the
[Simple Feature Access (1.2.1) specification](https://portal.ogc.org/files/?artifact_id=25355).

GeoLatte-geom is fully interoperable with [the Java Topology Suite (JTS)](https://github.com/locationtech/jts).
JTS is an optional dependency: add `org.locationtech.jts:jts-core` to your project to use the conversions in
`org.geolatte.geom.jts` or `JTSGeometryOperations`.

# Using Geolatte-geom

Currently we require Java 17 or later.

Building and running the full test suite requires JDK 25. Production code is compiled
with `--release 17`, and test code defaults to `--release 25`. CI also builds and
runs the Java 17-compatible tests on JDK 17 and 21 using
`-Dmaven.compiler.testRelease=17`.

The library is published on Maven Central. For Maven, you can include the following dependency.

```xml

<dependency>
    <groupId>org.geolatte</groupId>
    <artifactId>geolatte-geom</artifactId>
    <version>2.0</version>
</dependency>
```

# Documentation

- [Quick start](docs/quick-start.md): creating geometries and encoding them to WKT/WKB
- [Manual](docs/manual.md): the geometry model, coordinate reference systems, geometry operations, coordinate
  transformations, encoding and decoding, and more
- [Exact computational geometry](docs/exact-cga.md): the exact predicates and algorithms, their guarantees and
  performance
- [Geographic operations](docs/geographic-operations.md): the design of the operations on the ellipsoid, with links
  to the notes on each of them
- [Migrating from version 1](docs/migration.md): the changes in behaviour since version 1
- [Javadoc on javadoc.io](https://javadoc.io/doc/org.geolatte/geolatte-geom)

# GeoJSON

GeoJSON support is provided by separate modules, depending on the Jackson version you use:

- [`geolatte-geojson-jackson2`](json-jackson2/README.md) for Jackson 2.x
- [`geolatte-geojson-jackson3`](json-jackson3/README.md) for Jackson 3.x

Both are thin adapters on top of `geolatte-geojson-core`, which holds the Jackson-independent GeoJSON encoding and
decoding logic. The GeoJSON modules are versioned independently of `geolatte-geom`.

# Releasing

Releases are published automatically to Maven Central via GitHub Actions when a version tag is pushed.

The repository has two independently versioned release lines: `geom` (`geolatte-geom`, versioned by `${revision}` in
the root `pom.xml`) and `geojson` (the three GeoJSON modules). The tag prefix selects what is published:

| Tag           | Publishes                                   |
|---------------|---------------------------------------------|
| `geom-v*`     | `geolatte-geom` only                        |
| `geojson-v*`  | the three GeoJSON modules only              |
| `v*`          | all modules                                 |

Publishing a version that is already on Maven Central fails, so only use `v*` when both lines have a new version.
For example, to release `geolatte-geom` on its own:

```bash
scripts/bump-version.sh geom 2.0
git commit -am "Set revision to 2.0"
git tag -a geom-v2.0 -m "Release geolatte-geom 2.0"
git push origin main geom-v2.0
```

See [docs/release-process.md](docs/release-process.md) for the details of both release lines, SNAPSHOT releases and
manual deploys.

The GitHub Actions workflow will:
1. Build the project with Java 25, targeting Java 17 for the published libraries
2. Run all tests
3. Generate source and JavaDoc JARs
4. Sign all artifacts with GPG
5. Publish to Maven Central
6. Create a GitHub Release

Artifacts typically appear on Maven Central within 15-30 minutes.

# License

Copyright (C) 2010-2026 Geovise BV - Indiestraat 35/401 - 2000 Antwerpen

SPDX-License-Identifier: LGPL-3.0-or-later

GeoLatte is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General Public
License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
version.

GeoLatte is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty
of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License for more details.

The full license text is in [LICENSE](LICENSE). The GPL version 3 text it incorporates is in
[licenses/gnu-gpl-v3.txt](licenses/gnu-gpl-v3.txt).
