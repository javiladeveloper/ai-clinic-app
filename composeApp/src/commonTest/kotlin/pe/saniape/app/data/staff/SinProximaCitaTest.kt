package pe.saniape.app.data.staff

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** «📋 Sin próxima cita»: la app lee lo que calcula la web (lib/sin-proxima-cita.ts). */
class SinProximaCitaTest {
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject

    // La respuesta real de /api/staff/sin-proxima-cita (forma de DALU / OMER, 02/12/2026).
    private val respuesta = obj("""
        {"items":[
          {"tipo":"cancelada","refId":"c1","pacienteId":"p1","pacienteNombre":"María López","telefono":"987654321",
           "fecha":"2026-11-28","hora":"10:00","diasSin":null,"tratamientoId":"t1","servicio":"Fisioterapia lumbar",
           "quedan":4,"costoSesion":null,"procedimientoId":"pr1","completadas":6,"totales":10,"terapeutaId":"ter1",
           "especialidadId":null,"sedeId":null,"tipoCita":"Sesión","mensaje":"Hola María, te saludamos de DALU."},
          {"tipo":"tratamiento","refId":"t2","pacienteId":"p2","pacienteNombre":"Juan Pérez","telefono":null,
           "fecha":"2026-11-20","hora":null,"diasSin":12,"tratamientoId":"t2","servicio":null,"quedan":1,
           "completadas":9,"totales":10,"terapeutaId":null,"especialidadId":null,"sedeId":null,"tipoCita":"Sesión",
           "mensaje":"Hola Juan"},
          {"tipo":"cancelada","pacienteId":"pX"}
        ],"total":3}
    """)

    @Test fun leeLaRespuestaYDescartaLoIncompleto() {
        val r = parsearSinProxima(respuesta)!!
        assertEquals(2, r.items.size)
        assertEquals(3, r.total)
        val c = r.items[0]
        assertTrue(c.esCancelada)
        assertEquals("10:00", c.hora); assertEquals(4, c.quedan); assertEquals("t1", c.tratamientoId)
        val t = r.items[1]
        assertEquals(12, t.diasSin); assertNull(t.telefono)
    }

    @Test fun sinItemsNoSeEntiende() {
        assertNull(parsearSinProxima(obj("""{"error":"No tienes permiso"}""")))
        assertNull(parsearSinProxima(null))
    }

    @Test fun detalleIgualQueLaWeb() {
        val r = parsearSinProxima(respuesta)!!
        assertEquals("Canceló su cita del F2026-11-28 · H10:00 · Fisioterapia lumbar",
            detalleSinProxima(r.items[0], { "F$it" }, { "H$it" }))
        assertEquals("9/10 sesiones · le queda 1 · 12 días sin venir",
            detalleSinProxima(r.items[1], { it }, { it }))
    }

    @Test fun agendarDaElTipoCorrecto() {
        val r = parsearSinProxima(respuesta)!!
        assertEquals("Sesión", tipoParaAgendar(r.items[0]))
        assertEquals("Sesión", tipoParaAgendar(r.items[1]))
        assertEquals("Consulta", tipoParaAgendar(r.items[0].copy(tipoCita = "Consulta")))
    }
}

class QuedanSinCitaTest {
    @Test fun avisaCuantasQuedan() = kotlin.test.assertEquals(4, quedanSinCita("Activo", "Paquete", 10, 6, false))
    @Test fun noAvisaConCitaTerminadoSuspendidoOConsulta() {
        kotlin.test.assertNull(quedanSinCita("Activo", "Paquete", 10, 6, true))
        kotlin.test.assertNull(quedanSinCita("Activo", "Paquete", 10, 10, false))
        kotlin.test.assertNull(quedanSinCita("Suspendido", "Paquete", 10, 6, false))
        kotlin.test.assertNull(quedanSinCita("Activo", "Consulta", 10, 6, false))
    }
}
