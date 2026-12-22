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
 * Copyright (C) 2010 - 2011 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.jts;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.CoordinateXYM;
import org.locationtech.jts.geom.CoordinateXYZM;
import org.locationtech.jts.geom.CoordinateSequence;
import org.locationtech.jts.geom.CoordinateSequenceFactory;
import org.locationtech.jts.geom.impl.CoordinateArraySequence;
import org.geolatte.geom.*;
import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.io.Serializable;
import java.util.Arrays;

import static org.geolatte.geom.crs.CoordinateReferenceSystems.*;

/**
 * A <code>CoordinateSequenceFactory</code> that creates JTS views of <code>PositionSequence</code>s (see
 * {@link PositionSequenceCoordinateSequence}), so that converting the JTS geometries back copies no coordinates.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 11/22/11
 */
class PointSequenceCoordinateSequenceFactory implements CoordinateSequenceFactory, Serializable {

    private static final long serialVersionUID = 6884205871950410216L;

    @Override
    public CoordinateSequence create(Coordinate[] coordinates) {
        if (coordinates == null) coordinates = new Coordinate[0];
        CoordinateReferenceSystem<?> crs = determineCRS(coordinates);
        return fromCoordinateArray(coordinates, crs);
    }

    @Override
    public CoordinateSequence create(CoordinateSequence coordSeq) {
        // a view is copied (cheaply, it shares the immutable positions), so that the result can be written to
        // independently
        return coordSeq instanceof PositionSequenceCoordinateSequence
                ? ((PositionSequenceCoordinateSequence) coordSeq).copy()
                : coordSeq;
    }

    @Override
    public CoordinateSequence create(int size, int dimension) {
        // This is causing problems when working with Geotools JTS class in
        // transformation.
        // This is just a quick fix in order to get this working...
//        if (dimension > 3)
//            throw new IllegalArgumentException("dimension must be <= 3");
        return new CoordinateArraySequence(size, dimension);
    }

    @Override
    public CoordinateSequence create(int size, int dimension, int measures) {
        int spatial = dimension - measures;
        if (measures > 1) {
            measures = 1;
        }

        if (spatial > 3) {
            spatial = 3;
        }

        if (spatial < 2) {
            spatial = 2;
        }
        return new CoordinateArraySequence(size, spatial + measures, measures);
    }

    @SuppressWarnings("unchecked")
    public <P extends Position> PositionSequence<P> toPositionSequence(CoordinateSequence cs,
                                                                       CoordinateReferenceSystem<P> crs) {
        if (cs instanceof PositionSequenceCoordinateSequence) {
            PositionSequence<?> source = ((PositionSequenceCoordinateSequence) cs).unmodifiedSource();
            if (source != null && Positions.getFactoryFor(crs).equals(source.getPositionFactory())) {
                return (PositionSequence<P>) source;
            }
        }

        double[] psc = new double[crs.getCoordinateDimension()];
        Arrays.fill(psc, Double.NaN);
        PositionSequenceBuilder<P> builder = PositionSequenceBuilders.fixedSized(cs.size(), crs);
        for (int i = 0; i < cs.size(); i++) {
            psc[0] = cs.getX(i);
            psc[1] = cs.getY(i);
            if (hasVerticalAxis(crs)) {
                psc[2] = cs.getZ(i);
            }

            // transfer measure values to position
            if (hasMeasureAxis(crs)) {
                final int idxM = hasVerticalAxis(crs) ? 3 : 2;
                final double mOrdinate = cs.getM(i);
                psc[idxM] = mOrdinate;
            }

            builder.add(psc);
        }
        return builder.toPositionSequence();
    }

    private CoordinateReferenceSystem<?> determineCRS(Coordinate[] coordinates) {
        if (coordinates.length == 0) return PROJECTED_2D_METER;
        boolean hasZ = false, hasM = false;
        for (Coordinate coordinate : coordinates) {
            hasM |= coordinate instanceof CoordinateXYM || coordinate instanceof CoordinateXYZM;
            hasZ |= coordinate instanceof CoordinateXYZM || !Double.isNaN(coordinate.getZ());
            if (hasM && hasZ) break;
        }

        if (hasM && hasZ) {
            return PROJECTED_3DM_METER;
        } else if (hasM) {
            return PROJECTED_2DM_METER;
        } else if (hasZ) {
            return PROJECTED_3D_METER;
        } else {
            return PROJECTED_2D_METER;
        }
    }

    private <P extends Position> CoordinateSequence fromCoordinateArray(Coordinate[] coordinates,
                                                                        CoordinateReferenceSystem<P> crs) {
        PositionSequenceBuilder<P> builder =
                PositionSequenceBuilders.fixedSized(coordinates.length, crs);

        double[] ordinates = new double[crs.getCoordinateDimension()];
        for (Coordinate co : coordinates) {
            copy(co, ordinates, crs);
            builder.add(ordinates);
        }
        return new PositionSequenceCoordinateSequence(builder.toPositionSequence());
    }

    private <P extends Position> void copy(Coordinate co, double[] ordinates, CoordinateReferenceSystem<P> crs) {
        ordinates[0] = co.getX();
        ordinates[1] = co.getY();
        boolean hasVerticalAxis = hasVerticalAxis(crs);
        if (hasVerticalAxis) {
            ordinates[2] = co.getZ();
        }
        if (hasMeasureAxis(crs)) {
            int idxM = hasVerticalAxis ? 3 : 2;
            ordinates[idxM] = co.getM();
        }
    }

}
