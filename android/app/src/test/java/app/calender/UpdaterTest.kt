package app.calender

import app.calender.update.isNewer
import app.calender.update.parseRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun comparesVersions() {
        assertTrue(isNewer("0.10.0", "0.9.9")); assertTrue(isNewer("1.0", "0.9.9")); assertTrue(isNewer("0.6.1", "0.6.0"))
        assertFalse(isNewer("0.6.0", "0.6.0")); assertFalse(isNewer("0.5.9", "0.6.0"))
    }

    @Test fun readsRelease() {
        val r = parseRelease("""{"tag_name":"v0.7.0","body":"- 새 기능\n","assets":[{"name":"Calender-Setup.exe","browser_download_url":"x"},{"name":"Calender-0.7.0.apk","browser_download_url":"https://a/b.apk","digest":"sha256:AB12"}]}""")!!
        assertEquals("0.7.0", r.version); assertEquals("- 새 기능", r.notes); assertEquals("https://a/b.apk", r.url); assertEquals("ab12", r.sha256)
        assertNull(parseRelease("""{"tag_name":"v0.7.0","assets":[]}"""))
    }
}
