package org.geolatte.geom;

import org.geolatte.geom.crs.*;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Proxy;
import java.util.List;

import static org.geolatte.geom.builder.DSL.*;
import static org.junit.Assert.*;

public class HorizontalCoordinateDomainTest {
    private static final AngularUnit GRAD = new AngularUnit(CrsId.valueOf(9105), "grad", Math.PI / 200);

    private static Geographic2DCoordinateReferenceSystem geographic(AngularUnit longitude, AngularUnit latitude) {
        return new Geographic2DCoordinateReferenceSystem(CrsId.UNDEFINED, "test",
                new EllipsoidalCoordinateSystem2D(new GeodeticLatitudeCSAxis("latitude", latitude),
                        new GeodeticLongitudeCSAxis("longitude", longitude)));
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
        var base = geographic(GRAD, Unit.RADIAN);
        var crs = CoordinateReferenceSystems.addLinearSystem(base, G2DM.class, Unit.METER);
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
                            CoordinateReferenceSystems.WGS84, G2DM.class, Unit.METER)));
        }
        assertThrows(IllegalArgumentException.class, () -> point(base, g(1, 1)));
        assertThrows(IllegalArgumentException.class, () -> point(base, p));
    }

    @Test
    public void radianFactoryPreservesNativeBounds() {
        var crs = geographic(Unit.RADIAN, Unit.RADIAN);
        assertEquals(Math.PI, Positions.mkPosition(crs, Math.PI, 0).getLon(), 0);
        assertEquals(-Math.PI, Positions.mkPosition(crs, -Math.PI, 0).getLon(), 0);
        assertEquals(0, Positions.mkPosition(crs, 2 * Math.PI, Math.PI / 2).getLon(), 0);
        assertThrows(IllegalArgumentException.class, () -> Positions.mkPosition(crs, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> Positions.mkPosition(crs, Math.nextUp(2 * Math.PI), 0));
    }

    @Test
    public void gradAndRadianLimitsIncludeTheirEndpoints() {
        for (var unit : List.of(GRAD, Unit.RADIAN)) {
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
    public void suppliedStorageCannotChangeValidatedCoordinates() {
        double[] input = {270, 30};
        var position = new G2D(input);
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
