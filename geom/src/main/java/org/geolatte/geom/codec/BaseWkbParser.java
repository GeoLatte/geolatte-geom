package org.geolatte.geom.codec;

import org.geolatte.geom.*;
import org.geolatte.geom.codec.support.*;
import org.geolatte.geom.crs.CoordinateReferenceSystem;

import static org.geolatte.geom.crs.CoordinateReferenceSystems.PROJECTED_2D_METER;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.adjustTo;

class BaseWkbParser<P extends Position> {

    final protected ByteBuffer buffer;
    final protected WkbDialect dialect;

    protected boolean hasZ = false;
    protected boolean hasM = false;
    protected GeometryType gtype;
    protected CoordinateReferenceSystem<P> outputCRS;
    protected CoordinateReferenceSystem<?> embeddedCRS;

    @SuppressWarnings("unchecked")
    BaseWkbParser(WkbDialect dialect, ByteBuffer buffer, CoordinateReferenceSystem<P> crs) {
        this.buffer = buffer;
        this.buffer.rewind();
        this.dialect = dialect;
        this.outputCRS = crs;
    }

    Geometry<P> parse() throws WkbDecodeException {
        GeometryBuilder builder = parseGeometry();
        CoordinateReferenceSystem<P> crs = resolveCrs();
        try {
            return builder.createGeometry(crs);
        } catch (DecodeException de) {
            throw new WkbDecodeException(de);
        }
    }

    @SuppressWarnings("unchecked")
    protected CoordinateReferenceSystem<P> resolveCrs() {
        if(outputCRS != null) {
            isCrsCompatible(outputCRS);
            return outputCRS;
        } else {
            CoordinateReferenceSystem<?> crs = embeddedCRS != null ? embeddedCRS : PROJECTED_2D_METER;
            return (CoordinateReferenceSystem<P>)adjustTo(crs, hasZ, hasM);
        }
    }

    protected GeometryBuilder parseGeometry() {
        parseByteOrder();
        GeometryBuilder builder = parseWkbType();
        switch (gtype) {
            case POINT:
                matchPoint(builder);
                break;
            case LINESTRING:
                matchLineString(builder);
                break;
            case POLYGON:
                matchPolygon(builder);
                break;
            case MULTIPOINT:
            case MULTILINESTRING:
            case MULTIPOLYGON:
            case GEOMETRYCOLLECTION:
                matchGeometryCollection((CollectionGeometryBuilder) builder);
                break;
            default:
                throw new WkbDecodeException("Can't decode a WKB of type " + gtype);
        }
        return builder;
    }


    protected void parseByteOrder() {
        byte bo = buffer.get();
        ByteOrder byteOrder = ByteOrder.valueOf(bo);
        buffer.setByteOrder(byteOrder);
    }

    protected GeometryBuilder parseWkbType() {
        long tpe = buffer.getUInt();
        gtype = dialect.parseType(tpe);
        hasZ = dialect.hasZ(tpe);
        hasM = dialect.hasM(tpe);
        return GeometryBuilder.create(gtype);
    }

    protected void matchPoint(GeometryBuilder builder) {
        double[] tuple = readPosition();
        if (dialect.emptyPointAsNaN() && Double.isNaN(tuple[0])
                && java.util.Arrays.stream(tuple).allMatch(Double::isNaN)) {
            return; // A builder without positions creates the typed empty point.
        }
        builder.setPositions(new PointHolder(tuple));
    }

    private double[] readPosition() {
        int dimension = 2 + (hasZ ? 1 : 0) + (hasM ? 1 : 0);
        double[] tuple = new double[dimension];
        for (int i = 0; i < dimension; i++) tuple[i] = buffer.getDouble();
        return tuple;
    }

    protected void matchLineString(GeometryBuilder builder) {
        LinearPositionsHolder lh = readLinestring();
        builder.setPositions(lh);
    }

    protected LinearPositionsHolder readLinestring() {
        LinearPositionsHolder lh = new LinearPositionsHolder();
        long numPositions = buffer.getUInt();
        for (long i = 0; i < numPositions; i++) {
            lh.push(new PointHolder(readPosition()));
        }
        return lh;
    }

    protected void matchPolygon(GeometryBuilder builder) {
        LinearPositionsListHolder llh = readPolygon();
        builder.setPositions(llh);
    }

    private LinearPositionsListHolder readPolygon() {
        LinearPositionsListHolder llh = new LinearPositionsListHolder();
        long numRings = buffer.getUInt();
        for (long i = 0; i < numRings; i++) {
            llh.push(readLinestring());
        }
        return llh;
    }

    //Is the CRS coordinate dimension compatible with the WKB
    protected void isCrsCompatible(CoordinateReferenceSystem<?> crs) {
        if ((hasM && !(crs.hasM())) ||
                (hasZ && !crs.hasZ())) {
            throw new WkbDecodeException("WKB inconsistent with specified Coordinate Reference System");
        }
    }

    /**
     * Reads the members of a (homogeneous) collection as full geometries, each with its own
     * byte order and type header, so that empty members are preserved.
     */
    private void matchGeometryCollection(CollectionGeometryBuilder builder) {
        long numg = buffer.getUInt();
        for (long i = 0; i < numg; i++) {
            builder.push(parseGeometry());
        }
    }
}
