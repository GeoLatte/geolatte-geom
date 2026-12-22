package org.geolatte.geom.codec.testcases;

import org.geolatte.geom.*;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.geolatte.geom.crs.LinearUnit;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.geolatte.geom.crs.CoordinateReferenceSystems.*;

/**
 * Base class for specifying Wkt/Wkb test cases
 */
public abstract class WktWkbCodecTestBase {

    public static final CoordinateReferenceSystem<C2D> crs = CoordinateReferenceSystems.PROJECTED_2D_METER;
    public static final CoordinateReferenceSystem<C3D> crsZ = addVerticalSystem(crs, C3D.class, LinearUnit.METER);
    public static final CoordinateReferenceSystem<C2DM> crsM = addLinearSystem(crs, C2DM.class, LinearUnit.METER);
    public static final CoordinateReferenceSystem<C3DM> crsZM = addLinearSystem(crsZ, C3DM.class, LinearUnit.METER);

    private final Map<Integer, CodecTestInput> testCases = new HashMap<>();

    public void addCase(Integer key, String wkt, String wkb, Geometry<?> geom) {
        addCase(key, wkt, wkb, geom, true);
    }

    public void addCase(Integer key, String wkt, String wkb, Geometry<?> geom, boolean testEncoding) {
        testCases.put(key, new CodecTestInput(wkt, wkb, ByteBuffer.from(wkb), geom, testEncoding));
    }

    /**
     * Returns the WKT for the test case
     */
    public String getWKT(Integer testCase) {
        return this.testCases.get(testCase).wkt();
    }

    /**
     * Return the {@code Geometry} expected when parsing Wkt/Wkb
     */
    public Geometry<?> getExpected(Integer testCase) {
        return this.testCases.get(testCase).expected();
    }

    /**
     * Return the WKB for the test case
     */
    public ByteBuffer getWKB(Integer testCase) {
        return this.testCases.get(testCase).wkb();
    }

    /**
     * Returns the WKB as a hex-string for the test case
     */
    public String getWKBHexString(Integer testCase) {
        return this.testCases.get(testCase).wkbHex();
    }

    /** Returns whether the encoder is expected to reproduce this fixture's WKT exactly. */
    public boolean isWktEncodingCase(Integer testCase) {
        return this.testCases.get(testCase).testEncoding();
    }

    public Set<Integer> getCases() {
        return this.testCases.keySet();
    }

    /** Returns the IDs of cases whose WKT is also the expected encoder output. */
    public List<Integer> getWktEncodingCases() {
        return getCases().stream().filter(this::isWktEncodingCase).toList();
    }

    private record CodecTestInput(String wkt, String wkbHex, ByteBuffer wkb, Geometry<?> expected, boolean testEncoding) {}

}
