package org.geolatte.geom.crs.trans;

import org.geolatte.geom.G2D;
import org.geolatte.geom.G3D;
import org.geolatte.geom.Position;
import org.geolatte.geom.crs.*;
import org.geolatte.geom.crs.trans.projections.Projections;

import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;

/**
 * Factory for common ConcatenatedOperations
 * Created by Karel Maesen, Geovise BVBA on 02/04/2018.
 */
public class CoordinateOperations {

    /**
     * Returns the Position Vector transformation for the geographic 2D domain.
     * <p>
     * It first transforms from the source CRS to WGS84, and then from WGS84 to the target CRS.
     * <p>
     * This transformation uses EPSG method 9606
     *
     * @return a Transformation conforming to EPSG method 9606
     */
    static public CoordinateOperation positionVectorTransformation2D(GeographicCoordinateReferenceSystem<G2D> source, GeographicCoordinateReferenceSystem<G2D> target) {
        var builder = new ConcatenatedOperation.Builder().forward(new GeographicUnits(source));
        if (!sameGeodeticFrame(source, target)) builder.forward(datumTransformationInDegrees(source, target));
        return builder.reverse(new GeographicUnits(target)).build();
    }

    private static CoordinateOperation datumTransformationInDegrees(GeographicCoordinateReferenceSystem<G2D> source,
                                                                    GeographicCoordinateReferenceSystem<G2D> target) {
        CoordinateOperation datumTransformation = positionVectorTransformation(source.getDatum(), target.getDatum());
        return new ConcatenatedOperation.Builder()
                .reverse(new Geographic3DTo2DConversion())
                .forward(new GeographicToGeocentricConversion(source))
                .forward(datumTransformation)
                .reverse(new GeographicToGeocentricConversion(target))
                .forward(new Geographic3DTo2DConversion())
                .build();
    }

    /**
     * Returns the Position Vector transformation for the geographic 3D domain.
     * <p>
     * It first transforms from the source CRS to WGS84, and then from WGS84 to the target CRS.
     * <p>
     * This transformation uses EPSG method 1037
     *
     * @return a Transformation conforming to EPSG method 1037
     */
    static public CoordinateOperation positionVectorTransformation3D(GeographicCoordinateReferenceSystem<G3D> source, GeographicCoordinateReferenceSystem<G3D> target) {
        CoordinateOperation datumTransformation = positionVectorTransformation(source.getDatum(), target.getDatum());
        return new ConcatenatedOperation.Builder()
                .forward(new GeographicUnits(source, 3))
                .forward(new GeographicToGeocentricConversion(source))
                .forward(datumTransformation)
                .reverse(new GeographicToGeocentricConversion(target))
                .reverse(new GeographicUnits(target, 3))
                .build();
    }

    static public CoordinateOperation positionVectorTransformation(Datum source, Datum target) {
        if (source == target) {
            return new IdentityOp(3);
        } else if (WGS84.getDatum().equals(source)) {
            if(target.getToWGS84().length == 0) throw new IllegalArgumentException("Source and target datums must have a ToWGS84 parameters ");
            return PositionVectorTransformation.fromTOWGS84(target.getToWGS84()).reversed();
        } else if (WGS84.getDatum().equals(target)) {
            if(source.getToWGS84().length == 0) throw new IllegalArgumentException("Source and target datums must have a ToWGS84 parameters ");
            return PositionVectorTransformation.fromTOWGS84(source.getToWGS84());
        } else {
            if(source.getToWGS84().length == 0 || target.getToWGS84().length == 0)
                throw new IllegalArgumentException("Source and target datums must have a ToWGS84 parameters ");
                return PositionVectorTransformation.fromTOWGS84(source.getToWGS84())
                        .appendReverse(PositionVectorTransformation.fromTOWGS84(target.getToWGS84()));
        }
    }

    /**
     * Creates a transformation from source to target CRS's
     *
     * @param sourceId the source CRS
     * @param targetId the target CRS
     * @return a CoordinateOperation whose forward operation transforms source to target
     * @throws UnsupportedTransformException when no transform could be determined, e.g. because the source or
     * target system uses a projection that is not supported
     */
    static public CoordinateOperation transform(CrsId sourceId, CrsId targetId) {
        CoordinateReferenceSystem<?> source = CrsRegistry.getCoordinateReferenceSystem(sourceId, null);
        CoordinateReferenceSystem<?> target = CrsRegistry.getCoordinateReferenceSystem(targetId, null);
        if (source == null) throw new UnsupportedCoordinateReferenceSystem(sourceId);
        if (target == null) throw new UnsupportedCoordinateReferenceSystem(targetId);
        return transform(source, target);
    }

    /**
     * Creates a transformation from source to target CRS's
     *
     * @param source the source CRS
     * @param target the target CRS
     * @return a CoordinateOperation whose forward operation transforms source to target
     * @throws UnsupportedTransformException when no transform could be determined, e.g. because the source or
     * target system uses a projection that is not supported
     */
    static public <P extends Position, Q extends Position> CoordinateOperation transform(CoordinateReferenceSystem<P> source, CoordinateReferenceSystem<Q> target) {
        if (source == null || target == null) {
            throw new IllegalArgumentException("No null parameters accepted");
        }

        // Identical horizontal systems need neither a projection nor a datum transformation.
        if ((source instanceof ProjectedCoordinateReferenceSystem || source instanceof GeographicCoordinateReferenceSystem)
                && source.equals(target)) {
            return identity(source.getCoordinateDimension());
        }
        ConcatenatedOperation.Builder builder = new ConcatenatedOperation.Builder();
        GeographicCoordinateReferenceSystem sourceGeodetic;

        if (source instanceof ProjectedCoordinateReferenceSystem) {
            ProjectedCoordinateReferenceSystem projectedSource = (ProjectedCoordinateReferenceSystem)source;
            builder.reverse( Projections.buildFrom(projectedSource) ); // "unproject" to datum
            sourceGeodetic = projectedSource.getGeographicCoordinateSystem();
        } else if (source instanceof GeographicCoordinateReferenceSystem) {
            sourceGeodetic = ((GeographicCoordinateReferenceSystem)source);
            builder.forward(new GeographicUnits(sourceGeodetic));
        } else {
            throw new UnsupportedTransformException(source.getCrsId(), target.getCrsId());
        }

        GeographicCoordinateReferenceSystem targetGeodetic;
        if (target instanceof GeographicCoordinateReferenceSystem) {
            targetGeodetic = ((GeographicCoordinateReferenceSystem) target);
            if (!sameGeodeticFrame(sourceGeodetic, targetGeodetic)) {
                builder.forward(datumTransformationInDegrees(sourceGeodetic, targetGeodetic));
            }
            builder.reverse(new GeographicUnits(targetGeodetic));
        } else if (target instanceof ProjectedCoordinateReferenceSystem) {
            ProjectedCoordinateReferenceSystem projectedTarget = (ProjectedCoordinateReferenceSystem)target;
            targetGeodetic = projectedTarget.getGeographicCoordinateSystem();
            CoordinateOperation forwardOp = Projections.buildFrom(projectedTarget);// "project" from datum
            if (!sameGeodeticFrame(sourceGeodetic, targetGeodetic)) {
                builder.forward(datumTransformationInDegrees(sourceGeodetic, targetGeodetic));
            }
            builder.forward(forwardOp);
        } else {
            throw new UnsupportedTransformException(source.getCrsId(), target.getCrsId());
        }
        return builder.build();
    }



    private static boolean sameGeodeticFrame(GeographicCoordinateReferenceSystem<?> source,
                                             GeographicCoordinateReferenceSystem<?> target) {
        return source.equals(target) || (source.getDatum() != null && source.getDatum().equals(target.getDatum())
                && java.util.Objects.equals(source.getPrimeMeridian(), target.getPrimeMeridian()));
    }

    /** The projection and datum operations in the concatenation take geographic inputs in degrees. */
    private static final class GeographicUnits implements CoordinateOperation {
        private final double lonScale;
        private final double latScale;

        private final int dimension;

        GeographicUnits(GeographicCoordinateReferenceSystem<?> crs) {
            this(crs, 2);
        }

        GeographicUnits(GeographicCoordinateReferenceSystem<?> crs, int dimension) {
            this.dimension = dimension;
            int lonAxis = crs.getAxis(0).getNormalOrder() == 0 ? 0 : 1;
            lonScale = 180 / ((AngularUnit) crs.getAxis(lonAxis).getUnit()).getHalfTurn();
            latScale = 180 / ((AngularUnit) crs.getAxis(1 - lonAxis).getUnit()).getHalfTurn();
        }

        @Override
        public boolean isReversible() { return true; }

        @Override
        public int inCoordinateDimension() { return dimension; }

        @Override
        public int outCoordinateDimension() { return dimension; }

        @Override
        public void forward(double[] in, double[] out) {
            out[0] = in[0] * lonScale;
            out[1] = in[1] * latScale;
            if (dimension == 3) out[2] = in[2];
        }

        @Override
        public void reverse(double[] in, double[] out) {
            out[0] = in[0] / lonScale;
            out[1] = in[1] / latScale;
            if (dimension == 3) out[2] = in[2];
        }
    }

    static public CoordinateOperation identity(int dim){
        return new IdentityOp(dim);
    }

    private static class IdentityOp implements CoordinateOperation{
        final private int dimension;
        IdentityOp(int dimension){
            this.dimension = dimension;
        }

        @Override
        public boolean isReversible() {
            return true;
        }

        @Override
        public int inCoordinateDimension() {
            return dimension;
        }

        @Override
        public int outCoordinateDimension() {
            return dimension;
        }

        @Override
        public void forward(double[] inCoordinate, double[] outCoordinate) {
            System.arraycopy(inCoordinate, 0, outCoordinate, 0, dimension);
        }

        @Override
        public void reverse(double[] inCoordinate, double[] outCoordinate) {
            forward(inCoordinate, outCoordinate);
        }
    };
}
