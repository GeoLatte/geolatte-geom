package org.geolatte.geom;

import org.geolatte.geom.crs.*;
import org.geolatte.geom.crs.trans.CoordinateOperations;
import org.geolatte.geom.crs.trans.TransformOperations;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Proxy;
import java.util.Base64;
import java.util.List;

import static org.geolatte.geom.builder.DSL.*;
import static org.junit.Assert.*;

public class CoordinateDomainTest {
    private static final AngularUnit GRAD = new AngularUnit(CrsId.valueOf(9105), "grad", Math.PI / 200);

    private static Geographic2DCoordinateReferenceSystem geographic(AngularUnit longitude, AngularUnit latitude) {
        return new Geographic2DCoordinateReferenceSystem(CrsId.UNDEFINED, "test",
                new EllipsoidalCoordinateSystem2D(new GeodeticLatitudeCSAxis("latitude", latitude),
                        new GeodeticLongitudeCSAxis("longitude", longitude)));
    }

    @Test
    public void equalAngularScalesDoNotEraseUnitIdentity() throws Exception {
        var degree = Units.DEGREE;
        var alternate = new AngularUnit(CrsId.valueOf(99999), "survey degree", degree.getConversionFactor());
        var ordinary = point(geographic(degree, degree), new G2D(0, 0));
        for (var crs : List.of(geographic(alternate, degree), geographic(degree, alternate))) {
            var sequence = PositionSequenceBuilders.fixedSized(1, crs).add(0, 0).toPositionSequence();
            assertNotEquals(ordinary.getPosition(), sequence.first());
            assertNotEquals(ordinary.getPositions(), sequence);
            assertThrows(IllegalArgumentException.class, () -> ordinary.getEnvelope().contains(sequence.first()));
            var bytes = new ByteArrayOutputStream();
            try (var out = new ObjectOutputStream(bytes)) {
                out.writeObject(sequence);
            }
            try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                assertEquals(sequence, in.readObject());
            }
        }
        var alias = new AngularUnit(alternate.getCrsId(), "survey alias", alternate.getConversionFactor());
        var first = PositionSequenceBuilders.fixedSized(1, geographic(alternate, degree)).add(1, 2).toPositionSequence();
        var same = PositionSequenceBuilders.fixedSized(1, geographic(alias, degree)).add(1, 2).toPositionSequence();
        assertEquals(first.first(), same.first());
        assertEquals(first.first().hashCode(), same.first().hashCode());
        assertEquals(first, same);
        assertEquals(first.hashCode(), same.hashCode());
    }

    @Test
    public void repeatedConstructionSharesTheFactoryAndDomainOfItsCrs() {
        var feet = new LinearUnit(CrsId.valueOf(9002), "foot", 0.3048);
        var crs = CoordinateReferenceSystems.mkProjected(feet);
        var first = Positions.mkPosition(crs, 1, 2);
        var second = Positions.mkPosition(crs, 3, 4);
        var sequence = PositionSequenceBuilders.fixedSized(1, crs).add(5, 6).toPositionSequence();
        assertSame(Positions.getFactoryFor(crs), sequence.getPositionFactory());
        assertSame(first.domain, second.domain);
        assertSame(first.domain, sequence.first().domain);
        assertSame(first.domain, CoordinateDomain.of(crs));
        assertNotEquals(new C2D(1, 2), first);
    }

    @Test
    public void equalityRetainsVerticalAndMeasureUnitsIndependently() {
        var foot = new LinearUnit(CrsId.valueOf(9002), "foot", 0.3048);
        var base = CoordinateReferenceSystems.WGS84;
        var zFeet = CoordinateReferenceSystems.mkCoordinateReferenceSystem(base, foot, Units.METER, G3DM.class);
        var mFeet = CoordinateReferenceSystems.mkCoordinateReferenceSystem(base, Units.METER, foot, G3DM.class);
        var defaults = new G3DM(1, 2, 3, 4);
        var a = point(zFeet, Positions.mkPosition(zFeet, 1, 2, 3, 4));
        var b = point(mFeet, Positions.mkPosition(mFeet, 1, 2, 3, 4));
        assertNotEquals(defaults, a.getPosition());
        assertNotEquals(defaults, b.getPosition());
        assertNotEquals(a.getPosition(), b.getPosition());
        assertNotEquals(a.getPositions(), b.getPositions());
        assertThrows(IllegalArgumentException.class, () -> point(zFeet, b.getPosition()));
        var copy = Positions.copy(b.getPositions(), G3DM.class);
        assertEquals(b.getPositions(), copy);
        assertEquals(b.getPositions().hashCode(), copy.hashCode());
        assertEquals(b.getPosition().hashCode(), copy.first().hashCode());
        var measured = CoordinateReferenceSystems.addLinearSystem(base, G2DM.class, foot);
        assertEquals(Positions.mkPosition(measured, 1, 2, 4), Positions.copy(copy, G2DM.class).first());
        assertNotEquals(new G2DM(1, 2, 4), Positions.copy(copy, G2DM.class).first());
        assertEquals(new G3D(1, 2, 3), Positions.copy(copy, G3D.class).first());
        assertEquals(new G2D(1, 2), PositionSequenceBuilders.fixedSized(1, G2D.class)
                .add(a.getPosition()).toPositionSequence().first());
        assertEquals(Positions.mkPosition(zFeet), Positions.mkPosition(mFeet));
    }

    @Test
    public void cartesianUnitsDefaultToMetresAndFollowEachCrsAxis() {
        var foot = new LinearUnit(CrsId.valueOf(9002), "foot", 0.3048);
        var metres = CoordinateReferenceSystems.PROJECTED_2D_METER;
        var feet = CoordinateReferenceSystems.mkProjected(foot);
        var mixed = new ProjectedCoordinateReferenceSystem(CrsId.UNDEFINED, "X in feet, Y in metres",
                feet.getGeographicCoordinateSystem(), feet.getProjection(), feet.getParameters(),
                new CartesianCoordinateSystem2D(new StraightLineAxis("Y", CoordinateSystemAxisDirection.NORTH, Units.METER),
                        new StraightLineAxis("X", CoordinateSystemAxisDirection.EAST, foot)));
        var origin = new C2D(0, 0);
        assertEquals(origin, Positions.mkPosition(metres, 0, 0));
        var inFeet = Positions.mkPosition(feet, 0, 0);
        var inMixedUnits = Positions.mkPosition(mixed, 0, 0);
        assertNotEquals(origin, inFeet);
        assertNotEquals(origin, inMixedUnits);
        assertNotEquals(inFeet, inMixedUnits);
        var sequence = PositionSequenceBuilders.fixedSized(1, mixed).add(0, 0).toPositionSequence();
        assertEquals(inMixedUnits, sequence.first());
        assertEquals(inMixedUnits.hashCode(), sequence.first().hashCode());
        assertEquals(sequence, Positions.copy(sequence, C2D.class));
        assertNotEquals(sequence, point(feet, inFeet).getPositions());
        assertThrows(IllegalArgumentException.class, () -> point(mixed, origin));

        var measured = CoordinateReferenceSystems.addLinearSystem(mixed, C2DM.class, Units.METER);
        assertEquals(Positions.mkPosition(measured, 0, 0, 2),
                Positions.copy(sequence, C2DM.class, 2).first());
    }

    @Test
    public void equalityChecksEachAngularUnitEvenAtTheOrigin() {
        var degrees = CoordinateReferenceSystems.WGS84;
        var origin = new Point<>(g(0, 0), degrees);
        for (var crs : List.of(geographic(GRAD, Units.DEGREE), geographic(Units.DEGREE, Units.RADIAN))) {
            var other = point(crs, Positions.mkPosition(crs, 0, 0));
            assertNotEquals(origin.getPosition(), other.getPosition());
            assertNotEquals(origin.getPositions(), other.getPositions());
            assertFalse(GeometryEquality.withinTolerance(100).equals(origin, other));

            var empty = new Point<>(crs);
            var emptyDegrees = new Point<>(degrees);
            assertEquals(emptyDegrees.getPosition(), empty.getPosition());
            assertEquals(emptyDegrees.getPosition().hashCode(), empty.getPosition().hashCode());
            assertEquals(emptyDegrees.getPositions(), empty.getPositions());
            assertEquals(emptyDegrees.getPositions().hashCode(), empty.getPositions().hashCode());
            assertNotEquals(emptyDegrees, empty);
        }
    }

    @Test
    public void classOnlyEntryPointsUseDegrees() {
        assertEquals(-90, new G2D(270, 90).getLon(), 0);
        assertEquals(-180, g(-180, -90).getLon(), 0);
        assertEquals(180, gM(180, 0, Double.NaN).getLon(), 0);
        assertEquals(+0.0, Positions.mkPosition(G3D.class, 360, 0, 0).getLon(), 0);
        assertEquals(Double.doubleToLongBits(-0.0), Double.doubleToLongBits(g(-0.0, 0).getLon()));
        assertThrows(IllegalArgumentException.class, () -> g(0, Math.nextUp(90d), 1, 2));
        assertThrows(IllegalArgumentException.class, () -> g(0, Math.nextDown(-90d)));
        assertThrows(IllegalArgumentException.class, () -> new G2D(Math.nextUp(360d), 0));
        assertThrows(IllegalArgumentException.class, () -> new G2D(Math.nextDown(-180d), 0));
        assertEquals(-90, PositionSequenceBuilders.fixedSized(1, G2D.class).add(270, 0)
                .toPositionSequence().getCoordinate(0, 0), 0);
    }

    @Test
    public void finiteRequirementAppliesOnlyToHorizontalCoordinates() {
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new C2D(invalid, 0));
            assertThrows(IllegalArgumentException.class, () -> new C3DM(0, invalid, 0, 0));
            assertThrows(IllegalArgumentException.class, () -> new G3D(invalid, 0, 0));
            assertThrows(IllegalArgumentException.class, () -> new G2DM(0, invalid, 0));
        }
        assertEquals(Double.MAX_VALUE, new C2D(Double.MAX_VALUE, -500).getX(), 0);
        assertTrue(Double.isNaN(new G3DM(0, 0, Double.NaN, 0).getHeight()));
        assertTrue(Double.isNaN(new M(Double.NaN).getValue()));
        assertTrue(Double.isNaN(new V(Double.NaN).getValue()));
        assertTrue(new G2D().isEmpty());
    }

    @Test
    public void compoundCrsUsesHorizontalAxisUnitsInNormalizedAxisOrder() {
        var base = geographic(GRAD, Units.RADIAN);
        var crs = CoordinateReferenceSystems.addLinearSystem(base, G2DM.class, Units.METER);
        var p = Positions.mkPosition(crs, 300, Math.PI / 2, Double.NaN);
        assertArrayEquals(new double[]{-100, Math.PI / 2, Double.NaN}, p.toArray(null), 0);
        for (var builder : List.of(PositionSequenceBuilders.fixedSized(2, crs),
                PositionSequenceBuilders.variableSized(crs))) {
            assertThrows(IllegalArgumentException.class, () -> builder.add(0, Math.nextUp(Math.PI / 2), 0));
            assertThrows(IllegalArgumentException.class, () -> builder.add(Math.nextUp(400d), 0, 0));
            assertThrows(IllegalArgumentException.class, () -> builder.add(gM(1, 1, 0)));
            assertEquals(0, builder.getNumAdded());
            var sequence = builder.add(p).add(200, 0, 2).toPositionSequence();
            assertEquals(-100, sequence.getCoordinate(0, 0), 0);
            assertEquals(p, sequence.getPositionN(0));
            assertEquals(p, sequence.iterator().next());
            assertEquals(p, sequence.reverse().last());
            assertEquals(p, Positions.copy(sequence, G2DM.class).first());
            var nested = multipoint(crs, p, sequence.last()).getPositions();
            assertEquals(p, nested.first());
            assertEquals(200, nested.last().getLon(), 0);
            assertThrows(IllegalArgumentException.class,
                    () -> new LineString<>(sequence, CoordinateReferenceSystems.addLinearSystem(
                            CoordinateReferenceSystems.WGS84, G2DM.class, Units.METER)));
        }
        assertThrows(IllegalArgumentException.class, () -> point(base, g(1, 1)));
        assertThrows(IllegalArgumentException.class, () -> point(base, p));
    }

    @Test
    public void radianFactoryPreservesNativeBounds() {
        var crs = geographic(Units.RADIAN, Units.RADIAN);
        assertEquals(Math.PI, Positions.mkPosition(crs, Math.PI, 0).getLon(), 0);
        assertEquals(-Math.PI, Positions.mkPosition(crs, -Math.PI, 0).getLon(), 0);
        assertEquals(0, Positions.mkPosition(crs, 2 * Math.PI, Math.PI / 2).getLon(), 0);
        assertThrows(IllegalArgumentException.class, () -> Positions.mkPosition(crs, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> Positions.mkPosition(crs, Math.nextUp(2 * Math.PI), 0));
    }

    @Test
    public void gradAndRadianLimitsIncludeTheirEndpoints() {
        for (var unit : List.of(GRAD, Units.RADIAN)) {
            var crs = geographic(unit, unit);
            double halfTurn = unit == GRAD ? 200 : Math.PI;
            double pole = halfTurn / 2;
            assertEquals(halfTurn, Positions.mkPosition(crs, halfTurn, pole).getLon(), 0);
            assertEquals(-halfTurn, Positions.mkPosition(crs, -halfTurn, -pole).getLon(), 0);
            assertEquals(0, Positions.mkPosition(crs, 2 * halfTurn, pole).getLon(), 0);
            assertThrows(IllegalArgumentException.class, () -> Positions.mkPosition(crs, Math.nextDown(-halfTurn), 0));
            assertThrows(IllegalArgumentException.class, () -> Positions.mkPosition(crs, Math.nextUp(2 * halfTurn), 0));
            assertThrows(IllegalArgumentException.class, () -> Positions.mkPosition(crs, 0, Math.nextDown(-pole)));
            assertThrows(IllegalArgumentException.class, () -> Positions.mkPosition(crs, 0, Math.nextUp(pole)));
        }
        var wrapped = new G3DM(270, 10, 12, Double.NaN);
        var canonical = new G3DM(-90, 10, 12, Double.NaN);
        assertEquals(canonical, wrapped);
        assertEquals(canonical.hashCode(), wrapped.hashCode());
    }

    @Test
    public void envelopesOrderCanonicalLongitudesAndReturnEmptyCorners() {
        var crs = CoordinateReferenceSystems.WGS84;
        var env = new Envelope<>(100, 10, 270, 20, crs);
        assertEquals(g(-90, 10), env.lowerLeft());
        assertEquals(g(100, 20), env.upperRight());
        var empty = new Envelope<>(crs);
        for (var corner : List.of(empty.lowerLeft(), empty.upperLeft(), empty.lowerRight(), empty.upperRight()))
            assertTrue(corner.isEmpty());
    }

    @Test
    public void transformsUseNativeUnitsInBothDirections() {
        var degrees = CoordinateReferenceSystems.WGS84;
        var grads = geographic(GRAD, GRAD);
        grads.setDatum(degrees.getDatum());
        grads.setPrimeMeridian(degrees.getPrimeMeridian());
        var operation = org.geolatte.geom.crs.trans.TransformOperations.from(grads, degrees);
        var p = Positions.mkPosition(grads, 199, 99);
        assertArrayEquals(new double[]{179.1, 89.1}, operation.forward(p).toArray(null), 1e-12);
        assertArrayEquals(p.toArray(null), operation.reverse(operation.forward(p)).toArray(null), 1e-12);
        assertEquals(p, org.geolatte.geom.crs.trans.TransformOperations.from(grads, grads).forward(p));
    }

    @Test
    public void directDatumTransformationReadsAndWritesNativeAngularUnits() {
        var degrees = CoordinateReferenceSystems.WGS84;
        var radians = geographic(Units.RADIAN, Units.RADIAN);
        radians.setDatum(degrees.getDatum());
        radians.setPrimeMeridian(degrees.getPrimeMeridian());
        // With identical datum and meridian, only the angular units change.
        var operation = CoordinateOperations.positionVectorTransformation2D(radians, degrees);
        double[] inRadians = {0.5, 0.25};
        double[] inDegrees = {Math.toDegrees(0.5), Math.toDegrees(0.25)};
        double[] result = new double[2];
        operation.forward(inRadians, result);
        assertArrayEquals(inDegrees, result, 1e-10);
        operation.reverse(inDegrees, result);
        assertArrayEquals(inRadians, result, 1e-12);
    }

    @Test
    public void concatenatedDatumTransformationConvertsRadiansExactlyOnce() {
        var degrees = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4231);
        var radians = geographic(Units.RADIAN, Units.RADIAN);
        radians.setDatum(degrees.getDatum());
        radians.setPrimeMeridian(degrees.getPrimeMeridian());
        var target = CoordinateReferenceSystems.WGS84;
        var expected = TransformOperations.from(degrees, target).forward(g(3, 50));
        var input = Positions.mkPosition(radians, Math.toRadians(3), Math.toRadians(50));
        var actual = TransformOperations.from(radians, target).forward(input);
        assertArrayEquals(expected.toArray(null), actual.toArray(null), 1e-10);
    }

    @Test
    public void forwardTransformRejectsPositionInDifferentSourceUnits() {
        var grads = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
        var identity = TransformOperations.from(grads, grads);
        assertThrows(IllegalArgumentException.class, () -> identity.forward(g(1, 1)));
    }

    @Test
    public void reverseTransformRejectsPositionInDifferentTargetUnits() {
        var grads = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
        var identity = TransformOperations.from(grads, grads);
        assertThrows(IllegalArgumentException.class, () -> identity.reverse(g(1, 1)));
    }

    @Test
    public void envelopeContainmentRequiresCompatiblePositionUnits() {
        var radians = geographic(Units.RADIAN, Units.RADIAN);
        var envelope = new Envelope<>(0.9, 0.9, 1.1, 1.1, radians);
        assertTrue(envelope.contains(Positions.mkPosition(radians, 1, 1)));
        assertThrows(IllegalArgumentException.class, () -> envelope.contains(g(1, 1)));
    }

    @Test
    public void boxContainmentRequiresCompatiblePositionUnits() {
        var radians = geographic(Units.RADIAN, Units.RADIAN);
        var box = new Box<>(Positions.mkPosition(radians, 0.9, 0.9), Positions.mkPosition(radians, 1.1, 1.1), radians);
        assertTrue(box.contains(Positions.mkPosition(radians, 1, 1)));
        assertThrows(IllegalArgumentException.class, () -> box.contains(g(1, 1)));
    }

    @Test
    public void suppliedStorageCannotChangeValidatedCoordinates() {
        double[] input = {270, 30};
        var position = new G2D(input[0], input[1]);
        var packed = new PackedPositionSequence<>(Positions.getFactoryFor(G2D.class), input);
        var point = point(CoordinateReferenceSystems.WGS84, position);
        assertArrayEquals(new double[]{270, 30}, input, 0);
        input[1] = Double.NaN;
        assertArrayEquals(new double[]{-90, 30}, position.toArray(null), 0);
        assertEquals(position, point.getPosition());
        assertEquals(position, packed.first());
    }

    @Test
    public void serializedGeometryAndSequenceRetainGrads() throws Exception {
        var crs = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
        var position = Positions.mkPosition(crs, 199, 99);
        var line = linestring(crs, position, Positions.mkPosition(crs, 200, 100));
        var buffer = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(buffer)) {
            out.writeObject(line);
            out.writeObject(line.getPositions());
        }
        try (var in = new ObjectInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
            var restored = (LineString<?>) in.readObject();
            var sequence = (PositionSequence<?>) in.readObject();
            assertEquals(line, restored);
            assertEquals(position, restored.getStartPosition());
            assertEquals(position, sequence.first());
            assertEquals(199, sequence.getCoordinate(0, 0), 0);
        }
    }

    @Test
    public void serializedGeometryRetainsUnregisteredCrsAndNativeUnits() throws Exception {
        var crs = geographic(GRAD, Units.RADIAN);
        var original = point(crs, Positions.mkPosition(crs, 300, Math.PI / 2));
        var buffer = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(buffer)) {
            out.writeObject(original);
        }
        try (var in = new ObjectInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
            var restored = (Point<?>) in.readObject();
            assertEquals(crs, restored.getCoordinateReferenceSystem());
            assertEquals(G2D.class, restored.getPositionClass());
            assertArrayEquals(new double[]{-100, Math.PI / 2}, restored.getPosition().toArray(null), 0);
            assertEquals(Positions.getFactoryFor(crs), Positions.getFactoryFor(restored.getPosition()));
        }
    }

    @Test
    public void pointsInOneStreamShareTheRestoredCustomCrs() throws Exception {
        var grad = new AngularUnit(CrsId.valueOf(9105), "custom grad", Math.PI / 200);
        var lon = new GeodeticLongitudeCSAxis("custom longitude", grad);
        var lat = new GeodeticLatitudeCSAxis("custom latitude", Units.RADIAN);
        for (var axes : List.of(new EllipsoidalCoordinateSystem2D(lon, lat), new EllipsoidalCoordinateSystem2D(lat, lon))) {
            var crs = new Geographic2DCoordinateReferenceSystem(new CrsId("LOCAL", 777), "local survey", axes);
            var bytes = new ByteArrayOutputStream();
            try (var out = new ObjectOutputStream(bytes)) {
                for (int i = 0; i < 100; i++) out.writeObject(point(crs, Positions.mkPosition(crs, i, 1)));
            }
            try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                CoordinateReferenceSystem<?> first = null;
                for (int i = 0; i < 100; i++) {
                    var point = (Point<?>) in.readObject();
                    var restored = point.getCoordinateReferenceSystem();
                    if (i == 0) {
                        first = restored;
                        assertEquals(crs, restored);
                        assertEquals(crs.getName(), restored.getName());
                        for (int j = 0; j < 2; j++) {
                            assertEquals(crs.getAxis(j).getAxisName(), restored.getAxis(j).getAxisName());
                            assertEquals(crs.getAxis(j).getUnit().getName(), restored.getAxis(j).getUnit().getName());
                        }
                    }
                    assertSame(first, restored);
                    assertArrayEquals(new double[]{i, 1}, point.getPosition().toArray(null), 0);
                }
            }
        }
    }

    @Test
    public void readsGeometrySerializedByTheEwkbOnlyProxy() throws Exception {
        // WGS84 POINT(12 34), written by ObjectOutputStream at commit 376fc0c.
        String fixture = "rO0ABXNyAC1vcmcuZ2VvbGF0dGUuZ2VvbS5HZW9tZXRyeSRTZXJpYWxpemF0aW9uUHJveHkAAAAAAAAA"
                + "AAIAAVsABmJ1ZmZlcnQAAltCeHB1cgACW0Ks8xf4BghU4AIAAHhwAAAAGQEBAAAg5hAAAAAAAAAAAChAAAAAAAAAQUA=";
        byte[] legacy = Base64.getDecoder().decode(fixture);
        var expected = point(CoordinateReferenceSystems.WGS84, g(12, 34));
        var buffer = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(buffer)) {
            out.writeObject(expected);
        }
        assertArrayEquals(legacy, buffer.toByteArray());
        try (var in = new ObjectInputStream(new ByteArrayInputStream(legacy))) {
            assertEquals(expected, in.readObject());
        }
    }

    @Test
    public void geometryValidatesAndSnapshotsExternalSequence() {
        var crs = CoordinateReferenceSystems.WGS84;
        var source = PositionSequenceBuilders.fixedSized(1, crs).add(0, 0).toPositionSequence();
        double[] supplied = {270, 20};
        // Expose mutable raw storage through the public sequence interface.
        @SuppressWarnings("unchecked")
        var external = (PositionSequence<G2D>) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PositionSequence.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getCoordinates")) {
                        System.arraycopy(supplied, 0, (double[]) args[1], 0, 2);
                        return null;
                    }
                    return method.invoke(source, args);
                });
        var point = new Point<>(external, crs);
        supplied[1] = Double.NaN;
        assertEquals(g(-90, 20), point.getPosition());
        assertThrows(IllegalArgumentException.class, () -> new Point<>(external, crs));
    }
}
