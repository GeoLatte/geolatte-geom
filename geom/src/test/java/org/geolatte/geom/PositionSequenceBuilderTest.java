/*
 * This file is part of the GeoLatte project.
 *
 *     GeoLatte is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU Lesser General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     GeoLatte is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public License
 *     along with GeoLatte.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2010 - 2011 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 12/9/11
 */
public class PositionSequenceBuilderTest {

    @Test
    public void fixedBuilderCanFinishAfterAnUnderfilledBuild() {
        var builder = PositionSequenceBuilders.fixedSized(1, C2D.class);
        assertThrows(IllegalStateException.class, builder::toPositionSequence);
        builder.add(2, 3);
        assertEquals(new C2D(2, 3), builder.toPositionSequence().first());
    }

    @Test
    public void variableBuilderPreservesSnapshotsAcrossGrowth() {
        var builder = PositionSequenceBuilders.variableSized(C2D.class);
        for (int i = 0; i < 10; i++) builder.add(i, i);
        var snapshot = builder.toPositionSequence();
        builder.add(10, 10);
        assertEquals(10, snapshot.size());
        assertEquals(new C2D(9, 9), snapshot.last());
        assertEquals(11, builder.toPositionSequence().size());
    }

    @Test
    public void xyzBuilderRequiresAtLeastThreeOrdinates() {
        var builder = PositionSequenceBuilders.fixedSized(1, C3D.class);
        assertThrows(IllegalArgumentException.class, () -> builder.add(1, 2));
        builder.add(1, 2, 3);
        assertEquals(new C3D(1, 2, 3), builder.toPositionSequence().first());
    }

    @Test
    public void xymBuilderRequiresAtLeastThreeOrdinates() {
        var builder = PositionSequenceBuilders.fixedSized(1, C2DM.class);
        assertThrows(IllegalArgumentException.class, () -> builder.add(1, 2));
        builder.add(1, 2, 4);
        assertEquals(new C2DM(1, 2, 4), builder.toPositionSequence().first());
    }

    @Test
    public void xyzmBuilderRequiresAtLeastFourOrdinates() {
        var builder = PositionSequenceBuilders.fixedSized(1, C3DM.class);
        assertThrows(IllegalArgumentException.class, () -> builder.add(1, 2, 3));
        builder.add(1, 2, 3, 4);
        assertEquals(new C3DM(1, 2, 3, 4), builder.toPositionSequence().first());
    }

    @Test(expected = IndexOutOfBoundsException.class)
    public void testFixedSizePSBuilderThrowsIndexOutOfBoundsExcpIfFilledBeyondCapacity() {
        var builder = PositionSequenceBuilders.fixedSized(2, C2D.class);
        builder.add(2, 3);
        builder.add(1, 2);
        builder.add(4, 4);
        builder.toPositionSequence();
    }

}
