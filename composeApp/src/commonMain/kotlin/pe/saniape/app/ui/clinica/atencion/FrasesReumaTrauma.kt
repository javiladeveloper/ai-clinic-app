package pe.saniape.app.ui.clinica.atencion

import pe.saniape.app.data.staff.FraseFrecuenteApp

// ─────────────────────────────────────────────────────────────────────────────
// REUMATOLOGÍA Y TRAUMATOLOGÍA (07/12/2026, QA de FISIOSALUD) — GEMELO de la web
// (si cambia una, cambia la otra):
//   · lib/frases-clinicas.ts → FRASES_BASE.reuma / FRASES_BASE.trauma
//   · lib/cie10.ts → FRECUENTES_REUMATOLOGIA / FRECUENTES_TRAUMATOLOGIA, ejemploCie10
//   · lib/atencion-medica.ts → EXAMENES_FRECUENTES_REUMATOLOGIA / _TRAUMATOLOGIA
//
// «No creo que una articulación tenga dolor de garganta»: desde que toda
// especialidad médica se reconoce por el nombre, su consulta traía lo de
// medicina general. La variante la decide el servidor (`flags.variante`
// = "reuma" / "trauma", lib/atencion-app-servidor.ts); aprende en las mismas
// claves que medicina, solo cambia la base.
// ─────────────────────────────────────────────────────────────────────────────

private fun c(campo: String, texto: String, etiqueta: String = texto) =
    FraseFrecuenteApp(campo = campo, texto = texto, usos = 0, etiqueta = etiqueta)

/** EXAMEN_MEDICINA.beg de la web. */
private const val BEG = "Paciente en aparente buen estado general, lúcido, orientado en tiempo, espacio y persona"

/** Base de reumatología por campo ("motivo", "tiempo", "examen", "indicaciones"). */
internal val FRASES_BASE_REUMA: Map<String, List<FraseFrecuenteApp>> = mapOf(
    "motivo" to listOf(
        "Dolor en las articulaciones", "Hinchazón de articulaciones", "Rigidez por las mañanas", "Dolor en manos y muñecas",
        "Dolor de rodillas", "Dolor lumbar que mejora al moverse", "Dolor en todo el cuerpo", "Cansancio", "Manchas en la piel",
        "Sensibilidad al sol", "Ojos y boca secos", "Dedos que cambian de color con el frío", "Debilidad muscular",
        "Crisis de gota", "Control de artritis reumatoide", "Control de lupus", "Resultados de análisis",
    ).map { c("motivo", it) },
    "tiempo" to listOf(
        "Desde hoy", "1 semana", "2–3 semanas", "Más de 6 semanas", "3 meses", "6 meses", "Más de 1 año", "Varios años",
    ).map { c("tiempo", it) },
    "examen" to listOf(
        c("examen", BEG, "Buen estado general"),
        c("examen", "Articulaciones sin dolor ni inflamación a la palpación", "Sin artritis"),
        c("examen", "Sinovitis en metacarpofalángicas e interfalángicas proximales de ambas manos", "Sinovitis de manos"),
        c("examen", "Dolor a la compresión lateral de las metacarpofalángicas (squeeze test positivo)", "Squeeze test +"),
        c("examen", "Derrame articular en rodilla, signo del témpano positivo", "Derrame en rodilla"),
        c("examen", "Rango de movimiento articular conservado", "Movilidad conservada"),
        c("examen", "Limitación del movimiento articular por dolor", "Movilidad limitada"),
        c("examen", "Deformidades en manos: desviación cubital, dedos en cuello de cisne o en ojal", "Deformidades en manos"),
        c("examen", "Nódulos de Heberden y Bouchard", "Nódulos de Heberden"),
        c("examen", "Tofos en pabellones auriculares, codos o dedos", "Tofos"),
        c("examen", "Eritema malar en alas de mariposa", "Eritema malar"),
        c("examen", "Úlceras orales indoloras", "Úlceras orales"),
        c("examen", "Fenómeno de Raynaud en manos", "Raynaud"),
        c("examen", "Dolor a la palpación en los puntos sensibles de fibromialgia", "Puntos dolorosos"),
        c("examen", "Schober menor de 5 cm, con limitación de la columna lumbar", "Schober disminuido"),
        c("examen", "Fuerza muscular proximal 5/5 en las cuatro extremidades", "Fuerza conservada"),
    ),
    "indicaciones" to listOf(
        c("indicaciones", "Tomar la medicación de fondo todos los días, aunque se sienta bien; no suspenderla sin indicación", "No suspender el tratamiento"),
        c("indicaciones", "Metotrexato una vez por SEMANA, siempre el mismo día; ácido fólico como indica la receta", "Metotrexato semanal"),
        c("indicaciones", "No consumir alcohol mientras tome metotrexato", "Sin alcohol (metotrexato)"),
        c("indicaciones", "Protector solar todos los días y evitar el sol del mediodía", "Protección solar"),
        c("indicaciones", "Ejercicio suave todos los días: caminar, nadar o estiramientos", "Ejercicio suave"),
        c("indicaciones", "Calor local en las articulaciones rígidas por la mañana; frío si están hinchadas", "Calor / frío local"),
        c("indicaciones", "Evitar carnes rojas, vísceras, mariscos, alcohol y gaseosas (gota)", "Dieta para gota"),
        c("indicaciones", "Hacerse los análisis de control (hemograma, función hepática y renal) antes del próximo control", "Análisis de control"),
        c("indicaciones", "Traer sus análisis y radiografías al próximo control", "Traer resultados"),
        c("indicaciones", "Acudir antes del control si tiene fiebre, una infección, falta de aire o una articulación muy hinchada y caliente", "Signos de alarma (reuma)"),
        c("indicaciones", "Control en 1 mes", "Control en 1 mes"),
        c("indicaciones", "Control en 3 meses", "Control en 3 meses"),
    ),
)

/** Base de traumatología y ortopedia por campo. */
internal val FRASES_BASE_TRAUMA: Map<String, List<FraseFrecuenteApp>> = mapOf(
    "motivo" to listOf(
        "Dolor de rodilla", "Dolor de hombro", "Dolor lumbar", "Dolor cervical", "Dolor de cadera", "Dolor de tobillo o pie",
        "Dolor de muñeca o mano", "Esguince", "Caída o golpe", "Sospecha de fractura", "Control de fractura / yeso",
        "Lesión deportiva", "Hormigueo en las manos", "Dedo en gatillo", "Juanete", "Control posoperatorio", "Retiro de puntos",
    ).map { c("motivo", it) },
    "tiempo" to listOf(
        "Desde hoy", "1 día", "2–3 días", "1 semana", "2 semanas", "1 mes", "Más de 3 meses", "Tras una caída o golpe", "Tras la cirugía",
    ).map { c("tiempo", it) },
    "examen" to listOf(
        c("examen", "Sin deformidad, sin aumento de volumen ni equimosis", "Sin deformidad"),
        c("examen", "Aumento de volumen y equimosis en la zona afectada", "Edema y equimosis"),
        c("examen", "Dolor a la palpación en la zona referida", "Dolor a la palpación"),
        c("examen", "Rango de movimiento completo y sin dolor", "Movilidad completa"),
        c("examen", "Movilidad limitada por dolor", "Movilidad limitada"),
        c("examen", "Pulsos distales presentes, llenado capilar menor de 2 segundos, sensibilidad y movilidad distal conservadas", "Neurovascular distal normal"),
        c("examen", "Rodilla: cajón anterior y Lachman negativos", "Lachman negativo"),
        c("examen", "Rodilla: McMurray positivo", "McMurray +"),
        c("examen", "Hombro: Jobe y Neer positivos", "Jobe / Neer +"),
        c("examen", "Lasègue positivo a 45°", "Lasègue +"),
        c("examen", "Phalen y Tinel positivos", "Phalen / Tinel +"),
        c("examen", "Tobillo: dolor sobre el ligamento peroneoastragalino anterior, cajón anterior negativo", "Esguince lateral de tobillo"),
        c("examen", "Herida operatoria limpia, sin signos de infección", "Herida limpia"),
        c("examen", "Yeso o férula en buen estado, sin compromiso circulatorio", "Yeso en buen estado"),
    ),
    "indicaciones" to listOf(
        c("indicaciones", "Reposo relativo de la zona afectada", "Reposo relativo"),
        c("indicaciones", "Frío local 15–20 minutos, 3 a 4 veces al día, las primeras 48–72 horas", "Frío local"),
        c("indicaciones", "Mantener la extremidad elevada", "Elevar la extremidad"),
        c("indicaciones", "Vendaje compresivo; aflojarlo si los dedos se ponen fríos, morados o adormecidos", "Vendaje compresivo"),
        c("indicaciones", "No mojar el yeso ni meter objetos para rascarse", "Cuidado del yeso"),
        c("indicaciones", "Usar muletas sin apoyar el pie afectado", "Muletas sin apoyo"),
        c("indicaciones", "Iniciar fisioterapia según la indicación", "Fisioterapia"),
        c("indicaciones", "Curación de la herida cada 48 horas; mantenerla limpia y seca", "Curación de herida"),
        c("indicaciones", "Traer las radiografías al próximo control", "Traer radiografías"),
        c("indicaciones", "Acudir de inmediato si el dolor aumenta mucho, los dedos se ponen fríos, morados o adormecidos, o hay fiebre", "Signos de alarma (trauma)"),
        c("indicaciones", "Control en 1 semana", "Control en 1 semana"),
        c("indicaciones", "Control en 1 mes", "Control en 1 mes"),
    ),
)

/** FRECUENTES_REUMATOLOGIA de lib/cie10.ts: artritis, conectivopatías, cristales y artrosis. */
val FRECUENTES_REUMATOLOGIA: List<Pair<String, String>> = listOf(
    "M05.9" to "Artritis reumatoidea seropositiva, sin otra especificación",
    "M06.0" to "Artritis reumatoide seronegativa",
    "M06.9" to "Artritis reumatoide, no especificada",
    "M32.9" to "Lupus eritematoso sistémico, sin otra especificación",
    "M35.0" to "Síndrome seco [Sjögren]",
    "M34.9" to "Esclerosis sistémica, no especificada",
    "M33.9" to "Dermatopolimiositis, no especificada",
    "M35.3" to "Polimialgia reumática",
    "M45.X" to "Espondilitis anquilosante",
    "L40.5" to "Artropatía psoriásica (M07.0*-M07.3*, M09.0*)",
    "M10.9" to "Gota, no especificada",
    "M11.9" to "Artropatía por cristales, no especificada",
    "M13.9" to "Artritis, no especificada",
    "M15.9" to "Poliartrosis, no especificada",
    "M17.9" to "Gonartrosis, no especificada",
    "M79.7" to "Fibromialgia",
    "M81.9" to "Osteoporosis no especificada, sin fractura patológica",
    "I73.0" to "Síndrome de Raynaud",
    "M25.5" to "Dolor en articulación",
    "M35.9" to "Compromiso sistémico del tejido conjuntivo, no especificado",
)

/** FRECUENTES_TRAUMATOLOGIA de lib/cie10.ts: lesiones, fracturas, columna y artrosis. */
val FRECUENTES_TRAUMATOLOGIA: List<Pair<String, String>> = listOf(
    "M54.5" to "Lumbago no especificado",
    "M54.4" to "Lumbago con ciática",
    "M54.2" to "Cervicalgia",
    "M51.1" to "Trastornos de disco lumbar y otros, con radiculopatía (G55.1*) (+)",
    "M17.9" to "Gonartrosis, no especificada",
    "M16.9" to "Coxartrosis, no especificada",
    "M23.2" to "Trastorno de menisco debido a desgarro o lesión antigua",
    "S83.5" to "Esguinces y torceduras que comprometen el ligamento cruzado (anterior) (posterior) de la rodilla",
    "S93.4" to "Esguinces y torceduras del tobillo",
    "M75.1" to "Síndrome del manguito rotatorio",
    "M75.0" to "Capsulitis adhesiva del hombro",
    "M77.1" to "Epicondilitis lateral",
    "G56.0" to "Síndrome del túnel carpiano",
    "M65.3" to "Dedo en gatillo",
    "M76.6" to "Tendinitis aquiliana",
    "M72.2" to "Fibromatosis de la aponeurosis plantar",
    "M20.1" to "Hallux valgus (adquirido)",
    "M41.9" to "Escoliosis, no especificada",
    "S52.5" to "Fractura de la epífisis inferior del radio",
    "S82.6" to "Fractura del maléolo externo",
    "S72.0" to "Fractura del cuello de fémur",
    "Z09.4" to "Examen de seguimiento consecutivo a tratamiento de fractura",
)

/** EXAMENES_FRECUENTES_REUMATOLOGIA de lib/atencion-medica.ts. */
val EXAMENES_FRECUENTES_REUMATOLOGIA = listOf(
    "Factor reumatoide", "Anti-CCP (anticuerpos antipéptido citrulinado)", "Anticuerpos antinucleares (ANA)", "Anti-DNA de doble cadena",
    "Velocidad de sedimentación globular (VSG)", "Proteína C reactiva", "Complemento C3 y C4", "Ácido úrico",
    "Hemograma completo", "Perfil hepático", "Perfil renal (urea, creatinina)", "Examen completo de orina",
    "HLA-B27", "Radiografía de manos y pies", "Densitometría ósea",
)

/** EXAMENES_FRECUENTES_TRAUMATOLOGIA de lib/atencion-medica.ts. */
val EXAMENES_FRECUENTES_TRAUMATOLOGIA = listOf(
    "Radiografía de la zona afectada (2 incidencias)", "Radiografía de rodilla", "Radiografía de columna lumbosacra",
    "Radiografía de hombro", "Radiografía de tobillo", "Resonancia magnética de rodilla", "Resonancia magnética de columna lumbar",
    "Resonancia magnética de hombro", "Tomografía de la zona afectada", "Ecografía de partes blandas", "Electromiografía",
    "Densitometría ósea", "Hemograma completo", "Riesgo quirúrgico",
)
