package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * «Ver la agenda de todo el equipo» (`agenda_equipo`, web 14/12/2026): gemelo de
 * `veAgendaDelEquipo` de la web. El profesional vinculado ve solo lo suyo salvo
 * que sea Admin o tenga el permiso.
 */
class AgendaEquipoPermisoTest {
    private fun ctx(rol: String, permisos: String, miTerapeutaId: String? = "ter1") =
        StaffContextoRepo.parsear(Json.parseToJsonElement(
            """{"clinicaId":"c1","rol":"$rol","miTerapeutaId":${miTerapeutaId?.let { "\"$it\"" } ?: "null"},"permisos":$permisos}"""
        ).jsonObject)

    @Test fun profesionalSinPermiso_veSoloLoSuyo() {
        val c = ctx("Medico", """{"citas":true}""")
        assertEquals("ter1", c.profesionalFijo)
        assertFalse(c.puedeFiltrarPorPersonal)
        assertFalse(c.enScope("ter2"))
    }

    @Test fun profesionalConPermiso_veAlEquipo() {
        val c = ctx("Medico", """{"citas":true,"agenda_equipo":true}""")
        assertNull(c.profesionalFijo)
        assertTrue(c.puedeFiltrarPorPersonal)
        assertTrue(c.enScope("ter2"))
        assertTrue(c.puede("agenda_equipo"))
    }

    @Test fun backendViejoSinLaClave_quedaComoAntes() {
        assertEquals("ter1", ctx("Recepcionista", """{"agendar":true,"pacientes":true}""").profesionalFijo)
    }

    @Test fun adminVeTodoSiempre() {
        assertNull(ctx("Admin", """{"agenda_equipo":false}""").profesionalFijo)
    }

    @Test fun sinProfesionalVinculado_veTodo() {
        assertNull(ctx("Recepcionista", """{"citas":true}""", miTerapeutaId = null).profesionalFijo)
    }
}
