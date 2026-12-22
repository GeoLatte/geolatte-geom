package org.geolatte.geom.codec.support;

import org.geolatte.geom.*;
import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Created by Karel Maesen, Geovise BVBA on 09/09/17.
 */
public class PointHolder extends Holder {

    final private List<Double> coordinates;

    public PointHolder() {
        this.coordinates = new ArrayList<>(4);
    }

    public PointHolder(double[] co) {
        coordinates = new ArrayList<>(co.length);
        for (double ordinate : co) coordinates.add(ordinate);
    }

    public void push(double co) {
        this.coordinates.add(co);
    }

    @Override
    public boolean isEmpty() {
        return this.coordinates.size() == 0;
    }

    public double[] getCoordinates() {
        return coordinates.stream().mapToDouble(x -> x).toArray();
    }

    @Override
    public int getCoordinateDimension() {
        return this.coordinates.size();
    }

    public <P extends Position> P toPosition(CoordinateReferenceSystem<P> crs) {
        if (isEmpty()) return Positions.mkPosition(crs);
        if (coordinates.size() < 2) throw new DecodeException("A position requires both X and Y");
        double[] tuple = getCoordinates();
        if (tuple.length != crs.getCoordinateDimension()) tuple = Arrays.copyOf(tuple, crs.getCoordinateDimension());
        return Positions.mkPosition(crs, tuple);
    }

    public <P extends Position> Point<P> toGeometry(CoordinateReferenceSystem<P> crs, GeometryType geomType) {
        if (isEmpty()) return Geometries.mkEmptyPoint(crs);
        return Geometries.mkPoint(toPosition(crs), crs);
    }

}
