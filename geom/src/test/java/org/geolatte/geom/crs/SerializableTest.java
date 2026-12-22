package org.geolatte.geom.crs;

import org.geolatte.geom.Point;
import org.geolatte.geom.Position;
import org.geolatte.geom.Positions;
import org.geolatte.geom.G3D;
import org.geolatte.geom.G3DM;
import org.junit.Test;

import java.io.*;
import java.nio.file.Files;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class SerializableTest {

    @Test
    public void compoundDescriptorRebuildsAxesAndSharesComponentsAcrossGeometries() throws Exception {
        var height = CoordinateReferenceSystems.mkVertical(Unit.METER);
        var measure = CoordinateReferenceSystems.mkLinear(new LinearUnit(new CrsId("LOCAL", 72), "survey foot", 0.3048));
        for (var base : List.of(CoordinateReferenceSystems.WEB_MERCATOR, CoordinateReferenceSystems.WGS84)) {
            for (var components : List.of(
                    new SingleCoordinateReferenceSystem<?>[]{base, height},
                    new SingleCoordinateReferenceSystem<?>[]{base, measure},
                    new SingleCoordinateReferenceSystem<?>[]{base, height, measure},
                    new SingleCoordinateReferenceSystem<?>[]{base, measure, height})) {
                var crs = new CompoundCoordinateReferenceSystem<>(new CrsId("LOCAL", 73), "survey", components);
                checkCompoundRoundTrip(crs);
            }
        }
    }

    private static <P extends Position> void checkCompoundRoundTrip(CompoundCoordinateReferenceSystem<P> crs)
            throws IOException, ClassNotFoundException {
        var coordinates = new double[crs.getCoordinateDimension()];
        for (int i = 0; i < coordinates.length; i++) coordinates[i] = i + 1;
        var point = new Point<>(Positions.mkPosition(crs, coordinates), crs);
        var buffer = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(buffer)) {
            out.writeObject(crs.getBase());
            out.writeObject(crs);
            out.writeObject(point);
            out.writeObject(new Point<>(point.getPosition(), crs));
        }
        try (var in = new ObjectInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
            var base = in.readObject();
            var restored = (CompoundCoordinateReferenceSystem<?>) in.readObject();
            assertEquals(crs, restored);
            assertEquals(crs.getName(), restored.getName());
            assertEquals(crs.getCrsId(), restored.getCrsId());
            assertEquals(crs.getComponents(), restored.getComponents());
            assertSame(base, restored.getBase());
            for (int i = 0; i < 2; i++) {
                var restoredPoint = (Point<?>) in.readObject();
                assertEquals(point, restoredPoint);
                assertSame(restored, restoredPoint.getCoordinateReferenceSystem());
            }
        }
    }

    @Test
    public void testCastToSerializable() throws IOException, ClassNotFoundException {
        CoordinateReferenceSystem<G3DM> crs = CoordinateReferenceSystems.WGS84
                .addVerticalSystem(LinearUnit.METER,G3D.class)
                .addLinearSystem(LinearUnit.METER, G3DM.class);

        Serializable ser = (Serializable) crs;
        File tempFile = Files.createTempFile("", ".ser").toFile();
        tempFile.deleteOnExit();
        try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(tempFile))){
            out.writeObject(crs);
        };

        CoordinateReferenceSystem<G3DM> deser;
        try (ObjectInputStream ins = new ObjectInputStream(new FileInputStream(tempFile))) {
            deser = (CoordinateReferenceSystem<G3DM>) ins.readObject();
        }

        assertEquals(crs, deser);

    }

    @Test
    public void testProjectedCrsCastToSerializable() throws IOException, ClassNotFoundException {
        ProjectedCoordinateReferenceSystem crs = CoordinateReferenceSystems.WEB_MERCATOR;

        Serializable ser = (Serializable) crs;
        File tempFile = Files.createTempFile("pcrs", ".ser").toFile();
        tempFile.deleteOnExit();
        try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(tempFile))){
            out.writeObject(crs);
        };

        ProjectedCoordinateReferenceSystem deser;
        try (ObjectInputStream ins = new ObjectInputStream(new FileInputStream(tempFile))) {
            deser = (ProjectedCoordinateReferenceSystem) ins.readObject();
        }

        assertEquals(crs, deser);

    }

}
