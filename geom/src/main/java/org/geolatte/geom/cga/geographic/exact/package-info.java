/**
 * The exact kernel for geometries with a geographic coordinate reference system: exact predicates on positions of
 * the ellipsoid and on the great elliptic arcs between them ({@link
 * org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates}), the exactly rounded crossing point of two edges
 * ({@link org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions}), snapping to the grid of double
 * longitudes and latitudes ({@link org.geolatte.geom.cga.geographic.exact.LonLatGrid}), rounding to a fixed grid
 * of longitudes and latitudes ({@link org.geolatte.geom.cga.geographic.exact.FixedLonLatGrid}), and the predicates of
 * the snap rounding ({@link org.geolatte.geom.cga.geographic.exact.SnapPredicates}).
 *
 * <p>Positions are {@link org.geolatte.geom.cga.geographic.NVector}s. The derivations are in
 * {@code docs/geographic-kernel.md}, {@code docs/geographic-snap-bound.md}, {@code docs/geographic-snap-rounding.md}
 * and {@code docs/geographic-fixed-grid.md}.</p>
 */
package org.geolatte.geom.cga.geographic.exact;
