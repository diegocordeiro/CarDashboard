package com.cardashboard.nucleo.obd

import java.io.IOException

/** Canal de texto com o leitor: Bluetooth no celular, simulador nos testes. */
interface Canal {
    @Throws(IOException::class)
    fun perguntar(comando: String): String
}

class ClienteElm(private val canal: Canal) {
    /** Começa falso: consultas restritas exigem prova de que o carro está parado. */
    var carroParado = false
        private set

    fun enviar(comando: String): String {
        PoliticaComandos.exigir(comando, carroParado)
        return canal.perguntar(comando)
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
        while (base <= 0x60) {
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

    /** Etanol pelo modo do fabricante. Só responde com o carro comprovadamente parado. */
    fun etanolFabricante(): Double? {
        if (ler(Pid.VELOCIDADE) != 0.0) return null
        val cmd = PoliticaComandos.ETANOL_FABRICANTE
        return RespostaElm.dados(cmd, enviar(cmd), 1)?.let { it[0] * 100.0 / 255 }
    }
}
