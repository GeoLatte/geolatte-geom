package org.geolatte.geom.codec;

import org.geolatte.geom.GeometryType;
import org.geolatte.geom.ByteBuffer;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.Position;

class MySqlWkbDialect extends Sfa110WkbDialect {
    final public static WkbDialect INSTANCE = new MySqlWkbDialect();

    @Override
    protected <P extends Position> int extraHeaderSize(Geometry<P> geom) {
        return 4;
    }

    @Override
    protected <P extends Position> int sizeEmptyGeometry(Geometry<P> geometry) {
        return ByteBuffer.UINT_SIZE;
    }

    @Override
    boolean emptyPointAsNaN() {
        return false;
    }

    @Override
    protected <P extends Position> Long geometryTypeCode(Geometry<P> geometry) {
        if (geometry.isEmpty() && geometry.getGeometryType() == GeometryType.POINT) {
            return (long) WKB_GEOMETRYCOLLECTION;
        }
        return super.geometryTypeCode(geometry);
    }
}
