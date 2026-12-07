package com.kyroxova.lootgamesolver.explorer.excavation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ExcavationPolicyTest {

    @Test
    public void selectsAccessBeforeWalkingToStructureCenter() {
        assertTrue(ExcavationPolicy.shouldApproach(775.5D, 65, -1021.5D, 776, 51, -1032));
        assertTrue(ExcavationPolicy.shouldApproach(760, 65, -1032, 776, 51, -1032));
        assertFalse(ExcavationPolicy.shouldApproach(700, 65, -1032, 776, 51, -1032));
        assertFalse(ExcavationPolicy.shouldApproach(775.5D, 52, -1021.5D, 776, 51, -1032));
    }

    @Test
    public void choosesDigMouthTenToFifteenBlocksBeyondTheNearWall() {
        assertTrue(ExcavationPolicy.preferredEntrance(0, 0, 20, 0));
        assertTrue(ExcavationPolicy.preferredEntrance(0, 0, 0, 24));
        assertTrue(ExcavationPolicy.preferredEntrance(0, 0, 30, 0));
        assertFalse(ExcavationPolicy.preferredEntrance(0, 0, 37, 0));
        assertFalse(ExcavationPolicy.preferredEntrance(0, 0, 12, 0));
    }

    @Test
    public void alternateTunnelDirectionsAlwaysApproachTheStructure() {
        for (int[] direction : ExcavationPolicy.approachDirections(10, 20, 5, 17)) {
            assertEquals(1, Math.abs(direction[0]) + Math.abs(direction[1]));
            assertTrue(Math.abs(10 + direction[0] - 5) + Math.abs(20 + direction[1] - 17) < 8);
        }
        assertEquals(0, ExcavationPolicy.approachDirections(5, 17, 5, 17).length);
    }

    @Test
    public void descentTransitionsToLevelTunnelAboveBoard() {
        int y = 70;
        for (int step = 0; step < 30; step++) {
            int next = ExcavationPolicy.destinationY(y, 50);
            assertTrue(next >= 51 && next <= y && y - next <= 1);
            y = next;
        }
        assertEquals(51, y);
    }

    @Test
    public void neverAcceptsVerticalShaftOrDiagonalExcavation() {
        assertTrue(ExcavationPolicy.beside(-2, 7, -1, 7));
        assertFalse(ExcavationPolicy.beside(-2, 7, -2, 7));
        assertFalse(ExcavationPolicy.beside(-2, 7, -1, 8));
    }

    @Test
    public void centeredOnBlockRequiresSymmetricXAndZCentering() {
        assertTrue(ExcavationPlanner.centeredOnBlock(10.5D, -4.5D, 10, -5));
        assertFalse(ExcavationPlanner.centeredOnBlock(10.5D, -4.8D, 10, -5));
        assertFalse(ExcavationPlanner.centeredOnBlock(10.8D, -4.5D, 10, -5));
    }
}
