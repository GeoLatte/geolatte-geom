package org.geolatte.geom.benchmark;

import org.geolatte.geom.Geometry;
import org.geolatte.geom.jts.JTS;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.impl.CoordinateArraySequence;
import org.locationtech.jts.io.ByteOrderValues;
import org.locationtech.jts.io.ParseException;
import org.locationtech.jts.io.WKBReader;
import org.locationtech.jts.io.WKBWriter;

/**
 * The shapes as JTS builds them itself.
 *
 * <p>{@link JTS#to} gives JTS geometries backed by GeoLatte's own coordinate sequence class, and JTS then also builds
 * its results with that class. Timing JTS on those would time a mix of both libraries. Here the geometry goes through
 * WKB, so JTS reads it into its default storage, as a JTS user would have it.
 */
public final class JtsShapes {

    private JtsShapes() {
    }

    public static org.locationtech.jts.geom.Geometry of(Geometry<?> geometry) {
        byte[] wkb = new WKBWriter(2, ByteOrderValues.LITTLE_ENDIAN).write(JTS.to(geometry));
        org.locationtech.jts.geom.Geometry result;
        try {
            result = new WKBReader(new GeometryFactory()).read(wkb);
        } catch (ParseException e) {
            throw new IllegalStateException(e);
        }
        if (!(result.getFactory().getCoordinateSequenceFactory().create(0, 2) instanceof CoordinateArraySequence)) {
            throw new IllegalStateException("JTS does not use its default coordinate storage");
        }
        return result;
    }
}
