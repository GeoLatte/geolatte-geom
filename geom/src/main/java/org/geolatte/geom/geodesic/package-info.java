/**
 * Geodesics on an ellipsoid of revolution: a vendored copy of GeographicLib-Java 2.1 by Charles Karney.
 *
 * <p><b>Internal package.</b> It is not part of the geolatte API and can change without notice. The geographic
 * operations build on it.</p>
 *
 * <h2>Provenance</h2>
 *
 * <p>The classes are copied from GeographicLib-Java 2.1 (tag {@code v2.1} of
 * <a href="https://github.com/geographiclib/geographiclib-java">geographiclib-java</a>, the same source as the
 * {@code net.sf.geographiclib:GeographicLib-Java:2.1} artifact). The upstream structure, names and comments are
 * kept, so that a new upstream release can be compared with a diff. The documentation of the algorithms is in the
 * class comments and in C. F. F. Karney, <i>Algorithms for geodesics</i>, J. Geodesy 87, 43&ndash;55 (2013),
 * <a href="https://doi.org/10.1007/s00190-012-0578-z">doi:10.1007/s00190-012-0578-z</a>.</p>
 *
 * <h2>Changes from upstream</h2>
 *
 * <ol>
 *   <li>The package is renamed from {@code net.sf.geographiclib}. The classes {@code Gnomonic} and
 *   {@code GnomonicData} are left out.</li>
 *   <li>The transcendental functions ({@code sin}, {@code cos}, {@code atan}, {@code atan2}, {@code log1p},
 *   {@code cbrt}) are taken from {@link java.lang.StrictMath} instead of {@link java.lang.Math}, so results are
 *   bit-identical on every platform. {@code Math} may use platform intrinsics; with upstream, switching them off
 *   changed 3% of the inverse distances, by up to 11 nm. The functions whose results are fully specified
 *   ({@code sqrt}, {@code abs}, {@code copySign}, {@code IEEEremainder}, ...) are unchanged.</li>
 *   <li>{@code Math.toRadians} and {@code Math.toDegrees} are replaced by multiplications with
 *   {@link org.geolatte.geom.geodesic.GeoMath#DEGREES_TO_RADIANS} and
 *   {@link org.geolatte.geom.geodesic.GeoMath#RADIANS_TO_DEGREES}. The JDK computes the same products, but only
 *   promises an approximation; the error analysis in {@code docs/geographic-snap-bound.md} relies on them.</li>
 *   <li>{@code Math.hypot} is replaced by {@link org.geolatte.geom.geodesic.GeoMath#hypot}, a square root of the
 *   sum of squares that falls back to {@code StrictMath.hypot} when that sum underflows or overflows.</li>
 *   <li>The coefficient tables of the series in {@code Geodesic} are static constants instead of local arrays that
 *   are filled on every call, and the temporary objects of the inverse problem are reused per thread. The objects
 *   returned to callers are still new on every call, and the results are identical to those of the code before this
 *   change.</li>
 * </ol>
 *
 * <p>Changes 3 and 5 do not change any result: on Karney's test set of 500,000 geodesics, the inverse and direct
 * results are bit-identical to those of upstream with only changes 2 and 4. The results are also bit-identical on
 * JDK 17, 25 and 27
 * ({@code GeodTestRegressionTest}). Accuracy is that of upstream: the inverse distance is within 11.2 nm and the
 * direct position within 15.4 nm on WGS84. The inverse problem takes about 0.72 of upstream's time (394 instead of
 * 548 ns for a distance, JDK 25) and allocates 435 instead of 1,630 bytes per call.</p>
 *
 * <h2>Licence</h2>
 *
 * <p>GeographicLib is licensed under the MIT licence; the licence text is also in the resource
 * {@code geographiclib_license}:</p>
 *
 * <pre>
 * The MIT License (MIT).
 *
 * Copyright (c) 2008-2023, Charles Karney
 *
 * Permission is hereby granted, free of charge, to any person
 * obtaining a copy of this software and associated documentation
 * files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use, copy,
 * modify, merge, publish, distribute, sublicense, and/or sell copies
 * of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
 * MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT.  IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
 * DEALINGS IN THE SOFTWARE.
 * </pre>
 */
package org.geolatte.geom.geodesic;
