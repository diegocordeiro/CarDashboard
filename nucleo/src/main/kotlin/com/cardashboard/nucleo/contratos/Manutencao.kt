package com.cardashboard.nucleo.contratos

import java.time.LocalDate

/** Uma peça usada em um serviço (RF-24). */
data class Peca(
    val nome: String,
    val quantidade: Int = 1,
    val precoCada: Double = 0.0,
    /** Nome do arquivo da nota fiscal. A mesma nota pode servir a várias peças. */
    val nota: String? = null,
    /** Entra no relatório de desgaste (RF-27). */
    val acompanhar: Boolean = false,
    /** Limites para o aviso. Com os dois, vale o que vier primeiro. */
    val limiteKm: Double? = null,
    val limiteMeses: Int? = null,
) {
    val custo: Double get() = quantidade * precoCada
}

data class Servico(
    val id: Long = 0,
    val dia: LocalDate,
    val hodometroKm: Double,
    /** Uma revisão recomeça a contagem da próxima (RF-26). */
    val revisao: Boolean,
    val maoDeObra: Double = 0.0,
    val pecas: List<Peca> = emptyList(),
) {
    val custo: Double get() = pecas.sumOf { it.custo } + maoDeObra
}

/** De quanto em quanto o carro vai para a revisão. Ao menos um dos intervalos existe. */
data class PlanoRevisao(
    val cadaKm: Double?,
    val cadaMeses: Int?,
    /** Quando o plano foi criado e com quantos km. */
    val dia: LocalDate,
    val hodometroKm: Double,
    /** O motorista não informou a última revisão: a contagem começa na criação do plano. */
    val contaDaqui: Boolean,
)

/** O hodômetro do painel do carro quando o app tinha medido [rodadoKm] no total (RF-25). [servico] é o que informou, quando não foi o motorista direto. */
data class LeituraHodometro(val tMs: Long, val hodometroKm: Double, val rodadoKm: Double, val servico: Long? = null)
