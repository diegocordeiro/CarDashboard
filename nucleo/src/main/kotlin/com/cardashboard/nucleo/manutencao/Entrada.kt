package com.cardashboard.nucleo.manutencao

/** O que o motorista digita, com ou sem ponto de milhar. */
object Entrada {
    /** "68.960", "68960" ou "68 960 km" são 68960. Hodômetro não tem casa decimal. */
    fun km(texto: String): Double? = texto.filter { it.isDigit() }.takeIf { it.isNotEmpty() && it.length <= 7 }?.toDouble()

    /** "1.234,56", "1234,56", "54.90" e "54" valem o que parecem. Um ponto seguido de três dígitos separa milhar. */
    fun reais(texto: String): Double? {
        val t = texto.replace("R$", "").filter { !it.isWhitespace() }
        val limpo = when {
            ',' in t -> t.replace(".", "").replace(',', '.')
            Regex("\\d{1,3}(\\.\\d{3})+").matches(t) -> t.replace(".", "")
            else -> t
        }
        return if (Regex("\\d{1,7}(\\.\\d{0,2})?").matches(limpo)) limpo.toDouble() else null
    }
}
