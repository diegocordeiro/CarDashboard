package com.cardashboard.nucleo.manutencao

import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.contratos.Trip
import java.time.LocalDate
import kotlin.math.floor

/** Um período do relatório. [primeiroDia] é o da primeira viagem medida. */
data class LinhaCusto(val nome: String, val rodado: Trip, val servicos: List<Servico>, private val primeiroDia: LocalDate?) {
    val combustivel: Double get() = rodado.custo
    val manutencao: Double get() = servicos.sumOf { it.custo }
    val total: Double get() = combustivel + manutencao

    /** Por que não há R$ por km, ou nulo quando há. */
    val semPorKm: String? = when {
        rodado.km < 1 -> "só manutenção"
        primeiroDia != null && servicos.any { it.dia < primeiroDia } -> "combustível desde ${primeiroDia.dayOfMonth}/%02d".format(primeiroDia.monthValue)
        rodado.custoPorKm.let { it == null || it <= 0 } -> "sem preço do combustível"
        else -> null
    }

    /** O combustível só divide os km rodados com preço conhecido (RF-17). */
    val porKm: Double? get() = if (semPorKm != null) null else rodado.custoPorKm!! + manutencao / rodado.km
}

/** Relatório de combustível e manutenção (RF-29). */
class Custos(private val rodadas: List<Rodada>, private val servicos: List<Servico>) {
    val primeiroDia: LocalDate? = rodadas.filter { it.trip.km > 0 }.minOfOrNull { it.dia }

    val anos: List<Int> = (rodadas.map { it.dia.year } + servicos.map { it.dia.year }).distinct().sortedDescending()

    fun doAno(ano: Int): LinhaCusto = linha("$ano", rodadas.filter { it.dia.year == ano }, servicos.filter { it.dia.year == ano })

    /** Do mais novo ao mais antigo, sem os meses vazios. */
    fun meses(ano: Int): List<LinhaCusto> = (12 downTo 1).map { m ->
        linha(Textos.maiuscula(Textos.mes(LocalDate.of(ano, m, 1))), rodadas.filter { it.dia.year == ano && it.dia.monthValue == m }, servicos.filter { it.dia.year == ano && it.dia.monthValue == m })
    }.filter(::temAlgo)

    fun porAno(): List<LinhaCusto> = anos.map(::doAno).filter(::temAlgo)

    /** Faixas do hodômetro. Uma viagem entra na faixa em que estava no fim do dia. */
    fun porFaixa(hodometroEm: (LocalDate) -> Double?): List<LinhaCusto> {
        fun faixa(km: Double) = floor(km / FAIXA_KM).toInt()
        val r = rodadas.groupBy { faixa(hodometroEm(it.dia) ?: 0.0) }
        val s = servicos.groupBy { faixa(it.hodometroKm) }
        return (r.keys + s.keys).distinct().sortedDescending().map { f -> linha("${f * 10}–${(f + 1) * 10} mil", r[f].orEmpty(), s[f].orEmpty()) }.filter(::temAlgo)
    }

    /** Só o que aconteceu desde a primeira viagem medida, para gasto e km falarem do mesmo período. */
    fun medido(): LinhaCusto = linha(primeiroDia?.let { "Desde ${Textos.data(it)}" } ?: "Tudo", rodadas, servicos.filter { primeiroDia == null || it.dia >= primeiroDia })

    private fun linha(nome: String, r: List<Rodada>, s: List<Servico>) = LinhaCusto(nome, r.fold(Trip()) { t, x -> t + x.trip }, s.sortedByDescending { it.dia }, primeiroDia)
    private fun temAlgo(l: LinhaCusto) = l.rodado.km >= 0.1 || l.servicos.isNotEmpty()

    companion object { const val FAIXA_KM = 10_000.0 }
}
