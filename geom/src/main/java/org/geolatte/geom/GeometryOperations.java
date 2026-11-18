package org.geolatte.geom;

/**
 * Factory methods for Geometry Operations instances.
 */
public class GeometryOperations {

    /**
     * Create an instance of {@code ProjectedGeometryOperations}
     *
     * @return
     */
    public static ProjectedGeometryOperations projectedGeometryOperations() {
        return ProjectedGeometryOperations.Default;
    }

    /**
     * Create an instance of {@code MeasureGeometryOperations}
     *
     * @return
     */
    public static MeasureGeometryOperations measureGeometryOperations() {
        return MeasureGeometryOperations.Default;
    }

    /**
     * Returns the default instance of {@code GeographicGeometryOperations}, for geometries with a geographic
     * (longitude/latitude) coordinate reference system.
     *
     * @return the default {@code GeographicGeometryOperations}
     */
    public static GeographicGeometryOperations geographicGeometryOperations() {
        return GeographicGeometryOperations.Default;
    }

}
