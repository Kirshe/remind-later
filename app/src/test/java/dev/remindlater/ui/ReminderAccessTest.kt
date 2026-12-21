package dev.remindlater.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderAccessTest {
    @Test fun reviewAdvancesThroughMissingAccessInOrder() {
        val firstLaunch = AccessState(precise = false, background = false, notifications = false, location = false)
        assertEquals(AccessStep.Precise, firstLaunch.problem)

        val preciseGranted = firstLaunch.copy(precise = true)
        assertEquals(AccessStep.Background, preciseGranted.problem)

        val backgroundGranted = preciseGranted.copy(background = true)
        assertEquals(AccessStep.Notifications, backgroundGranted.problem)

        val notificationsGranted = backgroundGranted.copy(notifications = true)
        assertEquals(AccessStep.DeviceLocation, notificationsGranted.problem)
        assertNull(notificationsGranted.copy(location = true).problem)
    }

    @Test fun captureDoesNotRequireBackgroundLocationOrNotifications() {
        val noAccess = AccessState(precise = false, background = false, notifications = false, location = false)
        assertEquals(AccessStep.Precise, noAccess.captureProblem)

        val preciseGranted = noAccess.copy(precise = true)
        assertEquals(AccessStep.DeviceLocation, preciseGranted.captureProblem)

        val readyToCapture = preciseGranted.copy(location = true)
        assertNull(readyToCapture.captureProblem)
        assertEquals(AccessStep.Background, readyToCapture.problem)
    }
}
