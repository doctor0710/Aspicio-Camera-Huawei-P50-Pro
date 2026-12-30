package com.fearmikey.camera.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MicPolicyTest {
    private val none = ConnectedMics()
    private val wired = ConnectedMics(wired = true)
    private val bluetooth = ConnectedMics(bluetooth = true)
    private val both = ConnectedMics(wired = true, bluetooth = true)

    @Test
    fun automaticIsTheDefaultAndTakesAPluggedInMic() {
        assertEquals(MicChoice.AUTO, UserPreferences().microphone)
        assertEquals(MicUse.PHONE, MicPolicy.use(MicChoice.AUTO, none))
        assertEquals(MicUse.WIRED, MicPolicy.use(MicChoice.AUTO, wired))
        assertEquals(MicUse.WIRED, MicPolicy.use(MicChoice.AUTO, both))
    }

    @Test
    fun automaticNeverTakesBluetoothButSaysHow() {
        assertEquals(MicUse.PHONE, MicPolicy.use(MicChoice.AUTO, bluetooth))
        assertTrue(MicPolicy.status(MicChoice.AUTO, bluetooth).contains("Choose Bluetooth"))
    }

    @Test
    fun phoneIgnoresExternalMics() {
        for (connected in listOf(none, wired, bluetooth, both)) {
            assertEquals(MicUse.PHONE, MicPolicy.use(MicChoice.PHONE, connected))
            assertEquals("Phone", MicPolicy.status(MicChoice.PHONE, connected))
        }
    }

    @Test
    fun bluetoothFallsBackWhenNotConnected() {
        assertEquals(MicUse.BLUETOOTH, MicPolicy.use(MicChoice.BLUETOOTH, bluetooth))
        assertEquals(MicUse.BLUETOOTH, MicPolicy.use(MicChoice.BLUETOOTH, both))
        assertEquals(MicUse.WIRED, MicPolicy.use(MicChoice.BLUETOOTH, wired))
        assertEquals(MicUse.PHONE, MicPolicy.use(MicChoice.BLUETOOTH, none))
        assertEquals("Bluetooth \u00b7 connected", MicPolicy.status(MicChoice.BLUETOOTH, both))
        assertEquals("Bluetooth \u00b7 not connected, using the plugged-in mic", MicPolicy.status(MicChoice.BLUETOOTH, wired))
        assertEquals("Bluetooth \u00b7 not connected, using the phone's", MicPolicy.status(MicChoice.BLUETOOTH, none))
    }

    @Test
    fun statusNamesThePluggedInMic() {
        assertEquals("Automatic", MicPolicy.status(MicChoice.AUTO, none))
        assertEquals("Automatic \u00b7 using the plugged-in mic", MicPolicy.status(MicChoice.AUTO, wired))
    }
}
