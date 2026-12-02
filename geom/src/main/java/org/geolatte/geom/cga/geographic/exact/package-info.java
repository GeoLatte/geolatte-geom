/**
 * The exact kernel for geometries with a geographic coordinate reference system: exact predicates on positions of
 * the ellipsoid and on the great elliptic arcs between them ({@link
 * org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates}), the exactly rounded crossing point of two edges
 * ({@link org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions}), and snapping to the grid of double
 * longitudes and latitudes ({@link org.geolatte.geom.cga.geographic.exact.LonLatGrid}).
 *
 * <p>Positions are {@link org.geolatte.geom.cga.geographic.NVector}s. The derivations are in
 * {@code docs/geographic-kernel.md} and {@code docs/geographic-snap-bound.md}.</p>
 */
package org.geolatte.geom.cga.geographic.exact;
