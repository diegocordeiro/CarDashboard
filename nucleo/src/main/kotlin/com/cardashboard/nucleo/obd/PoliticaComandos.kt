package com.cardashboard.nucleo.obd

class ComandoBloqueado(comando: String) : SecurityException("Comando bloqueado: $comando")

/** RNF-05: só consultas de leitura chegam ao carro. Tudo que não está aqui é bloqueado. */
object PoliticaComandos {
    private val at = setOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0", "ATI", "ATDPN", "ATRV", "ATAT1", "ATST64")
    private val modo01 = Regex("01([0-9A-F]{2}){1,6}")
    const val VIN = "0902"
    const val ETANOL_FABRICANTE = "220052"

    fun permitido(comando: String, carroParado: Boolean): Boolean = when {
        comando in at -> true
        comando == VIN -> true
        modo01.matches(comando) -> true
        comando == ETANOL_FABRICANTE -> carroParado
        else -> false
    }

    fun exigir(comando: String, carroParado: Boolean) {
        if (!permitido(comando, carroParado)) throw ComandoBloqueado(comando)
    }
}
