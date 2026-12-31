package com.cardashboard.nucleo.manutencao

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.max

enum class Etapa { EM_DIA, PERTO, PASSOU }

/** Quanto a revisão ou uma peça já andou em direção aos limites (RF-26 e RF-27). */
data class Prazo(
    /** Quando a contagem começou e com quantos km no hodômetro. */
    val desde: LocalDate,
    val desdeKm: Double,
    val hoje: LocalDate,
    val rodouKm: Double,
    val limiteKm: Double?,
    val limiteMeses: Int?,
    /** Km por dia no uso recente. Nulo quando não há como saber. */
    val ritmoKmDia: Double? = null,
) {
    val vence: LocalDate? = limiteMeses?.let { desde.plusMonths(it.toLong()) }
    val meses: Int = ChronoUnit.MONTHS.between(desde, hoje).toInt().coerceAtLeast(0)
    val faltamKm: Double? = limiteKm?.let { it - rodouKm }
    val faltamDias: Long? = vence?.let { ChronoUnit.DAYS.between(hoje, it) }

    private val dias = ChronoUnit.DAYS.between(desde, hoje)
    private val diasTotais = vence?.let { ChronoUnit.DAYS.between(desde, it) }
    val fracaoKm: Double? = limiteKm?.let { rodouKm / it }
    val fracaoTempo: Double? = diasTotais?.let { dias.toDouble() / max(1, it) }
    val fracao: Double? = listOfNotNull(fracaoKm, fracaoTempo).maxOrNull()

    private val passouKm = faltamKm != null && faltamKm <= 0
    private val passouTempo = faltamDias != null && faltamDias < 0
    // Em limites curtos, a margem inteira avisaria logo depois da troca.
    private val pertoKm = faltamKm != null && faltamKm <= minOf(AVISO_KM, limiteKm!! / 2)
    private val pertoTempo = faltamDias != null && faltamDias <= minOf(AVISO_DIAS, diasTotais!! / 2)

    val etapaKm: Etapa = if (passouKm) Etapa.PASSOU else if (pertoKm) Etapa.PERTO else Etapa.EM_DIA
    val etapaTempo: Etapa = if (passouTempo) Etapa.PASSOU else if (pertoTempo) Etapa.PERTO else Etapa.EM_DIA
    val etapa: Etapa = maxOf(etapaKm, etapaTempo)

    /** Dia provável de chegar ao limite de km. */
    private val previstoKm: LocalDate? =
        if (faltamKm == null || ritmoKmDia == null || ritmoKmDia <= 0 || faltamKm <= 0) null
        else ceil(faltamKm / ritmoKmDia).takeIf { it < 36_500 }?.let { hoje.plusDays(it.toLong()) }

    /** O limite em destaque é o de km: o que está em etapa mais adiantada ou, na mesma etapa, o que chega primeiro. */
    val porKm: Boolean = when {
        limiteKm == null -> false
        vence == null -> true
        etapaKm != etapaTempo -> etapaKm > etapaTempo
        previstoKm != null -> !previstoKm.isAfter(vence)
        else -> fracaoKm!! >= fracaoTempo!!
    }

    /** Quando o primeiro limite deve chegar, seja qual for. Nulo se um já passou ou se não dá para estimar. */
    val provavel: LocalDate? = if (etapa == Etapa.PASSOU) null else listOfNotNull(previstoKm, vence).minOrNull()
    val provavelPorKm: Boolean = provavel != null && provavel == previstoKm

    companion object {
        const val AVISO_KM = 1_000.0
        const val AVISO_DIAS = 30L
    }
}
