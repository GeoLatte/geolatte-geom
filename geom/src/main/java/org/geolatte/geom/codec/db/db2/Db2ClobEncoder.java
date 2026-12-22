package org.geolatte.geom.codec.db.db2;

import org.geolatte.geom.AbstractGeometryCollection;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.Position;
import org.geolatte.geom.codec.Wkt;
import org.geolatte.geom.codec.db.Encoder;

/**
 * Encodes geometries as WKT for David Adler's Db2 EWKT transform group used by Hibernate Spatial.
 *
 * @author Karel Maesen, Geovise BVBA
 */
public class Db2ClobEncoder implements Encoder<String> {

    /** Creates an encoder that writes the geometry's SRID in the Db2 EWKT prefix. */
    public Db2ClobEncoder() {
    }

    @Override
    public <P extends Position, G extends Geometry<P>> String encode(G geom) {
        return Wkt.newEncoder(Wkt.Dialect.DB2_WKT).encode(geom);
    }

    /** Returns whether the geometry and its members have types supported by the Db2 WKT writer. */
    @Override
    public <P extends Position> boolean accepts(Geometry<P> geom) {
        if (geom == null) return false;
        return switch (geom.getGeometryType()) {
            case POINT, LINESTRING, LINEARRING, POLYGON -> true;
            case MULTIPOINT, MULTILINESTRING, MULTIPOLYGON, GEOMETRYCOLLECTION ->
                    geom instanceof AbstractGeometryCollection<?, ?> collection && acceptsMembers(collection);
            case CURVE, SURFACE -> false;
        };
    }

    private boolean acceptsMembers(AbstractGeometryCollection<?, ?> collection) {
        for (Geometry<?> member : collection) {
            if (!accepts(member)) return false;
        }
        return true;
    }
}
