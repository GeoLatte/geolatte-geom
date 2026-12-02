/**
 * Algorithms for geometries with a geographic (longitude/latitude) coordinate reference system: the measures and the
 * geodesic densification behind {@link org.geolatte.geom.GeographicGeometryOperations}, and the representation of
 * positions as {@link org.geolatte.geom.cga.geographic.NVector}s. The exact kernel is in
 * {@link org.geolatte.geom.cga.geographic.exact}.
 *
 * <p>The design is described in {@code docs/geographic-operations.md}, the derivations of the bounds in
 * {@code docs/geographic-measures.md}, {@code docs/geographic-kernel.md} and {@code docs/geographic-snap-bound.md}.</p>
 */
package org.geolatte.geom.cga.geographic;
