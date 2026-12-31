package com.cardashboard.nucleo.obd

/** Interpreta o texto que o ELM327 devolve. */
object RespostaElm {
    private val hex = Regex("[0-9A-F]+")

    private fun linhas(bruto: String) = bruto.uppercase()
        .replace("SEARCHING...", "\r").replace(">", "\r")
        .split('\r', '\n').map { it.replace(" ", "").trim('\u0000') }.filter { it.isNotEmpty() }

    /** Bytes de dados depois do cabeçalho (ex.: 41 0C), ou nulo se não houver resposta válida. */
    fun dados(comando: String, bruto: String, tamanho: Int): IntArray? = todos(comando, bruto, tamanho).firstOrNull()

    /** Uma resposta por módulo do carro: motor e câmbio podem responder à mesma consulta. */
    fun todos(comando: String, bruto: String, tamanho: Int): List<IntArray> {
        val modo = comando.substring(0, 2).toInt(16) + 0x40
        val cabecalho = "%02X".format(modo) + comando.substring(2)
        return linhas(bruto).mapNotNull { l ->
            if (!hex.matches(l) || l.length % 2 != 0 || !l.startsWith(cabecalho)) return@mapNotNull null
            val corpo = l.substring(cabecalho.length)
            if (corpo.length < tamanho * 2) null else IntArray(tamanho) { corpo.substring(it * 2, it * 2 + 2).toInt(16) }
        }
    }

    /** Chassi em resposta CAN de várias linhas: "0:490201..", "1:..", "2:..". */
    fun vin(bruto: String): String? {
        val corpo = linhas(bruto).filter { it.length > 2 && it[1] == ':' }.sortedBy { it[0] }
            .joinToString("") { it.substring(2) }
        val i = corpo.indexOf("490201")
        if (i < 0 || corpo.length < i + 40) return null
        val h = corpo.substring(i + 6, i + 40)
        if (!hex.matches(h)) return null
        val vin = h.chunked(2).map { it.toInt(16).toChar() }.joinToString("")
        return vin.takeIf { v -> v.all { it.isLetterOrDigit() } }
    }

    fun tensao(bruto: String): Double? = Regex("(\\d{1,2}\\.\\d)V?").find(bruto)?.groupValues?.get(1)?.toDouble()
}
