package com.cardashboard.nucleo.calculo

import com.cardashboard.nucleo.contratos.Abastecimento
import kotlin.math.abs

/** O que há no tanque. [litros] é nulo até o primeiro tanque cheio com capacidade conhecida. */
data class Tanque(val litros: Double? = null, val etanolFracao: Double = 0.32, val precoL: Double = 0.0) {

    fun consumir(l: Double) = copy(litros = litros?.minus(l)?.coerceAtLeast(0.0))

    /** A sobra mantém o percentual e o preço com que entrou (RF-20). */
    fun abastecer(a: Abastecimento, capacidadeL: Double?): Tanque {
        val novo = a.etanolPct / 100
        val sobra = when {
            a.encheu && capacidadeL != null -> (capacidadeL - a.litros).coerceAtLeast(0.0)
            litros != null -> litros
            else -> null
        }
        // Sem saber a sobra, assume só o combustível novo para a mistura e não inventa o volume.
        if (sobra == null) return Tanque(null, novo, a.precoL)
        val total = sobra + a.litros
        if (total <= 0) return this
        val precoSobra = if (precoL > 0) precoL else a.precoL
        return Tanque(total, (sobra * etanolFracao + a.litros * novo) / total, (sobra * precoSobra + a.litros * a.precoL) / total)
    }
}

enum class ConfiancaEtanol { A_CONFIRMAR, CONFIAVEL, DESCARTADO }

/** Decide se o percentual informado pelo carro merece confiança (RF-15). */
object AvaliadorEtanol {
    fun avaliar(atual: ConfiancaEtanol, carroAntes: Double, carroDepois: Double, estimadoAntes: Double, estimadoDepois: Double): ConfiancaEtanol {
        val esperado = estimadoDepois - estimadoAntes
        val lido = carroDepois - carroAntes
        if (abs(esperado) < 15) return atual // mudança pequena demais para provar algo
        return when {
            abs(lido) >= 10 && lido * esperado > 0 -> ConfiancaEtanol.CONFIAVEL
            abs(lido) < 3 -> ConfiancaEtanol.DESCARTADO
            else -> atual
        }
    }
}
