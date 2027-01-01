package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleasesTest {
    private val page = "https://github.com/linuxelitebr/alerta-radar/releases"

    @Test
    fun `lê a versão do endereço da última publicada`() {
        assertEquals("0.10.0", Releases.versionFrom("$page/tag/v0.10.0"))
        assertEquals("1.2", Releases.versionFrom("$page/tag/v1.2"))
    }

    @Test
    fun `outro endereço não vira versão`() {
        assertNull(Releases.versionFrom(null))
        assertNull(Releases.versionFrom(page))
        assertNull(Releases.versionFrom("$page/tag/v"))
        assertNull(Releases.versionFrom("$page/tag/v1.0-beta"))
        // Wi-Fi que pede login desvia qualquer acesso para a página dele.
        assertNull(Releases.versionFrom("https://login.hotel.example/entrar"))
    }

    @Test
    fun `compara como número, e não como texto`() {
        assertTrue(Releases.isNewer("0.10.0", "0.9.0"))
        assertTrue(Releases.isNewer("0.10.1", "0.10.0"))
        assertTrue(Releases.isNewer("1.0", "0.99.9"))
        assertFalse(Releases.isNewer("0.9.0", "0.10.0"))
        assertFalse(Releases.isNewer("0.10.0", "0.10.0"))
        assertFalse(Releases.isNewer("0.10", "0.10.0"))
    }
}
