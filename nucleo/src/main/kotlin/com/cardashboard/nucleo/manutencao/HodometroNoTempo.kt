package com.cardashboard.nucleo.manutencao

import com.cardashboard.nucleo.contratos.LeituraHodometro
import com.cardashboard.nucleo.contratos.Servico
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/** Estima o hodômetro em um dia passado, para sugerir no formulário e separar os custos por faixa de km (RF-25 e RF-29). */
class HodometroNoTempo(leituras: List<LeituraHodometro>, servicos: List<Servico>, rodadas: List<Rodada>, private val agoraKm: Double, private val hoje: LocalDate, zona: ZoneId) {
    // No mesmo dia, vale o último valor: os outros foram corrigidos.
    private val informados = leituras.sortedBy { it.tMs }.associate { Instant.ofEpochMilli(it.tMs).atZone(zona).toLocalDate() to it.hodometroKm }.toList()
    private val pontos = coerentes((informados + servicos.map { it.dia to it.hodometroKm } + (hoje to agoraKm)).sortedWith(compareBy({ it.first }, { it.second })))
    private val ultimoInformado = informados.maxOfOrNull { it.first }
    private val primeiraRodada = rodadas.filter { it.trip.km > 0 }.minOfOrNull { it.dia }

    // Km rodados até o fim de cada dia, para somar um período sem percorrer todas as viagens.
    private val dias = rodadas.groupBy { it.dia }.toSortedMap().mapValues { d -> d.value.sumOf { it.trip.km } }
    private val datas = dias.keys.toList()
    private val somas = dias.values.runningFold(0.0) { s, km -> s + km }
    private fun ate(dia: LocalDate): Double { val i = datas.binarySearch(dia); return somas[if (i >= 0) i + 1 else -i - 1] }

    /** Hodômetro no fim do dia. Nulo antes de tudo que se conhece. */
    fun em(dia: LocalDate): Double? {
        if (dia >= hoje) return agoraKm
        val antes = pontos.lastOrNull { it.first <= dia }
        val depois = pontos.first { it.first > dia }
        val km = when {
            // Daqui em diante o app mediu tudo: basta descontar o que rodou depois.
            ultimoInformado != null && dia >= ultimoInformado -> agoraKm - (somas.last() - ate(dia))
            antes == null -> if (primeiraRodada != null && dia >= primeiraRodada) depois.second - (ate(depois.first) - ate(dia)) else return null
            else -> antes.second + (depois.second - antes.second) * ChronoUnit.DAYS.between(antes.first, dia) / ChronoUnit.DAYS.between(antes.first, depois.first)
        }
        return floor(km.coerceIn(antes?.second ?: 0.0, maxOf(antes?.second ?: 0.0, depois.second)) + 1e-6)
    }

    /**
     * Deixa de fora o que foi digitado errado: fica a maior sequência que chega ao hodômetro de agora sem voltar
     * nem pular mais do que um carro anda.
     */
    private fun coerentes(l: List<Pair<LocalDate, Double>>): List<Pair<LocalDate, Double>> {
        val tamanho = IntArray(l.size) { 1 }; val anterior = IntArray(l.size) { -1 }
        for (i in l.indices) for (j in 0 until i) {
            val km = l[i].second - l[j].second
            if (km >= 0 && km <= MAXIMO_KM_DIA * (ChronoUnit.DAYS.between(l[j].first, l[i].first) + 1) && tamanho[j] + 1 >= tamanho[i]) { tamanho[i] = tamanho[j] + 1; anterior[i] = j }
        }
        return generateSequence(l.lastIndex) { anterior[it].takeIf { a -> a >= 0 } }.map { l[it] }.toList().asReversed()
    }

    private companion object { const val MAXIMO_KM_DIA = 2_000.0 }
}
