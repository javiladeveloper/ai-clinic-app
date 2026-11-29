package pe.saniape.app.ui.clinica.atencion

import pe.saniape.app.data.staff.FraseFrecuenteApp

// ──────────────────────────────────────────────────────────────
// FRASES RÁPIDAS DE NUTRICIÓN (2026-11-28) — GEMELO de `FRASES_BASE.nutri` de
// lib/frases-clinicas.ts (mismos textos, orden y etiquetas). Jonathan, viendo la
// consulta de nutrición con «Fiebre», «Tos», «Dolor de garganta» en el motivo:
// «los chips deben estar enfocados a la especialidad». Variante ACOTADA: lo
// aprendido en medicina no se le mezcla.
// ──────────────────────────────────────────────────────────────

private fun c(campo: String, texto: String, etiqueta: String = texto) =
    FraseFrecuenteApp(campo = campo, texto = texto, usos = 0, etiqueta = etiqueta)

/** Base de nutrición por campo ("motivo", "tiempo", "examen", "indicaciones"). */
internal val FRASES_BASE_NUTRICION: Map<String, List<FraseFrecuenteApp>> = mapOf(
    "motivo" to listOf(
        "Bajar de peso", "Control mensual", "Subir de peso / masa muscular", "Mantener el peso", "Mejorar la alimentación",
        "Diabetes / glucosa alta", "Colesterol o triglicéridos altos", "Presión alta", "Gastritis / reflujo", "Estreñimiento",
        "Hígado graso", "Anemia", "Embarazo / lactancia", "Alimentación del niño", "Rendimiento deportivo", "Ansiedad por comer",
    ).map { c("motivo", it) },
    "tiempo" to listOf(
        "Hace 1 mes", "Hace 3 meses", "Hace 6 meses", "Hace 1 año", "Varios años", "Desde el embarazo", "Desde siempre",
    ).map { c("tiempo", it) },
    "examen" to listOf(
        c("examen", "Hace 3 comidas al día en horarios regulares", "3 comidas al día"),
        c("examen", "Se salta el desayuno", "Se salta el desayuno"),
        c("examen", "Cena tarde y abundante", "Cena tarde"),
        c("examen", "Pica entre comidas: galletas, pan, dulces", "Pica entre comidas"),
        c("examen", "Consume gaseosas o jugos azucarados a diario", "Bebidas azucaradas"),
        c("examen", "Come fuera de casa la mayoría de los días", "Come fuera"),
        c("examen", "Come frituras y comida rápida varias veces por semana", "Frituras / comida rápida"),
        c("examen", "Come pocas frutas y verduras", "Pocas frutas y verduras"),
        c("examen", "Toma menos de 1 litro de agua al día", "Poca agua"),
        c("examen", "No realiza actividad física (sedentario)", "Sedentario"),
        c("examen", "Camina o hace ejercicio 3 veces por semana", "Ejercicio 3 veces/semana"),
        c("examen", "Duerme menos de 6 horas", "Duerme poco"),
        c("examen", "Come por ansiedad o estrés", "Come por ansiedad"),
        c("examen", "Sin alergias ni intolerancias alimentarias conocidas", "Sin alergias"),
        c("examen", "Intolerancia a la lactosa", "Intolerancia a la lactosa"),
    ),
    "indicaciones" to listOf(
        c("indicaciones", "Seguir el plan alimentario entregado", "Seguir el plan"),
        c("indicaciones", "Comer cada 3 a 4 horas, sin saltarse comidas", "Comer cada 3–4 h"),
        c("indicaciones", "Tomar 2 litros de agua al día", "2 litros de agua"),
        c("indicaciones", "Evitar gaseosas, jugos azucarados y bebidas energizantes", "Sin bebidas azucaradas"),
        c("indicaciones", "Reducir frituras, embutidos y comida rápida", "Menos frituras"),
        c("indicaciones", "Medio plato de verduras en el almuerzo y la cena", "Medio plato de verduras"),
        c("indicaciones", "Caminar 30 minutos al día, al menos 5 días a la semana", "Caminar 30 min"),
        c("indicaciones", "Dormir de 7 a 8 horas", "Dormir 7–8 h"),
        c("indicaciones", "Comer despacio y sin pantallas", "Comer despacio"),
        c("indicaciones", "Llevar un registro de lo que come hasta el próximo control", "Registro de comidas"),
        c("indicaciones", "Traer sus análisis de laboratorio al próximo control", "Traer análisis"),
        c("indicaciones", "Control en 15 días", "Control en 15 días"),
        c("indicaciones", "Control en 1 mes", "Control en 1 mes"),
    ),
)

/** FRECUENTES_NUTRICION de lib/cie10.ts: lo que se ve en un consultorio de nutrición. */
val FRECUENTES_NUTRICION: List<Pair<String, String>> = listOf(
    "E66.9" to "Obesidad, no especificada",
    "E66.0" to "Obesidad debida a exceso de calorías",
    "R63.5" to "Aumento anormal de peso",
    "R63.4" to "Pérdida anormal de peso",
    "E44.1" to "Desnutrición proteicocalórica leve",
    "E46.X" to "Desnutrición proteicocalórica, no especificada",
    "E11.9" to "Diabetes mellitus tipo 2, sin mención de complicación",
    "R73.0" to "Anormalidades en la prueba de tolerancia a la glucosa",
    "E78.5" to "Hiperlipidemia, no especificada",
    "E78.0" to "Hipercolesterolemia pura",
    "I10.X" to "Hipertensión esencial (primaria)",
    "K76.0" to "Degeneración grasa del hígado, no clasificada en otra parte",
    "K29.7" to "Gastritis, no especificada",
    "K59.0" to "Estreñimiento",
    "D50.9" to "Anemia por deficiencia de hierro, sin otra especificación",
    "Z71.3" to "Consulta para instrucción y vigilancia de la dieta",
)
