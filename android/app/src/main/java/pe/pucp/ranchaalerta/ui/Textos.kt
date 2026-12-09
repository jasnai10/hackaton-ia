package pe.pucp.ranchaalerta.ui

/**
 * Textos de la app en español y quechua.
 * El quechua está en una variedad general: DEBE revisarlo un hablante nativo de Áncash antes de usarlo con agricultores.
 */
enum class Idioma { ES, QU }

class Tx(private val lang: Idioma) {
    private fun t(es: String, qu: String) = if (lang == Idioma.ES) es else qu

    // General
    val titulo = "Rancha Alerta"
    val subtitulo get() = t("Pronóstico para tu chakra", "Chakraykipaq willakuy")
    val espanol = "Español"
    val quechua = "Runasimi"
    val idioma get() = t("Idioma", "Simi")

    // Tutorial
    val tutSaltar get() = t("Saltar", "Saqiy")
    val tutSiguiente get() = t("Siguiente", "Qatiq")
    val tutEmpezar get() = t("Empezar", "Qallariy")
    val tut1Tit get() = t("Elige tu chakra", "Chakraykita akllay")
    val tut1 get() = t("Toca en el mapa el lugar de tu chakra, o elige tu pueblo de la lista.",
        "Mapapi chakrayki kaqman llapiy, utaq llaqtaykita akllay.")
    val tut2Tit get() = t("Mira el color", "Llimpita qhaway")
    val tut2 get() = t("El color te dice el riesgo de rancha en tu papa:", "Llimpiqa papaykipi rancha manchakuyta willasunki:")
    /** (color, significado) en el mismo orden que los niveles: bajo, medio, alto. */
    val tut2Colores get() = listOf(
        t("Verde", "Q'omer") to t("Tranquilo", "Ama llakikuychu"),
        t("Amarillo", "Q'illu") to t("Atención", "Allinta qhaway"),
        t("Rojo", "Puka") to t("Peligro de rancha", "Rancha manchakuy"),
    )
    val tut3Tit get() = t("La mejor hora", "Aswan allin pacha")
    val tut3 get() = t("Te decimos qué día y a qué hora el clima está bien para aplicar tu producto.",
        "Ima p'unchaw, ima pachapi hampiykita churanaykipaq allin kasqanta willayku.")
    val tut4Tit get() = t("Escucha y cambia el idioma", "Uyariy, simita tikray")
    val tut4 get() = t("Toca el parlante para escuchar el mensaje. Arriba puedes cambiar a español o runasimi.",
        "Willakuyta uyarinaykipaq parlanteta llapiy. Hanaqpi kastilla simiman utaq runasimiman tikrayta atinki.")

    // Inicio
    val tocaMapa get() = t("Toca tu chakra en el mapa", "Mapapi chakraykita llapiy")
    val oElige get() = t("o elige tu pueblo:", "utaq llaqtaykita akllay:")
    val tuPueblo get() = t("Elige tu pueblo", "Llaqtaykita akllay")
    val verCapa get() = t("¿Qué quieres ver en el mapa?", "¿Imatataq mapapi qhawayta munanki?")
    val miUbicacion get() = t("Estoy en mi chakra", "Chakraypim kachkani")
    val fueraZona get() = t("Ese lugar está fuera de la zona del pronóstico", "Chay kitiqa manam willakuypa ukhunpichu")
    val calculando get() = t("Calculando el pronóstico de tu zona…", "Kitikipa willakuyninta yupachkayku…")
    val calculandoNota get() = t("La primera vez tarda 1 a 3 minutos.", "Ñawpaq kutipi 1-3 minututam unan.")
    val descargando get() = t("Descargando el pronóstico del día…", "Kunan p'unchawpa willakuyninta apamuchkayku…")
    val errorRed get() = t("No hay internet. Puedes ver un ejemplo con datos guardados.", "Mana internet kanchu. Waqaychasqa willakuywan qhawayta atinki.")
    val verEjemplo get() = t("Ver ejemplo", "Qhawariy")
    val reintentar get() = t("Reintentar", "Huk kutita")
    val ejemplo get() = t("Ejemplo con datos de", "Kay p'unchawpa willakuynin:")
    val volverHoy get() = t("Volver a hoy", "Kunanman kutiy")
    val escuchar get() = t("Escuchar", "Uyariy")

    // Capas del mapa
    val capaRancha get() = t("Rancha", "Rancha")
    val capaTemp get() = t("Frío/calor", "Chiri/Q'oñi")
    val capaHumedad get() = t("Humedad", "Hoqoq")
    val capaViento get() = t("Viento", "Wayra")
    val modelo3km get() = t("Detalle 3 km", "3 km")
    val gfs27km get() = t("Global 27 km", "27 km")
    val leyRancha get() = t("Horas muy húmedas en 24 h", "24 horapi hoqoq horakuna")

    // Mensajes
    val nivelBajo get() = t("Tranquilo", "Ama llakikuychu")
    val nivelMedio get() = t("Atención", "Allinta qhaway")
    val nivelAlto get() = t("Peligro", "Manchakuy")
    fun cabeceraRiesgo(dia: String) = t("Viene humedad que favorece la rancha desde el $dia",
        "$dia p'unchawmanta rancha yapakunanpaq hoqoq hamuchkan")
    val cabeceraBajo get() = t("Pocas condiciones para la rancha en estos días", "Kay p'unchawkunaqa ranchapaq pisi")
    fun mejorHora(txt: String) = t("Mejor momento para aplicar: $txt", "Hampichinapaq aswan allin pacha: $txt")
    val sinVentana get() = t("No hay una buena hora para aplicar antes de la humedad. Revisa tu cultivo y consulta a tu técnico.",
        "Manam kanchu allin pacha hampichinapaq. Chakraykita qhaway, técnicoykita tapukuy.")
    val sinNecesidad get() = t("Por el clima, no hace falta aplicar todavía. Sigue mirando tu cultivo.",
        "Manaraqmi hampichinaykichu. Chakraykita qhawallay.")
    val vientoLimite get() = t("(el viento puede estar fuerte: mira en tu chakra)", "(wayra kallpasapa kanman: chakraykipi qhaway)")
    val antesDeAplicar get() = t("Antes de aplicar: lee la etiqueta del producto y mira el viento en tu chakra. Esta app te ayuda, no reemplaza a tu técnico.",
        "Manaraq hampichichkaspa: hampipa willakuyninta ñawinchay, wayrata qhaway. Kay app yanapasunki, manam técnicoykiq rantinchu.")
    val tresDias get() = t("Tus próximos días", "Hamuq p'unchawkuna")
    val horasHumedas get() = t("h húmedas", "hoqoq hora")
    val ventanasTit get() = t("Horas buenas para aplicar", "Hampichinapaq allin horakuna")
    val ningunaVentana get() = t("No hay horas con viento suave y sin lluvia.", "Manam kanchu llamp'u wayrayuq, mana parayuq horakuna.")
    val sinLluvia get() = t("Sin dato de lluvia: revisa el cielo antes de aplicar.", "Mana para willakuy kanchu: manaraq hampichichkaspa hanaq pachata qhaway.")

    // Más información
    val verMas get() = t("Ver más detalles", "Astawan qhaway")
    val verMenos get() = t("Ocultar detalles", "Pakay")
    val confianza get() = t("¿Qué tan seguro es?", "¿Hayk'a cheqaqmi?")
    fun confNivel(n: Int) = when (n) { 0 -> t("Bastante seguro", "Cheqaqmi"); 1 -> t("Medianamente seguro", "Chawpi cheqaq"); else -> t("Poco seguro", "Pisi cheqaq") }
    fun errorTipico(t_: String, rh: String, v: String) = t("Error típico: ±$t_ °C, ±$rh % de humedad, ±$v km/h de viento.",
        "Pantay: ±$t_ °C, ±$rh % hoqoq, ±$v km/h wayra.")
    val avisoOod get() = t("El clima de estos días es distinto al que conoce el modelo (año de El Niño). Toma los datos con más cuidado.",
        "Kay p'unchawkunapa pachan modelopa yachasqanmanta hukniray (El Niño wata). Allinta qhaway.")
    val compTit get() = t("Tu chakra: detalle 3 km vs pronóstico global", "Chakrayki: 3 km, 27 km-wan")
    val compMin get() = t("Temperatura mínima", "Aswan chiri")
    val compHum get() = t("Horas muy húmedas", "Hoqoq horakuna")
    val compViento get() = t("Viento promedio", "Wayra")
    val compNota get() = t("Próximas 24 horas. El pronóstico global da casi lo mismo a todo el valle; el modelo de 3 km distingue tu ladera.",
        "Hamuq 24 hora. 27 km willakuyqa llapan wayqupaq kaqllatam nin; 3 km modeloqa qhatayki riqsin.")
    val horaPorHora get() = t("Hora por hora", "Sapa hora")
    val comoFunciona get() = t("Cómo funciona", "Imaynatam llamk'an")
    val comoFuncionaTxt get() = t("El pronóstico global del clima (27 km) entra a un modelo de inteligencia artificial de la Hackathon IA PUCP 2026, que corre en tu celular y lo convierte en detalle de 3 km. Con esa humedad, temperatura y viento se calcula si vienen condiciones favorables para la rancha y las mejores horas para aplicar. Es una ayuda meteorológica, no un diagnóstico.",
        "Pachapa 27 km willakuynin huk yuyaysapa modelomanmi yaykun (Hackathon IA PUCP 2026), celularniykipi llamk'an, 3 km-man tikran. Chay hoqoqwan, chiriwan, wayrawan rancha hamuptin, hampichinapaq allin horakunatapas yupan. Yanapakuymi, manam onqoy tariychu.")
    val verTutorial get() = t("Ver tutorial otra vez", "Yachachikuyta huk kutita qhaway")
    val modelo get() = t("Modelo", "Modelo")

    val ningunDia get() = t("Aún no hay días completos para evaluar.", "Manaraqmi kanchu hunt'a p'unchawkuna.")
    val dias = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")
}
