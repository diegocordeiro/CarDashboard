package com.cardashboard.nucleo.obd

import com.cardashboard.nucleo.contratos.Leitura

/** Lê os sensores rápidos a cada ciclo e reveza os lentos, para não travar leitores baratos. */
class Coletor(private val cliente: ClienteElm, declarados: Set<Int>, private val relogio: () -> Long) {
    private val rapidos = listOf(Pid.VELOCIDADE, Pid.RPM, Pid.INJECAO, Pid.VAZAO, Pid.MAF)
        .filter { it.codigo in declarados }
        .let { l -> if (Pid.MAF in l || Pid.MAP.codigo !in declarados) l else l + Pid.MAP }
    private val lentos = listOf(Pid.LAMBDA, Pid.CARGA, Pid.AR, Pid.NIVEL, Pid.ETANOL).filter { it.codigo in declarados }
    private val externa = Pid.AMBIENTE.takeIf { it.codigo in declarados }
    private val valores = HashMap<Pid, Double?>()
    private var ciclo = 0
    private var vez = 0

    var etanolFabricante: Double? = null

    fun ler(): Leitura {
        rapidos.forEach { valores[it] = cliente.ler(it) }
        if (ciclo == 0) lentos.forEach { valores[it] = cliente.ler(it) }
        // A temperatura externa muda devagar: só de vez em quando ocupa o lugar de um lento, que fica para a volta seguinte.
        if (externa != null && ciclo % VOLTAS_EXTERNA == 0) valores[externa] = cliente.ler(externa) ?: cliente.ler(externa)
        else if (ciclo > 0 && lentos.isNotEmpty()) lentos[vez++ % lentos.size].let { valores[it] = cliente.ler(it) }
        ciclo++
        return Leitura(
            tMs = relogio(),
            velocidadeKmH = valores[Pid.VELOCIDADE], rpm = valores[Pid.RPM], mafGs = valores[Pid.MAF],
            mapKpa = valores[Pid.MAP], arC = valores[Pid.AR], lambda = valores[Pid.LAMBDA],
            vazaoLh = valores[Pid.VAZAO], cargaPct = valores[Pid.CARGA],
            estadoInjecao = valores[Pid.INJECAO]?.toInt(), nivelTanquePct = valores[Pid.NIVEL],
            etanolPct = valores[Pid.ETANOL] ?: etanolFabricante, externaC = valores[Pid.AMBIENTE],
        )
    }

    private companion object { /** De quantas em quantas voltas a temperatura externa é lida: cerca de 10 s. */ const val VOLTAS_EXTERNA = 15 }
}
