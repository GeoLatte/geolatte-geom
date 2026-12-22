/**
 * Algorithms for geometries with a geographic (longitude/latitude) coordinate reference system, behind
 * {@link org.geolatte.geom.GeographicGeometryOperations}: the measures and the geodesic densification, the
 * representation of positions as {@link org.geolatte.geom.cga.geographic.NVector}s, and the exact topological
 * operations {@link org.geolatte.geom.cga.geographic.GeographicRelate},
 * {@link org.geolatte.geom.cga.geographic.GeographicValidity},
 * {@link org.geolatte.geom.cga.geographic.GeographicSimplicity},
 * {@link org.geolatte.geom.cga.geographic.GeographicBoundary} and
 * {@link org.geolatte.geom.cga.geographic.GeographicOverlay}, with the snap rounding that the overlay builds on
 * (internal), and the area and distance of polygons and geometries with great elliptic edges,
 * {@link org.geolatte.geom.cga.geographic.GeographicArea} and
 * {@link org.geolatte.geom.cga.geographic.GeographicDistance}, and the buffer,
 * {@link org.geolatte.geom.cga.geographic.GeographicBuffer}. The exact kernel is in {@link org.geolatte.geom.cga.geographic.exact}.
 *
 * <p>The design is described in {@code docs/geographic-operations.md}, the relate engine and validity in
 * {@code docs/geographic-relate.md}, the snap rounding and its proofs in {@code docs/geographic-snap-rounding.md}, the
 * overlay in {@code docs/geographic-overlay.md}, its fixed grids in {@code docs/geographic-fixed-grid.md}, the area and
 * distance in {@code docs/geographic-area-distance.md}, the buffer in {@code docs/geographic-buffer.md},
 * and the derivations of the bounds in {@code docs/geographic-measures.md},
 * {@code docs/geographic-kernel.md} and {@code docs/geographic-snap-bound.md}.</p>
 */
package org.geolatte.geom.cga.geographic;
