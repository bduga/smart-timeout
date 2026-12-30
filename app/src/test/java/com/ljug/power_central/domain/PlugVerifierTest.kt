package com.ljug.power_central.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlugVerifierTest {

    private var now = 0L
    private val verifier = PlugVerifier { now }

    private val usb = 2
    private val pluggedAndDraining = BatteryInfo(isCharging = true, pluggedType = usb, isDischarging = true)
    private val pluggedAndFull = BatteryInfo(isCharging = true, pluggedType = usb)

    @Test
    fun drainingBrieflyAfterPlugIn_isStillPluggedIn() {
        assertTrue(verifier.verify(pluggedAndDraining).isCharging)
        now += 5_000
        assertTrue(verifier.verify(pluggedAndDraining).isCharging)
        assertTrue(verifier.isWaiting)
    }

    @Test
    fun drainingForLong_isOnBattery() {
        verifier.verify(pluggedAndDraining)
        now += PlugVerifier.CONFIRM_MS

        val verified = verifier.verify(pluggedAndDraining)

        assertFalse(verified.isCharging)
        assertEquals(0, verified.pluggedType)
        assertTrue(verifier.isFalselyPlugged)
        assertFalse(verifier.isWaiting)
    }

    @Test
    fun interruptedDraining_startsOver() {
        verifier.verify(pluggedAndDraining)
        now += 20_000
        verifier.verify(pluggedAndFull)
        now += 20_000

        assertTrue(verifier.verify(pluggedAndDraining).isCharging)
    }

    @Test
    fun chargingAgain_isTrustedImmediately() {
        verifier.verify(pluggedAndDraining)
        now += PlugVerifier.CONFIRM_MS
        verifier.verify(pluggedAndDraining)

        assertTrue(verifier.verify(pluggedAndFull).isCharging)
        assertFalse(verifier.isFalselyPlugged)
    }
}
