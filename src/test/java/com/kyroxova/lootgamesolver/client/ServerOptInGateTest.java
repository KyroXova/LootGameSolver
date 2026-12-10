package com.kyroxova.lootgamesolver.client;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ServerOptInGateTest {

    @Test
    public void standardFlavorAllowsMultiplayerWithoutOptIn() {
        assertTrue(ServerOptInGate.isAutomationAllowed(false, true, false, false));
    }

    @Test
    public void modrinthFlavorAllowsSingleplayerWithoutOptIn() {
        assertTrue(ServerOptInGate.isAutomationAllowed(true, true, true, false));
    }

    @Test
    public void modrinthFlavorBlocksMultiplayerWithoutOptIn() {
        assertFalse(ServerOptInGate.isAutomationAllowed(true, true, false, false));
    }

    @Test
    public void modrinthFlavorAllowsMultiplayerAfterOptIn() {
        assertTrue(ServerOptInGate.isAutomationAllowed(true, true, false, true));
    }

    @Test
    public void optInStateResetsBetweenConnections() {
        ServerOptInGate.markServerOptedIn();
        assertTrue(ServerOptInGate.isServerOptedIn());
        ServerOptInGate.reset();
        assertFalse(ServerOptInGate.isServerOptedIn());
    }

    @Test
    public void optInPayloadAcceptsEmptyOrNonZeroAndRejectsZero() {
        assertTrue(ServerOptInGate.isOptInPayloadAllowed(null));
        assertTrue(ServerOptInGate.isOptInPayloadAllowed(new byte[0]));
        assertTrue(ServerOptInGate.isOptInPayloadAllowed(new byte[] { 1 }));
        assertFalse(ServerOptInGate.isOptInPayloadAllowed(new byte[] { 0 }));
    }
}
