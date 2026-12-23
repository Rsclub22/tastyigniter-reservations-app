package io.github.rsclub22.tireservations.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WindowsPaketTest {

    @Test
    fun `Windows bekommt das msi, Linux das tar`() {
        assertEquals(".msi", Selbsterneuerung.paketEndung("Windows 11"))
        assertEquals(".tar.gz", Selbsterneuerung.paketEndung("Linux"))
        assertEquals(".tar.gz", Selbsterneuerung.paketEndung("Darwin"))
    }

    /** Zwei Ebenen ueber dem Starter liegt dort AppData und nicht die Installation. */
    @Test
    fun `unter Windows wird kein Verzeichnis getauscht`() {
        val vorher = System.getProperty("jpackage.app-path")
        System.setProperty("jpackage.app-path", "/AppData/Local/tastyigniter-reservierungen/tastyigniter-reservierungen.exe")
        try {
            assertNull(Selbsterneuerung.wurzel("Windows 11"))
            assertEquals("Local", Selbsterneuerung.wurzel("Linux")?.name)
        } finally {
            if (vorher == null) System.clearProperty("jpackage.app-path") else System.setProperty("jpackage.app-path", vorher)
        }
    }
}
