package com.monso.launcher.assistant

/**
 * Otras formas de decir lo mismo, llevadas a la forma de siempre para que se hagan al momento, sin modelo:
 * «¿me pones una alarma a las 7?» → «pon una alarma a las 7», «quiero hablar con Laura» → «llama a laura»,
 * «más volumen» → «sube el volumen», «pásala» → «siguiente cancion».
 *
 * Trabaja sobre la frase ya normalizada (minúsculas, sin acentos ni signos ni muletillas) y solo cambia el
 * principio de la frase o la frase entera: lo que va detrás (el texto de un mensaje, un nombre, una hora) se
 * queda tal cual.
 */
object Paraphrase {

    /** Infinitivo, imperativo, presente (tú) y subjuntivo (tú) de los verbos de las órdenes. */
    private class Verb(val inf: String, val imp: String, val pres: String, val subj: String)

    private val VERBS = listOf(
        Verb("poner", "pon", "pones", "pongas"), Verb("encender", "enciende", "enciendes", "enciendas"),
        Verb("apagar", "apaga", "apagas", "apagues"), Verb("subir", "sube", "subes", "subas"),
        Verb("bajar", "baja", "bajas", "bajes"), Verb("abrir", "abre", "abres", "abras"),
        Verb("llamar", "llama", "llamas", "llames"), Verb("quitar", "quita", "quitas", "quites"),
        Verb("activar", "activa", "activas", "actives"), Verb("desactivar", "desactiva", "desactivas", "desactives"),
        Verb("mandar", "manda", "mandas", "mandes"), Verb("enviar", "envia", "envias", "envies"),
        Verb("escribir", "escribe", "escribes", "escribas"), Verb("buscar", "busca", "buscas", "busques"),
        Verb("reproducir", "reproduce", "reproduces", "reproduzcas"), Verb("parar", "para", "paras", "pares"),
        Verb("pausar", "pausa", "pausas", "pauses"), Verb("conectar", "conecta", "conectas", "conectes"),
        Verb("desconectar", "desconecta", "desconectas", "desconectes"), Verb("cambiar", "cambia", "cambias", "cambies"),
        Verb("hacer", "haz", "haces", "hagas"), Verb("decir", "di", "dices", "digas"), Verb("leer", "lee", "lees", "leas"),
        Verb("programar", "programa", "programas", "programes"), Verb("crear", "crea", "creas", "crees"),
        Verb("silenciar", "silencia", "silencias", "silencies"), Verb("bloquear", "bloquea", "bloqueas", "bloquees"),
        Verb("despertar", "despierta", "despiertas", "despiertes"), Verb("avisar", "avisa", "avisas", "avises"),
        Verb("contestar", "contesta", "contestas", "contestes"), Verb("responder", "responde", "respondes", "respondas"),
        Verb("pasar", "pasa", "pasas", "pases"), Verb("llevar", "lleva", "llevas", "lleves"),
        Verb("anadir", "anade", "anades", "anadas"), Verb("apuntar", "apunta", "apuntas", "apuntes"),
        Verb("ensenar", "ensena", "ensenas", "ensenes"), Verb("mostrar", "muestra", "muestras", "muestres"),
        Verb("marcar", "marca", "marcas", "marques"), Verb("telefonear", "telefonea", "telefoneas", "telefonees"),
        Verb("sacar", "saca", "sacas", "saques"), Verb("continuar", "continua", "continuas", "continues"),
        Verb("reanudar", "reanuda", "reanudas", "reanudes"), Verb("saltar", "salta", "saltas", "saltes"),
        Verb("preguntar", "pregunta", "preguntas", "preguntes"), Verb("dar", "da", "das", "des"),
    )

    /** Con «me» delante o detrás, estos verbos lo llevan pegado («dime», «despiértame», «léeme»). */
    private val KEEP_ME = setOf("di", "despierta", "lee", "ensena", "muestra")

    /** Con estos, el «me» pegado sobra para entender la orden («enciéndeme la linterna» → «enciende la linterna»). */
    private val DROP_ME = setOf(
        "enciende", "apaga", "sube", "baja", "quita", "activa", "desactiva", "abre", "conecta", "desconecta", "silencia",
        "haz", "pasa", "pausa", "reproduce", "cambia", "crea", "programa", "saca",
    )

    /** Con «le», estos lo llevan pegado («dile a Laura que…», «mándale…»). */
    private val KEEP_LE = setOf("di", "manda", "escribe", "envia", "avisa", "contesta", "responde", "pregunta")

    private fun attach(imp: String, clitic: String?): String = when (clitic) {
        "me" -> if (imp in KEEP_ME) imp + "me" else imp
        "le" -> if (imp in KEEP_LE) imp + "le" else imp
        else -> imp
    }

    /** El imperativo de una palabra que sea una forma de un verbo de las órdenes (con su «me»/«le» pegado), o null. */
    private fun imperative(word: String, clitic: String?): String? {
        for (v in VERBS) {
            if (word == v.pres || word == v.subj) return attach(v.imp, clitic)
            if (word == v.inf) return attach(v.imp, clitic)
            for (c in listOf("me", "le", "lo", "la", "nos")) {
                if (word == v.inf + c) return attach(v.imp, if (c == "lo" || c == "la" || c == "nos") clitic else c)
            }
        }
        return null
    }

    private val POLITE_END = Regex("\\s+(?:por favor|porfa|porfi|porfavor|anda|gracias|si puedes|cuando puedas|ya|un momento)$")

    /** «¿Me puedes…?», «haz el favor de…», «quiero que…», «necesito…» y el verbo detrás. */
    private val WRAPPER = Regex(
        "^(?:(me|le|te) )?(?:puedes|podrias|quieres|te importaria|te importa|serias tan amable de|haz el favor de|hazme el favor de|me haces el favor de|" +
            "quiero que|quisiera que|necesito que|me gustaria que|necesitaria que)\\s+(?:(me|le) )?(\\S+)(.*)$",
    )

    /** «Quiero llamar a…», «necesito poner…»: el infinitivo detrás (y algunos que cambian: «quiero escuchar…»). */
    private val WANT = Regex("^(?:quiero|quisiera|me gustaria|necesito|necesitaria)\\s+(\\S+)(.*)$")

    /** «¿Me enciendes…?», «¿le dices a…?», «¿pones…?»: el verbo en presente al principio. */
    private val PRESENT = Regex("^(?:(me|le) )?(\\S+)(.*)$")

    /** Frases enteras o principios de frase que se dicen de otra forma. Se prueban en orden. */
    private val SYNONYMS: List<Pair<Regex, String>> = listOf(
        // Linterna
        // «Enciende la linterna, que no veo»: la explicación de detrás sobra.
        "^(enciende la linterna|sube el volumen|baja el volumen|sube el brillo|baja el brillo|pon el movil en silencio) que .+$" to "$1",
        // «Dime cuánta batería tengo», «dime qué tiempo hace»: la pregunta de detrás.
        "^dime (que tiempo|cuanta bateria|que hora|que dia|que tengo|si va a llover|si llueve|como esta el tiempo)(.*)$" to "$1$2",
        "^(?:dame luz|da luz|luz|pon (?:la )?luz|enciende (?:la )?luz(?: del (?:movil|telefono))?|(?:la )?linterna on)$" to "enciende la linterna",
        "^(?:apaga (?:la )?luz(?: del (?:movil|telefono))?|(?:la )?linterna off)$" to "apaga la linterna",
        // Interruptores con «on»/«off»
        "^(?:el |la )?(wifi|wi fi|bluetooth|datos|gps|ubicacion|modo avion|modo oscuro) on$" to "enciende el $1",
        "^(?:el |la )?(wifi|wi fi|bluetooth|datos|gps|ubicacion|modo avion|modo oscuro) off$" to "apaga el $1",
        "^desconectate del (wifi|bluetooth)$" to "apaga el $1",
        "^conectate al (wifi|bluetooth)$" to "enciende el $1",
        // Sonido
        "^(?:ponlo|ponle|pon el movil|pon el telefono|dejalo) en silencio$" to "pon el movil en silencio",
        "^(?:ponlo|pon el movil|pon el telefono|dejalo) en (?:modo )?vibracion$" to "pon el movil en vibracion",
        "^(?:quitale el silencio(?: al (?:movil|telefono))?|ponle sonido|activa el sonido|quita el modo silencio)$" to "quita el silencio",
        // Volumen
        "^(?:mas volumen|sube(?:le)? un poco(?: el volumen)?|sube un poco el volumen|subele(?: el volumen)?|subele mas|" +
            "pon el volumen mas alto|pon(?:lo|le) mas alto|volumen mas alto|mas alto|que se oiga mas(?: alto)?)$" to "sube el volumen",
        "^(?:menos volumen|baja(?:le)? un poco(?: el volumen)?|baja un poco el volumen|bajale(?: el volumen)?|bajale mas|" +
            "pon el volumen mas bajo|pon(?:lo|le) mas bajo|volumen mas bajo|mas bajo|que se oiga menos)$" to "baja el volumen",
        "^(?:sube|pon) el volumen a tope$" to "volumen al maximo",
        "^(sube|baja) el (volumen|brillo) un poco$" to "$1 el $2",
        "^(?:quiero|necesito) (?:el|la) (brillo|volumen) (al|a) (.+)$" to "pon el $1 $2 $3",
        // Brillo
        "^(?:mas brillo|pon mas brillo|sube un poco el brillo|pon la pantalla mas clara|mas luz en la pantalla|aumenta el brillo un poco)$" to "sube el brillo",
        "^(?:menos brillo|pon menos brillo|baja un poco el brillo|pon la pantalla mas oscura)$" to "baja el brillo",
        // Música
        "^(?:baja(?:le)?(?: un poco)? la musica|pon la musica mas baja|musica mas baja)$" to "baja el volumen",
        "^(?:sube(?:le)?(?: un poco)? la musica|pon la musica mas alta|musica mas alta)$" to "sube el volumen",
        "^(?:quiero escuchar musica|ponme musica|pon un poco de musica|ponme algo de musica|pon algo de musica|quiero musica|musica)$" to "pon musica",
        "^(?:reanuda|reanudala|continua|reanuda la musica|continua la musica|continua con la musica|sigue con la musica|dale al play|play|pon la musica otra vez)$" to "pon musica",
        "^(?:pasa a la siguiente(?: cancion)?|quita esta cancion|pasa(?: la)? cancion|pasala|pasa esta|salta(?:la)?|salta(?: esta| la)? cancion|otra cancion|cambia de cancion|cambia la cancion|la siguiente|pon la siguiente|siguiente tema)$" to "siguiente cancion",
        "^(?:vuelve a la cancion anterior|la anterior|pon la anterior|vuelve a la anterior|la de antes)$" to "cancion anterior",
        "^(?:quita la musica|deten la musica|para la cancion|apaga la musica|calla la musica|pausa la cancion|pausala|para la musica ya)$" to "para la musica",
        "^quiero escuchar (?:a |algo de |musica de |canciones de )?(.+)$" to "pon algo de $1",
        // Alarmas
        "^(?:pon|ponme|programa|activa|configura)(?: el| un)? despertador (.+)$" to "pon una alarma $1",
        "^(?:quiero|necesito|tengo que) (?:despertarme|levantarme) (.+)$" to "despiertame $1",
        "^levantame (.+)$" to "despiertame $1",
        "^(?:quiero|necesito|quisiera)(?: poner)? una alarma (.+)$" to "pon una alarma $1",
        "^avisame a las (.+)$" to "pon una alarma a las $1",
        // Temporizadores
        "^(?:avisame|avisa) (?:en|dentro de) (.+)$" to "pon un temporizador de $1",
        "^cuenta (?:atras )?(?:de )?(\\d.*|un .*|una .*|media .*|diez .*|cinco .*|tres .*|dos .*|quince .*|veinte .*)$" to "pon un temporizador de $1",
        "^(?:pon|ponme)(?: un)? (?:timer|cronometro|cuenta atras)(?: de| para)? (.+)$" to "pon un temporizador de $1",
        "^(?:quiero|necesito)(?: poner)? un temporizador (?:de )?(.+)$" to "pon un temporizador de $1",
        // Llamadas
        "^(?:telefonea|telefoneale|marca|marcale|llamale|llamala|llamalo|dale un toque|da un toque|dale una llamada|haz una llamada|hazle una llamada|hazme una llamada) a (.+)$" to "llama a $1",
        "^llama al (.+)$" to "llama a $1",
        "^(?:ponme con|pon con|quiero hablar con|necesito hablar con|habla con|comunicame con|llama para hablar con) (.+)$" to "llama a $1",
        // Mensajes
        "^(?:avisa|avisale) a (\\S+(?: \\S+)?) de que (.+)$" to "dile a $1 que $2",
        "^(?:contesta|contestale|responde|respondele) a (\\S+(?: \\S+)?) que (.+)$" to "dile a $1 que $2",
        "^(escribe|escribele|manda|mandale|envia|enviale)( un (?:mensaje|whatsapp|wasap|sms))? a (\\S+(?: \\S+)?) poniendo(?: que)? (.+)$" to "$1$2 a $3 diciendo $4",
        "^(?:manda|mandale|envia|enviale)( un (?:mensaje|whatsapp|wasap|sms))? a (\\S+(?: \\S+)?) que (.+)$" to "mandale$1 a $2 que $3",
        // El tiempo
        "^(?:hace (?:frio|calor|sol|bueno|malo)(?: fuera| hoy)?|que tal el tiempo|que tal el dia|que tal (?:hace|esta) el dia|como esta el tiempo|como esta el dia|" +
            "dime el tiempo|que dice el tiempo|el tiempo de hoy|prevision(?: del tiempo)?(?: de hoy)?|va a hacer (?:frio|calor|sol|bueno|malo)(?: hoy)?)$" to "que tiempo hace",
        "^(?:que tiempo hara manana|hara (?:frio|calor|sol|bueno) manana|va a hacer (?:frio|calor|sol|bueno|malo) manana|como estara el tiempo manana|prevision(?: del tiempo)? (?:de|para) manana|el tiempo de manana|que tal manana)$" to "que tiempo va a hacer manana",
        "^(?:lloverá|llovera|llueve) (?:hoy|ahora)$" to "va a llover hoy",
        "^(?:necesito|hace falta|me llevo) (?:chaqueta|abrigo|paraguas|chubasquero)(?: hoy)?$" to "necesito paraguas",
        // Batería
        "^(?:como voy de bateria|como ando de bateria|porcentaje de bateria|tengo bateria|cuanto me queda de bateria|me queda bateria|" +
            "cuanta bateria tiene el movil|cuanta bateria le queda|que porcentaje de bateria tengo|nivel de la bateria)$" to "cuanta bateria me queda",
        // Rutas
        "^(?:quiero ir|necesito ir|como se va|como se llega|llevame hasta) (a|al|hasta) (.+)$" to "llevame $1 $2",
        // Capturas
        "^(?:haz|hazme|saca|sacame) un pantallazo$" to "haz una captura",
        // Concentración y objetivos
        "^(?:activa|empieza|pon|inicia|ponme) (?:la )?concentracion(?: (.+))?$" to "activa el modo concentracion $1",
        "^(?:quita|termina|acaba|para|desactiva) (?:la )?concentracion$" to "termina el modo concentracion",
        "^(?:apuntame|anademe|ponme|apunta|anade|mete) en (?:los |mis )?objetivos (.+)$" to "anade a mis objetivos $1",
        // Abrir apps
        "^(?:entra en|ve a|vete a|arranca|abreme|quiero abrir|abrir|lanzame) (?:la app |la aplicacion )?(.+)$" to "abre $1",
    ).map { (rx, out) -> Regex(rx) to out }

    /** La forma de siempre de [q] (normalizada y sin muletillas); si no es una forma conocida, [q] tal cual. */
    fun canonical(q: String): String {
        var s = q.trim()
        repeat(5) {
            val next = step(s)
            if (next == s) return s
            s = next
        }
        return s
    }

    private fun step(s: String): String {
        POLITE_END.find(s)?.let { return s.substring(0, it.range.first).trim() }
        WRAPPER.find(s)?.let { m ->
            val clitic = m.groupValues[2].ifEmpty { m.groupValues[1] }.takeIf { it == "me" || it == "le" }
            imperative(m.groupValues[3], clitic)?.let { return (it + m.groupValues[4]).trim() }
        }
        WANT.find(s)?.let { m ->
            val verb = m.groupValues[1]
            val rest = m.groupValues[2]
            // «Quiero escuchar X» y «quiero ir a X» los cogen los sinónimos; «quiero una alarma…», también.
            if (verb != "escuchar" && verb != "ir") imperative(verb, null)?.let { return (it + rest).trim() }
        }
        // «Enciéndeme la linterna», «súbeme el volumen»: el «me» sobra (salvo en «dime», «despiértame»…).
        Regex("^(\\S+)me\\b(.*)$").find(s)?.let { m ->
            val imp = m.groupValues[1]
            if (imp in DROP_ME) return (imp + m.groupValues[2]).trim()
        }
        PRESENT.find(s)?.let { m ->
            val clitic = m.groupValues[1].ifEmpty { null }
            val word = m.groupValues[2]
            // Solo el presente (tú) y el infinitivo: el imperativo ya está bien, y «me»/«le» sueltos delante de otra cosa no.
            val verb = VERBS.firstOrNull { word == it.pres || word == it.inf || VERBS_INF_CLITIC(it, word) }
            if (verb != null) imperative(word, clitic)?.let { return (it + m.groupValues[3]).trim() }
        }
        for ((rx, out) in SYNONYMS) {
            val m = rx.find(s) ?: continue
            var result = out
            for (i in m.groupValues.indices.reversed()) result = result.replace("\$" + i, m.groupValues[i])
            return result.replace(Regex("\\s+"), " ").trim()
        }
        return s
    }

    @Suppress("FunctionName")
    private fun VERBS_INF_CLITIC(v: Verb, word: String): Boolean = listOf("me", "le").any { word == v.inf + it }
}
