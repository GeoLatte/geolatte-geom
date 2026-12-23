package org.geolatte.geom.crs;

/** Common coordinate system axes in degrees or metres. */
public final class CoordinateSystemAxes {

    /** Eastward longitude in degrees. */
    public static final GeodeticLongitudeCSAxis LONGITUDE = new GeodeticLongitudeCSAxis("Longitude", Units.DEGREE);
    /** Northward latitude in degrees. */
    public static final GeodeticLatitudeCSAxis LATITUDE = new GeodeticLatitudeCSAxis("Latitude", Units.DEGREE);
    /** Eastward Cartesian X in metres. */
    public static final StraightLineAxis X = new StraightLineAxis("X", CoordinateSystemAxisDirection.EAST, Units.METER);
    /** Northward Cartesian Y in metres. */
    public static final StraightLineAxis Y = new StraightLineAxis("Y", CoordinateSystemAxisDirection.NORTH, Units.METER);
    /** Upward Cartesian Z in metres. */
    public static final StraightLineAxis Z = new StraightLineAxis("Z", CoordinateSystemAxisDirection.UP, Units.METER);

    private CoordinateSystemAxes() {
    }
}
