/*
 * This file is part of the GeoLatte project.
 *
 *     GeoLatte is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU Lesser General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     GeoLatte is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public License
 *     along with GeoLatte.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2010 - 2014 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.crs;

import org.geolatte.geom.*;

import java.util.ArrayList;
import java.util.List;

import static java.lang.String.format;
import static org.geolatte.geom.crs.Units.METER;

/**
 * Common coordinate reference systems.
 *
 * @author Karel Maesen, Geovise BVBA
 * creation-date: 3/31/14
 */
public class CoordinateReferenceSystems {

    public static ProjectedCoordinateReferenceSystem mkProjected(CrsId srid, LinearUnit unit) {
        return new ProjectedCoordinateReferenceSystem(srid, "Generic 2D Projected",
                mkGeographic(Units.DEGREE), Projection.UNKNOWN, new ArrayList<>(),
                new CartesianCoordinateSystem2D(new StraightLineAxis("X", CoordinateSystemAxisDirection.EAST, unit), new
                        StraightLineAxis("Y", CoordinateSystemAxisDirection.NORTH, unit)));
    }

    /**
     * Creates a generic projected coordinate reference system using the specified units of length for coordinates.
     * <p>
     * A generic system is one without a precisely defined Coordinate Reference System
     *
     * @param unit the unit to use for the planar coordinates.
     * @return a {@code CoordinateReferenceSystem} with the specified length units
     */
    public static ProjectedCoordinateReferenceSystem mkProjected(LinearUnit unit) {
        return mkProjected(CrsId.UNDEFINED, unit);
    }

    /**
     * Creates a generic geographic coordinate reference system using the specified units of length for coordinates.
     * <p>
     * A generic system is one without a precisely defined datum or ellipsoid.
     *
     * @param unit the unit to use for the planar coordinates.
     * @return a {@code CoordinateReferenceSystem}
     */
    public static GeographicCoordinateReferenceSystem mkGeographic(CrsId srid, AngularUnit unit) {
        return new Geographic2DCoordinateReferenceSystem(srid, "Generic 2D Geographic", new
                EllipsoidalCoordinateSystem2D(new GeodeticLatitudeCSAxis("Lat", unit), new GeodeticLongitudeCSAxis
                ("Lon", unit)));
    }

    public static GeographicCoordinateReferenceSystem mkGeographic(AngularUnit unit) {
        return mkGeographic(CrsId.UNDEFINED, unit);
    }

    /**
     * Returns a {@code CoordinateReferenceSystem} derived from the specified @{code {@link CoordinateReferenceSystem}}
     * but extended with the specified axis
     *
     * @param baseCrs      the base Coordinate Reference System
     * @param verticalUnit the Unit for the Vertical axis (or null if not required)
     * @param measureUnit  the Unit for measures (or null if not required)
     * @return a {@code CoordinateReferenceSystem} with at least the specified dimension, and using the specified
     * crs as base
     */
    public static CoordinateReferenceSystem<?> mkCoordinateReferenceSystem(
            CoordinateReferenceSystem<?> baseCrs, LinearUnit verticalUnit, LinearUnit measureUnit) {

        CoordinateReferenceSystem<?> result = baseCrs;
        if (verticalUnit != null &&
                !hasVerticalAxis(baseCrs)) {
            result = addVerticalSystem(result, verticalUnit);
        }
        if (measureUnit != null && !hasMeasureAxis(baseCrs)) {
            result = addLinearSystem(result, measureUnit);
        }
        return result;
    }

    public static CoordinateReferenceSystem<?> mkCoordinateReferenceSystem(
            int epsgCode, LinearUnit verticalUnit, LinearUnit measureUnit) {

        return mkCoordinateReferenceSystem(
                CrsRegistry.getCoordinateReferenceSystemForEPSG(epsgCode, PROJECTED_2D_METER),
                verticalUnit,
                measureUnit
        );

    }


    @SuppressWarnings("unchecked")
    public static <P extends Position> CoordinateReferenceSystem<P> mkCoordinateReferenceSystem(
            CoordinateReferenceSystem<?> baseCrs, LinearUnit verticalUnit, LinearUnit measureUnit, Class<P> positionType) {

        CoordinateReferenceSystem<?> crs = mkCoordinateReferenceSystem(baseCrs, verticalUnit, measureUnit);

        if (crs.getPositionClass().equals(positionType)) {
            return (CoordinateReferenceSystem<P>) crs;
        }

        throw new IllegalArgumentException(format("Invalid positionClass: %s not equals %s",
                crs.getPositionClass().getName(), positionType.getName()));
    }

    /**
     * Creates a 1-Dimensional {@code LinearCoordinateReferenceSystem}
     *
     * @param unit the linear unit tot use
     * @return a  {@code LinearCoordinateReferenceSystem} with an M-axis
     */
    public static LinearCoordinateReferenceSystem mkLinear(LinearUnit unit) {
        return new LinearCoordinateReferenceSystem("measure", new MeasureStraightLineAxis("M", unit));
    }

    /**
     * Creates a 1-Dimensional {@code VerticalCoordinateReferenceSystem}
     *
     * @param unit the linear unit to use
     * @return a  {@code LinearCoordinateReferenceSystem} with an Z-axis
     */
    public static VerticalCoordinateReferenceSystem mkVertical(LinearUnit unit) {
        return new VerticalCoordinateReferenceSystem(CrsId.UNDEFINED, "vertical", VerticalDatum
                .UNKNOWN_VERTICAL_DATUM, new VerticalStraightLineAxis("Z", unit));
    }

    /**
     * @param base
     * @param ods
     * @param resultCSPtype the Position class for the result of the combined coordinate reference system
     * @param <P>
     * @param <R>
     * @return
     */
    @SuppressWarnings("unchecked")
    public static <P extends Position, R extends Position> CompoundCoordinateReferenceSystem<R> combine
    (CoordinateReferenceSystem<P> base, SingleCoordinateReferenceSystem ods, Class<R> resultCSPtype) {
        CompoundCoordinateReferenceSystem<R> result = (CompoundCoordinateReferenceSystem<R>) combine(base, ods);
        //check whether resultCSPtype fits
        if(!result.getPositionClass().equals(resultCSPtype)) {
            throw new IllegalArgumentException("Specified Position class inconsistent with result");
        };
        //TODO -- also change the CrsId of the result, if not we risk inconsistency between CRS and CrsId
        return result;
    }

    public static <P extends Position, R extends Position> CompoundCoordinateReferenceSystem<R> addLinearSystem
            (CoordinateReferenceSystem<P> base, Class<R> resultCSPtype, LinearUnit unit) {
        return combine(base, mkLinear(unit), resultCSPtype);
    }

    public static <P extends Position, R extends Position> CompoundCoordinateReferenceSystem<R> addVerticalSystem
            (CoordinateReferenceSystem<P> base, Class<R> resultCSPtype, LinearUnit unit) {
        return combine(base, mkVertical(unit), resultCSPtype);
    }

    /**
     * Turn a geographic CRS into a projected CRS, using a no-op projection
     *
     * @param original
     * @return
     */
    public static <P extends Position> ProjectedCoordinateReferenceSystem asProjected(CoordinateReferenceSystem<P> original) {
        //we use WGS84 as the source geocrs, because it really doesn't matter with a no-op projection
        return new ProjectedCoordinateReferenceSystem(original.getCrsId(), original.getName(), WGS84,
                Projection.NOOP, new ArrayList<>(), CartesianCoordinateSystem2D.DEFAULT);
    }

    @SuppressWarnings("unchecked")
    public static <P extends Position> CompoundCoordinateReferenceSystem<?> combine
            (CoordinateReferenceSystem<P> base, SingleCoordinateReferenceSystem ods) {
        if (base instanceof CompoundCoordinateReferenceSystem) {
            List<SingleCoordinateReferenceSystem<?>> components = ((CompoundCoordinateReferenceSystem<P>) base)
                    .getComponents();
            List<SingleCoordinateReferenceSystem<?>> nc = new ArrayList<SingleCoordinateReferenceSystem<?>>(components);
            nc.add(ods);
            return new CompoundCoordinateReferenceSystem(base.getName() + "+" + ods.getName(), nc.toArray(
                    new SingleCoordinateReferenceSystem[0]));
        } else if (base instanceof SingleCoordinateReferenceSystem) {
            SingleCoordinateReferenceSystem<P> single = (SingleCoordinateReferenceSystem<P>) base;
            return new CompoundCoordinateReferenceSystem(single.getName() + "+" + ods.getName(), single, ods);
        }

        throw new UnsupportedOperationException("Unsupported type of coordinate reference system");
    }

    public static <P extends Position> CompoundCoordinateReferenceSystem<?> addLinearSystem
            (CoordinateReferenceSystem<P> base, LinearUnit unit) {
        return combine(base, mkLinear(unit));
    }

    public static <P extends Position> CompoundCoordinateReferenceSystem<?> addVerticalSystem
            (CoordinateReferenceSystem<P> base, LinearUnit unit) {
        return combine(base, mkVertical(unit));
    }

    /**
     * Returns a {@code CoordinateReferenceSystem} that shares the horizontal base of {@code crs}
     * but whose vertical (Z) and measure (M) axes are exactly as requested by {@code hasZ} and {@code hasM}.
     *
     * <p>This is the canonical form of {@code adjustTo}. It is bidirectional: it adds axes that are
     * missing from {@code crs} and strips axes that should not be present in the result.
     *
     * <h4>Definitions</h4>
     * <ul>
     *   <li>The <em>shape</em> of a CRS is the pair {@code (hasZ, hasM)} where {@code hasZ} indicates
     *       the presence of a vertical (Z) axis and {@code hasM} indicates the presence of a measure (M) axis.</li>
     *   <li>The <em>horizontal base</em> of a CRS is its 2D anchor: the CRS itself when it is a
     *       {@link SingleCoordinateReferenceSystem}, or {@link CompoundCoordinateReferenceSystem#getBase()}
     *       when it is compound. Two CRSes share a horizontal base iff their base {@code CrsId}s are equal.</li>
     * </ul>
     *
     * <h4>Postconditions</h4>
     * The returned CRS {@code result} satisfies:
     * <ol>
     *   <li>{@code result} has the same horizontal base as {@code crs} (same datum, axes and EPSG code).</li>
     *   <li>{@code result.hasZ() == hasZ} and {@code result.hasM() == hasM}.</li>
     *   <li>Z and/or M axes that have to be added use {@link Units#METER}.</li>
     *   <li>The result is canonicalised through {@link CrsRegistry}, so repeated calls with the same
     *       {@code (base, hasZ, hasM)} triple return the same instance.</li>
     * </ol>
     *
     * <h4>Special cases</h4>
     * <ul>
     *   <li>If {@code crs} already has the requested shape, it is returned unchanged.</li>
     *   <li>If {@code hasZ == false && hasM == false}, the result is the horizontal base of {@code crs},
     *       regardless of how many axes {@code crs} had.</li>
     * </ul>
     *
     * @param crs   the input coordinate reference system
     * @param hasZ  whether the result must have a vertical (Z) axis
     * @param hasM  whether the result must have a measure (M) axis
     * @return a {@code CoordinateReferenceSystem} sharing the horizontal base of {@code crs} with the requested shape
     */
    public static CoordinateReferenceSystem<?> adjustTo(CoordinateReferenceSystem<?> crs, boolean hasZ, boolean hasM) {
        if (crs.hasZ() == hasZ && crs.hasM() == hasM) {
            return crs;
        }
        CoordinateReferenceSystem<?> base = horizontalBase(crs);
        CrsId extId = base.getCrsId().extend(hasZ ? METER : null, hasM ? METER : null);
        return CrsRegistry.computeIfAbsent(extId,
                key -> mkCoordinateReferenceSystem(base, hasZ ? METER : null, hasM ? METER : null));
    }

    private static CoordinateReferenceSystem<?> horizontalBase(CoordinateReferenceSystem<?> crs) {
        if (crs instanceof CompoundCoordinateReferenceSystem) {
            return ((CompoundCoordinateReferenceSystem<?>) crs).getBase();
        }
        return crs;
    }

    /**
     * Convenience overload of {@link #adjustTo(CoordinateReferenceSystem, int, boolean)} with {@code hasM = false}.
     *
     * <p>A 3rd coordinate is interpreted as Z (the GeoJSON/WKB convention), never as M.
     *
     * @param crs                 the input coordinate reference system
     * @param coordinateDimension the desired total number of coordinates per position (2, 3 or 4)
     * @return a {@code CoordinateReferenceSystem} sharing the horizontal base of {@code crs} with the requested dimension
     */
    public static CoordinateReferenceSystem<?> adjustTo(CoordinateReferenceSystem<?> crs, int coordinateDimension) {
        return adjustTo(crs, coordinateDimension, false);
    }

    /**
     * Convenience overload of {@link #adjustTo(CoordinateReferenceSystem, boolean, boolean)} that derives
     * the {@code (hasZ, hasM)} shape from a coordinate-count and an explicit {@code hasM} flag.
     *
     * <p>This form is intended for parsers that only know the <em>number</em> of coordinates per position
     * (e.g. GeoJSON coordinate arrays, WKT positions without Z/M markers) and need an external hint to
     * disambiguate a 3-coordinate position between XYZ and XYM.
     *
     * <h4>Mapping</h4>
     * <table>
     *   <caption>Derivation of {@code (hasZ, hasM)} from {@code (coordinateDimension, hasM)}</caption>
     *   <tr><th>{@code coordinateDimension}</th><th>{@code hasM}</th><th>derived shape</th><th>meaning</th></tr>
     *   <tr><td>{@code < 2}</td><td>(any)</td><td>(no constraint)</td><td>empty / no coordinate data — {@code crs} is returned unchanged</td></tr>
     *   <tr><td>2</td><td>false</td><td>{@code (false, false)}</td><td>XY</td></tr>
     *   <tr><td>3</td><td>false</td><td>{@code (true,  false)}</td><td>XYZ</td></tr>
     *   <tr><td>3</td><td>true</td> <td>{@code (false, true)} </td><td>XYM</td></tr>
     *   <tr><td>4</td><td>(any)</td><td>{@code (true,  true)} </td><td>XYZM</td></tr>
     * </table>
     *
     * <p>The empty case ({@code coordinateDimension < 2}) exists because parsers of formats like GeoJSON
     * and WKT call this overload with the coordinate dimension extracted from their position arrays;
     * for an empty geometry that dimension is {@code 0} and there is no shape to constrain — in that
     * case {@code crs} is the parser's default and is returned as-is.
     *
     * <p>For {@code coordinateDimension >= 2}, the derived shape is applied via
     * {@link #adjustTo(CoordinateReferenceSystem, boolean, boolean)}, which is bidirectional —
     * axes are added or stripped as needed so the result has exactly the requested shape while
     * preserving the horizontal base of {@code crs}.
     *
     * @param crs                 the input coordinate reference system
     * @param coordinateDimension the desired total number of coordinates per position; values
     *                            below 2 are treated as "empty / no constraint" and pass {@code crs}
     *                            through unchanged
     * @param hasM                when {@code coordinateDimension == 3}, selects XYM ({@code true})
     *                            over XYZ ({@code false}); otherwise this flag is redundant (must be
     *                            {@code false} when {@code coordinateDimension == 2} and is implied by
     *                            {@code coordinateDimension == 4})
     * @return a {@code CoordinateReferenceSystem} sharing the horizontal base of {@code crs} with the requested shape
     * @throws IllegalArgumentException if {@code coordinateDimension > 4},
     *                                  or if {@code coordinateDimension == 2 && hasM == true}
     */
    public static CoordinateReferenceSystem<?> adjustTo(CoordinateReferenceSystem<?> crs, int coordinateDimension, boolean hasM) {
        // Empty / underspecified inputs (no coordinate data — typical for empty GeoJSON/WKT
        // geometries) carry no constraint on the CRS shape; leave crs as-is.
        if (coordinateDimension < 2) {
            return crs;
        }
        boolean targetHasZ;
        boolean targetHasM;
        switch (coordinateDimension) {
            case 2:
                if (hasM) {
                    throw new IllegalArgumentException(
                            "coordinateDimension=2 is incompatible with hasM=true");
                }
                targetHasZ = false;
                targetHasM = false;
                break;
            case 3:
                targetHasZ = !hasM;
                targetHasM = hasM;
                break;
            case 4:
                targetHasZ = true;
                targetHasM = true;
                break;
            default:
                throw new IllegalArgumentException(
                        "coordinateDimension must be at most 4 but was " + coordinateDimension);
        }
        return adjustTo(crs, targetHasZ, targetHasM);
    }


    /**
     * A generic projected 2D {@code CoordinateReferenceSystem} with meter coordinates
     */
    final public static SingleCoordinateReferenceSystem<C2D> PROJECTED_2D_METER = CoordinateReferenceSystems.mkProjected
            (Units.METER);

    /**
     * A generic projected 2DM {@code CoordinateReferenceSystem} with meter coordinates
     */
    final public static CompoundCoordinateReferenceSystem<C2DM> PROJECTED_2DM_METER = addLinearSystem(PROJECTED_2D_METER,
            C2DM.class, Units.METER);

    /**
     * A generic projected 3D {@code CoordinateReferenceSystem} with meter coordinates
     */
    final public static CompoundCoordinateReferenceSystem<C3D> PROJECTED_3D_METER = addVerticalSystem(PROJECTED_2D_METER, C3D
            .class, Units.METER);

    /**
     * A generic projected 3DM {@code CoordinateReferenceSystem} with meter coordinates
     */
    final public static CompoundCoordinateReferenceSystem<C3DM> PROJECTED_3DM_METER = addLinearSystem(PROJECTED_3D_METER,
            C3DM.class, Units.METER);

    /**
     * The WGS 84 {@code GeographicCoordinateReferenceSystem}
     */
    public static Geographic2DCoordinateReferenceSystem WGS84 = CrsRegistry
            .getGeographicCoordinateReferenceSystemForEPSG(4326);

    /**
     * The WGS 84/Pseudo-Mercator {@code ProjectedCoordinateReferenceSystem}
     * <p>
     * This is de de facto standard for Web mapping applications. See <a href="https://en.wikipedia.org/wiki/Web_Mercator#Identifiers">this Wikipedia article</a>
     * for more information, and some warnings of its use.
     */
    public static ProjectedCoordinateReferenceSystem WEB_MERCATOR = CrsRegistry
            .getProjectedCoordinateReferenceSystemForEPSG(3857);

    /**
     * The European ETRS89 geographic reference system.
     * <p>
     * This system can be used for all of Europe.
     */
    public static GeographicCoordinateReferenceSystem<G2D> ETRS89 = CrsRegistry
            .getGeographicCoordinateReferenceSystemForEPSG(4258);


    public static <P extends Position> boolean hasAxisOrder(CoordinateReferenceSystem<P> crs, int order) {
        CoordinateSystemAxis[] axes = crs.getCoordinateSystem().getAxes();
        for (CoordinateSystemAxis axis : axes) {
            if (axis.getNormalOrder() == order) {
                return true;
            }
        }
        return false;
    }

    /**
     * @deprecated User crs.hasZ()
     */
    @Deprecated
    public static <P extends Position> boolean hasVerticalAxis(CoordinateReferenceSystem<P> crs) {
        return crs.hasZ();
    }

    /**
     * @deprecated Use crs.hasM()
     */
    @Deprecated
    public static <P extends Position> boolean hasMeasureAxis(CoordinateReferenceSystem<P> crs) {
        return crs.hasM();
    }

}
