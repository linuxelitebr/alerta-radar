package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateReminderTest {
    private val day = 24L * 60 * 60 * 1000
    private val installed = 20_000 * day

    private fun due(days: Long, seenAt: Long = 0, bundledBase: Boolean = false) =
        UpdateReminder.isDue(installed + days * day, installed, seenAt, bundledBase)

    @Test
    fun `lembra depois de 60 dias na mesma versão`() {
        assertFalse(due(days = 0))
        assertFalse(due(days = 59))
        assertTrue(due(days = 60))
        assertTrue(due(days = 400))
    }

    @Test
    fun `dispensado, volta só depois de outros 60 dias`() {
        val seen = installed + 70 * day
        assertFalse(due(days = 70, seenAt = seen))
        assertFalse(due(days = 129, seenAt = seen))
        assertTrue(due(days = 130, seenAt = seen))
    }

    @Test
    fun `instalar outra versão recomeça a contagem`() {
        val before = installed - 50 * day
        assertFalse(due(days = 59, seenAt = before))
        assertTrue(due(days = 60, seenAt = before))
    }

    @Test
    fun `relógio errado não mostra antes nem cala para sempre`() {
        assertFalse(due(days = -30))
        assertTrue(due(days = 61, seenAt = installed + 9_000 * day))
    }

    @Test
    fun `APK pessoal com a base embutida não lembra`() {
        assertFalse(due(days = 400, bundledBase = true))
    }

    @Test
    fun `só um aviso por vez, e o permanente cede a vez`() {
        fun pick(hasBase: Boolean, baseOld: Boolean, updateDue: Boolean, pending: Boolean = false) =
            HomeNotice.pick(pending, hasBase, baseOld, updateDue)
        assertEquals(HomeNotice.PENDING, pick(hasBase = true, baseOld = true, updateDue = true, pending = true))
        assertEquals(HomeNotice.BASE_OLD, pick(hasBase = true, baseOld = true, updateDue = true))
        assertEquals(HomeNotice.UPDATE, pick(hasBase = true, baseOld = false, updateDue = true))
        assertEquals(HomeNotice.UPDATE, pick(hasBase = false, baseOld = true, updateDue = true))
        assertEquals(HomeNotice.BASE_MISSING, pick(hasBase = false, baseOld = true, updateDue = false))
        assertEquals(null, pick(hasBase = true, baseOld = false, updateDue = false))
    }
}
