package org.geolatte.geom.crs;

/** Predefined angular and linear units of measurement. */
public final class Units {

    /** Degree as defined by the bundled WGS84 coordinate reference system. */
    public static final AngularUnit DEGREE = new AngularUnit(new CrsId("EPSG", 9122), "degree", 0.0174532925199433);
    /** Fundamental unit of angular measurement. */
    public static final AngularUnit RADIAN = new AngularUnit(new CrsId("EPSG", 9101), "radian", 1);
    /** Fundamental unit of linear measurement. */
    public static final LinearUnit METER = new LinearUnit(new CrsId("EPSG", 9001), "metre", 1);

    /** Placeholder for an unspecified linear unit. */
    public static final LinearUnit UNKNOWN_LINEAR = new LinearUnit(CrsId.UNDEFINED, "unknown", 1);
    /** Placeholder for an unspecified angular unit. */
    public static final AngularUnit UNKNOWN_ANGULAR = new AngularUnit(CrsId.UNDEFINED, "unknown", 1);

    private Units() {
    }
}
