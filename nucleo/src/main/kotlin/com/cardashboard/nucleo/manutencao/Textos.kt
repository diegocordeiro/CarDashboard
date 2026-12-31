package com.cardashboard.nucleo.manutencao

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** Frases da manutenção, iguais na tela e na notificação. */
object Textos {
    private val BR = Locale.forLanguageTag("pt-BR")
    private val DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun numero(v: Double): String = "%,.0f".format(BR, v)
    fun km(v: Double): String = "${numero(v)} km"
    fun data(d: LocalDate): String = d.format(DATA)
    fun mes(d: LocalDate): String = d.month.getDisplayName(TextStyle.FULL, BR)
    /** "13 de agosto". */
    fun diaMes(d: LocalDate): String = (if (d.dayOfMonth == 1) "1º" else "${d.dayOfMonth}") + " de ${mes(d)}"
    /** "nov. de 2026". Maio já é curto. */
    fun mesAno(d: LocalDate): String = mes(d).let { if (it.length <= 4) it else it.take(3) + "." } + " de ${d.year}"
    /** Uma data estimada: o dia, se for logo; só o mês, se demorar. */
    fun previsao(d: LocalDate, hoje: LocalDate): String = if (ChronoUnit.DAYS.between(hoje, d) <= 180) diaMes(d) else mesAno(d)
    fun maiuscula(s: String) = s.replaceFirstChar { it.titlecase(BR) }
    /** Para o meio de uma frase. Siglas, como "GNV", ficam como estão. */
    fun minuscula(s: String) = if (s.getOrNull(1)?.isUpperCase() == true) s else s.replaceFirstChar { it.lowercase(BR) }
    /** "Óleo do motor, filtro de óleo e velas". */
    fun juntar(nomes: List<String>): String = nomes.distinct().mapIndexed { i, s -> if (i == 0) s else minuscula(s) }.let { l -> if (l.size < 2) l.joinToString() else l.dropLast(1).joinToString() + " e " + l.last() }

    private fun conta(n: Long, um: String, varios: String) = if (n == 1L) "1 $um" else "$n $varios"
    private fun falta(n: Long) = if (n == 1L) "Falta" else "Faltam"

    /** Quanto falta para o limite que chega primeiro. Nulo sem limite. */
    fun falta(p: Prazo): String? = when {
        p.fracao == null -> null
        p.porKm -> p.faltamKm!!.let { f -> if (f > 0) "${falta(f.toLong())} ${km(f)}" else if (f > -1) "Chegou a hora" else "Passou ${km(-f)}" }
        else -> p.faltamDias!!.let { d ->
            when {
                ChronoUnit.MONTHS.between(p.hoje, p.vence) >= 2 -> "Faltam ${ChronoUnit.MONTHS.between(p.hoje, p.vence)} meses"
                d > 0 -> "${falta(d)} ${conta(d, "dia", "dias")}"
                d == 0L -> "Vence hoje"
                else -> "Venceu há ${conta(-d, "dia", "dias")}"
            }
        }
    }

    /** O mesmo na lista de peças, em que um prazo distante é mais claro como data. */
    fun situacao(p: Prazo): String =
        if (p.fracao == null) "Só acompanhando" else if (!p.porKm && p.faltamDias!! > 60) "Vale até ${mesAno(p.vence!!)}" else falta(p)!!

    /** "Rodou 9.010 de 10.000 km" ou "8 de 12 meses". */
    fun andamento(p: Prazo): String? = when {
        p.fracao == null -> null
        p.porKm -> "Rodou ${numero(p.rodouKm)} de ${km(p.limiteKm!!)}"
        else -> "${p.meses} de ${conta(p.limiteMeses!!.toLong(), "mês", "meses")}"
    }

    /** "A cada 10.000 km ou 12 meses". */
    fun intervalo(km: Double?, meses: Int?): String =
        "A cada " + listOfNotNull(km?.let(::km), meses?.let { conta(it.toLong(), "mês", "meses") }).joinToString(" ou ")

    /** "O prazo de 24 meses termina em 14/11/2028". */
    fun prazo(p: Prazo): String = "O prazo de ${conta(p.limiteMeses!!.toLong(), "mês", "meses")} ${if (p.etapaTempo == Etapa.PASSOU) "terminou" else "termina"} em ${data(p.vence!!)}"

    /** O que passou ou quando o primeiro limite deve chegar. Nulo se não há como saber. */
    fun detalhe(p: Prazo): String? = if (p.etapa == Etapa.PASSOU) (if (p.porKm) andamento(p) else prazo(p))
        else p.provavel?.let {
            // O destaque pode ser o de um limite, e o outro chegar antes.
            if (p.provavelPorKm) "No seu ritmo, ${if (p.porKm) "" else "os km chegam antes, "}por volta de ${previsao(it, p.hoje)}"
            else if (p.porKm && p.ritmoKmDia != null) "O prazo de ${conta(p.limiteMeses!!.toLong(), "mês", "meses")} termina antes, em ${data(it)}" else prazo(p)
        }

    /** "Aos 69.950 km ou em 14/11/2027". */
    fun vencimento(p: Prazo): String =
        listOfNotNull(p.limiteKm?.let { "aos ${km(p.desdeKm + it)}" }, p.vence?.let { "em ${data(it)}" }).joinToString(" ou ").let(::maiuscula)

    fun tituloAviso(i: ItemAviso): String {
        val p = i.prazo
        val passou = p.etapa == Etapa.PASSOU
        return if (p.porKm) abs(p.faltamKm!!).let { f -> if (!passou) "${i.nome} em ${km(f)}" else if (f < 1) "${i.nome}: chegou a hora" else "${i.nome}: ${km(f)} além ${if (i.revisao) "do limite" else "da troca"}" }
        else p.faltamDias!!.let { d -> if (passou) "${i.nome}: prazo vencido há ${conta(-d, "dia", "dias")}" else if (d == 0L) "${i.nome} vence hoje" else "${i.nome} vence em ${conta(d, "dia", "dias")}" }
    }

    fun duracao(meses: Int): String = if (meses < 1) "menos de 1 mês" else conta(meses.toLong(), "mês", "meses")
}
