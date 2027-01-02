package com.cardashboard.nucleo.obd

import java.io.IOException

/** Canal de texto com o leitor: Bluetooth no celular, simulador nos testes. */
interface Canal {
    @Throws(IOException::class)
    fun perguntar(comando: String): String

    /** Com prazo curto: se o leitor não terminar, interrompe e devolve nulo. Falha só se ele não voltar a ficar pronto. */
    @Throws(IOException::class)
    fun perguntar(comando: String, limiteMs: Long): String? = perguntar(comando)
}

/** O que veio de uma pergunta feita só ao motor. */
sealed interface RespostaMotor {
    data class Texto(val bruto: String) : RespostaMotor
    /** O carro não está parado, e a pergunta não foi feita. */
    data object Andando : RespostaMotor
    data object Demorou : RespostaMotor
    /** O leitor não sabe mandar perguntas a um módulo só, ou voltar atrás. */
    data object LeitorRecusou : RespostaMotor
}

class ClienteElm(private val canal: Canal) {
    /** Começa falso: consultas restritas exigem prova de que o carro está parado. */
    var carroParado = false
        private set

    fun enviar(comando: String): String {
        PoliticaComandos.exigir(comando, carroParado)
        return canal.perguntar(comando)
    }

    /** Como [enviar], com prazo curto. Nulo se o leitor precisou ser interrompido. */
    private fun enviar(comando: String, limiteMs: Long): String? {
        PoliticaComandos.exigir(comando, carroParado)
        return canal.perguntar(comando, limiteMs)
    }

    fun iniciar(): String {
        enviar("ATZ")
        listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATAT1", "ATSP0").forEach { enviar(it) }
        return enviar("ATI").trim()
    }

    fun ler(pid: Pid): Double? {
        val v = pid.valor(enviar(pid.comando))
        if (pid == Pid.VELOCIDADE) carroParado = v == 0.0
        return v
    }

    /** PIDs que o carro declara nas consultas 0100, 0120, 0140..., somando todos os módulos que respondem. */
    fun declarados(): Set<Int> {
        val achados = sortedSetOf<Int>()
        var base = 0
        while (base <= 0xA0) {
            val cmd = "01%02X".format(base)
            val modulos = RespostaElm.todos(cmd, enviar(cmd), 4)
            for (d in modulos) for (i in 0 until 32) if (d[i / 8] and (0x80 shr (i % 8)) != 0) achados += base + i + 1
            if (base + 0x20 !in achados) break
            base += 0x20
        }
        return achados
    }

    fun vin(): String? = RespostaElm.vin(enviar(PoliticaComandos.VIN))

    fun tensao(): Double? = RespostaElm.tensao(enviar("ATRV"))

    /** Há quanto tempo o motor está ligado. Nulo se o carro não informar. */
    fun motorLigadoHaMs(): Long? = RespostaElm.dados("011F", enviar("011F"), 2)?.let { (it[0] * 256 + it[1]) * 1000L }

    /** A rede do carro, no número do ELM327. Nulo se o leitor não souber dizer. */
    fun rede(): Char? = enviar("ATDPN").uppercase().filter { it.isLetterOrDigit() }.removePrefix("A").singleOrNull()

    /**
     * Pergunta só ao motor, com o carro parado (RF-15). As leituras normais vão para todos os módulos: o endereço
     * padrão volta antes de qualquer outra coisa. Um leitor que não confirma a volta é reiniciado e não serve para isto.
     */
    fun perguntarAoMotor(comando: String, limiteMs: Long): RespostaMotor {
        if (ler(Pid.VELOCIDADE) != 0.0) return RespostaMotor.Andando // a última leitura normal pode ter até 1 s
        PoliticaComandos.exigir(comando, carroParado) // antes de mudar o endereço
        val r = if ("OK" !in enviar(PoliticaComandos.SO_MOTOR)) RespostaMotor.LeitorRecusou
        else enviar(comando, limiteMs)?.let { RespostaMotor.Texto(it) } ?: RespostaMotor.Demorou
        if ("OK" in enviar(PoliticaComandos.TODOS_OS_MODULOS)) return r
        iniciar()
        return RespostaMotor.LeitorRecusou
    }

    /** Etanol pelo modo do fabricante. Só responde com o carro comprovadamente parado. */
    fun etanolFabricante(): Double? {
        if (ler(Pid.VELOCIDADE) != 0.0) return null
        val cmd = PoliticaComandos.ETANOL_FABRICANTE
        return RespostaElm.dados(cmd, enviar(cmd), 1)?.let { it[0] * 100.0 / 255 }
    }
}
