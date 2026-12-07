package com.kyroxova.lootgamesolver.client.storage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

public class StorageScreenWaitTest {

    @Test
    public void hurtAndCursorWaitsBoundRetriesAndResetWhenClear() {
        StorageScreenWait wait = new StorageScreenWait();
        for (int i = 0; i < StorageScreenWait.MAX_WAIT_TICKS; i++) {
            assertEquals(StorageScreenWait.State.WAITING, wait.checkHurt(2));
        }
        assertEquals(StorageScreenWait.State.TIMED_OUT, wait.checkHurt(2));
        assertEquals(StorageScreenWait.State.CLEAR, wait.checkHurt(0));

        for (int i = 0; i < StorageScreenWait.MAX_WAIT_TICKS; i++) {
            assertEquals(StorageScreenWait.State.WAITING, wait.checkCursorClear(true));
        }
        assertEquals(StorageScreenWait.State.TIMED_OUT, wait.checkCursorClear(true));
        assertEquals(StorageScreenWait.State.CLEAR, wait.checkCursorClear(false));
    }

    @Test
    public void delayedScreenClosureClosesOnceAndCompletesWhenCleared() {
        StorageScreenWait wait = new StorageScreenWait();
        AtomicInteger closeCalls = new AtomicInteger();
        assertEquals(StorageScreenWait.State.WAITING, wait.checkScreenClosed(true, closeCalls::incrementAndGet));
        assertEquals(StorageScreenWait.State.WAITING, wait.checkScreenClosed(true, closeCalls::incrementAndGet));
        assertEquals(1, closeCalls.get());
        assertEquals(StorageScreenWait.State.CLEAR, wait.checkScreenClosed(false, closeCalls::incrementAndGet));
        assertTrue(StorageScreenWait.canCloseScreen(false));
        assertFalse(StorageScreenWait.canCloseScreen(true));
    }
}
