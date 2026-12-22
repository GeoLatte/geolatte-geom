package org.geolatte.geom.codec.db.db2;

import org.geolatte.geom.Geometry;
import org.geolatte.geom.codec.Wkt;
import org.geolatte.geom.codec.WktDecoder;
import org.geolatte.geom.codec.db.Decoder;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.sql.Clob;
import java.sql.SQLException;

/**
 * Decodes WKT from David Adler's Db2 EWKT transform group used by Hibernate Spatial.
 *
 * @author Adtech Geospatial
 */
public class Db2ClobDecoder implements Decoder<Clob> {

    private static final String SRID_PREFIX = "SRID=";
    private final Integer srid;

    /**
     * Creates a decoder with a fallback spatial reference ID.
     *
     * @param srid the EPSG code to use when the CLOB has no SRID prefix
     */
    public Db2ClobDecoder(Integer srid) {
        this.srid = srid;
    }

    @Override
    public Geometry<?> decode(Clob clob) {
        String wkt = clobToString(clob).stripLeading();
        WktDecoder decoder = Wkt.newDecoder(Wkt.Dialect.DB2_WKT);
        if (!wkt.regionMatches(true, 0, SRID_PREFIX, 0, SRID_PREFIX.length())) {
            wkt = SRID_PREFIX + srid + ";" + wkt;
        }
        return decoder.decode(wkt);
    }

    @Override
    public boolean accepts(Clob clob) {
        return true;
    }

    private static String clobToString(Clob clob) {
        try (Reader reader = new InputStreamReader(clob.getAsciiStream(), StandardCharsets.US_ASCII)) {
            StringWriter text = new StringWriter();
            reader.transferTo(text);
            return text.toString();
        } catch (IOException | SQLException ex) {
            throw new RuntimeException("Failed to read the Db2 WKT CLOB", ex);
        }
    }
}
