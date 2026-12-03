package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Mismos casos que lib/__tests__/temporada.test.ts (web). */
class TemporadaTest {
    @Test fun delUnoDeDiciembreAlSeisDeEnero() {
        assertFalse(esNavidad("2026-11-30")); assertTrue(esNavidad("2026-12-01")); assertTrue(esNavidad("2027-01-06")); assertFalse(esNavidad("2027-01-07"))
    }
    @Test fun elInterruptorManda() {
        assertTrue(navidadActiva("on", "2026-08-10")); assertFalse(navidadActiva("off", "2026-12-24")); assertTrue(navidadActiva(null, "2026-12-10"))
    }
}
