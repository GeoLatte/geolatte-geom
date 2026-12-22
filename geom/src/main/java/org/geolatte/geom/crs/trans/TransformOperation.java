package org.geolatte.geom.crs.trans;

import org.geolatte.geom.Position;
import org.geolatte.geom.Positions;
import org.geolatte.geom.crs.CoordinateReferenceSystem;

/**
 * Created by Karel Maesen, Geovise BVBA on 2019-03-27.
 */
public interface TransformOperation<P extends Position, Q extends Position> {

    CoordinateReferenceSystem<P> getSource();
    CoordinateReferenceSystem<Q> getTarget();

    CoordinateOperation getOperation();

    default Q forward(P pos) {
        if (!pos.isEmpty() && !Positions.getFactoryFor(pos).equals(Positions.getFactoryFor(getSource()))) {
            throw new IllegalArgumentException("Position is incompatible with the transform's source CRS");
        }
        double[] out = new double[getTarget().getCoordinateDimension()];
        getOperation().forward(pos.toArray(null), out);
        return Positions.mkPosition(getTarget(), out);
    }

    default P reverse(Q pos) {
        if (!pos.isEmpty() && !Positions.getFactoryFor(pos).equals(Positions.getFactoryFor(getTarget()))) {
            throw new IllegalArgumentException("Position is incompatible with the transform's target CRS");
        }
        double[] out = new double[getSource().getCoordinateDimension()];
        getOperation().reverse(pos.toArray(null), out);
        return Positions.mkPosition(getSource(), out);
    }


    TransformOperation<Q,P> reversed();

}
