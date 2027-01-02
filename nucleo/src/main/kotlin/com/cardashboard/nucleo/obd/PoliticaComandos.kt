package com.cardashboard.nucleo.obd

class ComandoBloqueado(comando: String) : SecurityException("Comando bloqueado: $comando")

/** RNF-05: só consultas de leitura chegam ao carro. Tudo que não está aqui é bloqueado. */
object PoliticaComandos {
    private val at = setOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0", "ATI", "ATDPN", "ATRV", "ATAT1", "ATST64")
    private val modo01 = Regex("01([0-9A-F]{2}){1,6}")
    const val VIN = "0902"
    const val ETANOL_FABRICANTE = "220052"
    /** Manda as próximas perguntas só ao motor. Serve à busca da mistura (RF-15). */
    const val SO_MOTOR = "ATSH7E0"
    /** Volta ao endereço padrão, de que as leituras normais dependem. Por isso pode sempre. */
    const val TODOS_OS_MODULOS = "ATSH7DF"

    fun permitido(comando: String, carroParado: Boolean): Boolean = when {
        comando in at || comando == TODOS_OS_MODULOS -> true
        comando == VIN -> true
        modo01.matches(comando) -> true
        comando == ETANOL_FABRICANTE || comando == SO_MOTOR || comando in PerguntasMotor.fabricante -> carroParado
        else -> false
    }

    fun exigir(comando: String, carroParado: Boolean) {
        if (!permitido(comando, carroParado)) throw ComandoBloqueado(comando)
    }
}
