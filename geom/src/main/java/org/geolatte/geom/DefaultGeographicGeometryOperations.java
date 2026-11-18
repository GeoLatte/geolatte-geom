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
 * Copyright (C) 2010 - 2026 and Ownership of code is shared by:
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom;

/**
 * The default implementation of {@code GeographicGeometryOperations}.
 *
 * <p>Edges are great elliptic arcs ({@link GeographicGeometryOperations.EdgeModel#GREAT_ELLIPTIC}), and topological
 * decisions are exact ({@link GeographicGeometryOperations.Precision#EXACT}). The measures and
 * {@code densifyGeodesic} are the default methods of the interface, computed with the vendored GeographicLib.</p>
 */
public class DefaultGeographicGeometryOperations implements GeographicGeometryOperations {

    @Override
    public EdgeModel getEdgeModel() {
        return EdgeModel.GREAT_ELLIPTIC;
    }

    @Override
    public Precision getPrecision() {
        return Precision.EXACT;
    }
}
