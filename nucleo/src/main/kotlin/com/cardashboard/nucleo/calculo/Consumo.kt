package com.cardashboard.nucleo.calculo

import com.cardashboard.nucleo.contratos.EstadoMotor
import com.cardashboard.nucleo.contratos.Formula
import com.cardashboard.nucleo.contratos.Leitura

/**
 * Propriedades aproximadas da mistura, pela fração de etanol em volume.
 * O etanol do posto tem um pouco de água, que não é tratada à parte: a calibração absorve a diferença.
 */
object Mistura {
    private const val AFR_GASOLINA = 14.7
    private const val AFR_ETANOL = 9.0
    private const val DENS_GASOLINA = 745.0
    private const val DENS_ETANOL = 789.0

    fun densidadeGL(e: Double) = DENS_GASOLINA * (1 - e) + DENS_ETANOL * e

    /** A proporção ar-combustível é por massa, por isso pondera pela densidade. */
    fun afr(e: Double) =
        (AFR_GASOLINA * DENS_GASOLINA * (1 - e) + AFR_ETANOL * DENS_ETANOL * e) / densidadeGL(e)

    /** Gramas de ar que queimam um litro da mistura. */
    fun arPorLitro(e: Double) = afr(e) * densidadeGL(e)
}

data class Vazao(val litrosHora: Double?, val formula: Formula, val estado: EstadoMotor)

object CalculadoraConsumo {
    private const val RPM_LIGADO = 300.0
    private const val EFICIENCIA_VOLUMETRICA = 0.85

    fun vazao(l: Leitura, etanolFracao: Double, cilindradaL: Double, calibracao: Double): Vazao {
        val rpm = l.rpm ?: return Vazao(null, Formula.NENHUMA, EstadoMotor.SEM_DADOS)
        if (rpm < RPM_LIGADO) return Vazao(0.0, Formula.NENHUMA, EstadoMotor.DESLIGADO)
        val v = l.velocidadeKmH
        val estado = if (v != null && v >= 3) EstadoMotor.ANDANDO else EstadoMotor.PARADO

        val direta = l.vazaoLh?.takeIf { it > 0 }
        val ar = l.mafGs?.takeIf { it > 0 }
        val arEstimado = arPorPressao(l, rpm, cilindradaL)
        val formula = when {
            direta != null -> Formula.VAZAO
            ar != null -> Formula.MAF
            arEstimado != null -> Formula.MAP
            else -> Formula.NENHUMA
        }
        if (emCorte(l, rpm)) return Vazao(0.0, formula, EstadoMotor.CORTE)
        val litros = when (formula) {
            Formula.VAZAO -> direta
            Formula.MAF -> porAr(ar!!, l, etanolFracao)
            Formula.MAP -> porAr(arEstimado!!, l, etanolFracao)
            Formula.NENHUMA -> null
        }
        return Vazao(litros?.times(calibracao), formula, if (litros == null) EstadoMotor.SEM_DADOS else estado)
    }

    /** O código 4 também aparece em carga alta; por isso exige carga baixa e carro embalado. */
    private fun emCorte(l: Leitura, rpm: Double) =
        l.estadoInjecao == 4 && (l.velocidadeKmH ?: 0.0) > 10 && rpm > 1100 && (l.cargaPct ?: 0.0) < 30

    private fun porAr(arGs: Double, l: Leitura, e: Double): Double {
        val lambda = l.lambda?.takeIf { it in 0.5..1.5 } ?: 1.0
        return arGs * 3600 / (lambda * Mistura.arPorLitro(e))
    }

    private fun arPorPressao(l: Leitura, rpm: Double, cilindradaL: Double): Double? {
        val map = l.mapKpa ?: return null
        val kelvin = (l.arC ?: return null) + 273.15
        return rpm * map * cilindradaL * EFICIENCIA_VOLUMETRICA * 28.97 / (120 * 8.314 * kelvin)
    }
}

/** Suaviza o número da tela somando km e litros dos últimos segundos. */
class JanelaInstantanea(private val duracaoMs: Long = 3000) {
    private class Trecho(val tMs: Long, val km: Double, val litros: Double)
    private val trechos = ArrayDeque<Trecho>()

    fun somar(tMs: Long, km: Double, litros: Double) {
        trechos.addLast(Trecho(tMs, km, litros))
        while (trechos.isNotEmpty() && tMs - trechos.first().tMs >= duracaoMs) trechos.removeFirst()
    }

    fun limpar() = trechos.clear()

    fun kmL(): Double? {
        val litros = trechos.sumOf { it.litros }
        return if (litros < 1e-7) null else (trechos.sumOf { it.km } / litros).coerceAtMost(99.9)
    }
}
