package com.cardashboard.nucleo.trips

import com.cardashboard.nucleo.contratos.Abastecimento
import com.cardashboard.nucleo.contratos.Combustivel
import com.cardashboard.nucleo.contratos.Trip
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Uma viagem (trip A) ou um tanque (trip B) encerrado. */
data class ViagemSalva(val id: Long, val fimMs: Long, val trip: Trip) {
    /** Nem todo registro tem o início. */
    val comecoMs: Long get() = if (trip.inicioMs > 0) trip.inicioMs else fimMs
}

data class DiaDeViagens(val dia: LocalDate, val total: Trip, val viagens: List<ViagemSalva>)

enum class Avaliacao(val texto: String) { ECONOMICA("Econômica"), NA_MEDIA("Na média"), GASTOU_MAIS("Gastou mais") }

/** Uma viagem comparada com a média do tanque em que ela foi feita. */
data class Comparacao(val avaliacao: Avaliacao, val diferencaPct: Int, val mediaTanqueKmL: Double)

/** Um trecho de cerca de 15 s. Amostras da versão 1 do banco só têm o km/L. */
data class Amostra(val tMs: Long, val kmL: Double, val km: Double?, val litros: Double?)

/** Barras do gráfico, de [minutos] cada. Nulo é um trecho sem dados. */
data class Faixas(val minutos: Int, val kmL: List<Double?>)

/** Consumo por data dentro de um tanque. Cada barra cobre [dias] dias; nulo é um período sem viagem. */
data class PorData(val dias: Int, val primeiro: LocalDate, val kmL: List<Double?>)

/** Um tanque com os abastecimentos que o encheram, do mais novo ao mais antigo. */
data class TanqueUsado(val viagem: ViagemSalva, val abastecimentos: List<Abastecimento>, val emUso: Boolean) {
    private val tipos = abastecimentos.reversed().map { it.combustivel }.distinct()
    /** Nulo se não há registro ou se misturou combustíveis diferentes. */
    val combustivel: Combustivel? = tipos.singleOrNull()
    val nome: String = if (tipos.isEmpty()) "Tanque" else tipos.joinToString(" e ") { it.porExtenso }.replaceFirstChar { it.uppercase() }

    /**
     * Diz se o tanque vale como medida do combustível. O tanque cheio que o abriu precisa ter ao menos meia capacidade,
     * senão a maior parte rodou com o anterior. Sem esse abastecimento, os primeiros km não têm preço nem combustível conhecido.
     */
    fun representa(capacidadeL: Double?): Boolean {
        val abertura = abastecimentos.lastOrNull { it.encheu && it.tMs == viagem.trip.inicioMs } ?: return false
        return combustivel != null && capacidadeL != null && abertura.litros >= capacidadeL / 2
    }
}

data class CustoCombustivel(val combustivel: Combustivel, val por100Km: Double)

val Combustivel.porExtenso: String get() = if (this == Combustivel.PREMIUM) "gasolina premium" else nome.lowercase()

/** Regras da tela Viagens (RF-14, RF-17 e RF-19). */
object Historico {
    /** Com folga para o arredondamento do Double em exatos 5%. */
    private const val MARGEM_PCT = 5 - 1e-9
    private const val MAXIMO_BARRAS = 15
    private const val MAXIMO_KML = 30.0
    private val LARGURAS = listOf(1, 2, 3, 5, 10, 15, 30, 60)
    private val BR = Locale.forLanguageTag("pt-BR")

    fun total(trips: List<Trip>): Trip = trips.fold(Trip()) { s, t -> s + t }

    /** A viagem conta no dia em que começou, mesmo que passe da meia-noite. */
    fun porDia(viagens: List<ViagemSalva>, zona: ZoneId): List<DiaDeViagens> =
        viagens.sortedByDescending { it.comecoMs }.groupBy { Instant.ofEpochMilli(it.comecoMs).atZone(zona).toLocalDate() }
            .map { (dia, v) -> DiaDeViagens(dia, total(v.map { it.trip }), v) }

    fun emAndamento(a: Trip, ultimoMotorMs: Long?, agoraMs: Long): Boolean =
        ultimoMotorMs != null && a.km >= MotorConsumo.KM_MINIMO && agoraMs - ultimoMotorMs <= MotorConsumo.PAUSA_VIAGEM_MS

    /** O banco só recebe a viagem quando a próxima começa. Depois dos 30 min, a tela já a mostra como encerrada. */
    fun encerradaSemGravar(a: Trip, ultimoMotorMs: Long?, agoraMs: Long): ViagemSalva? =
        if (ultimoMotorMs == null || a.km < MotorConsumo.KM_MINIMO || emAndamento(a, ultimoMotorMs, agoraMs)) null
        else ViagemSalva(0, ultimoMotorMs, a)

    /** O tanque que estava em uso naquele momento, ou nulo se ninguém o mediu. */
    fun tanqueDe(tMs: Long, encerrados: List<ViagemSalva>, atual: Trip): Trip? =
        encerrados.firstOrNull { tMs >= it.trip.inicioMs && tMs < it.fimMs }?.trip ?: atual.takeIf { tMs >= it.inicioMs }

    fun comparar(viagem: Trip, tanque: Trip?): Comparacao? {
        val kmL = viagem.mediaKmL ?: return null
        val media = tanque?.mediaKmL ?: return null
        // No começo do tanque, a viagem seria comparada com ela mesma.
        if (tanque.litros - viagem.litros < 1) return null
        val dif = (kmL / media - 1) * 100
        val a = when { dif >= MARGEM_PCT -> Avaliacao.ECONOMICA; dif <= -MARGEM_PCT -> Avaliacao.GASTOU_MAIS; else -> Avaliacao.NA_MEDIA }
        return Comparacao(a, dif.roundToInt(), media)
    }

    /** Km totais por litros totais em cada trecho (RF-06). Nulo quando as amostras não têm esses dados. */
    fun faixas(amostras: List<Amostra>, inicioMs: Long, fimMs: Long): Faixas? {
        val duracao = fimMs - inicioMs
        if (duracao <= 0 || amostras.any { it.km == null || it.litros == null }) return null
        val minutos = LARGURAS.firstOrNull { duracao <= it * 60_000L * MAXIMO_BARRAS } ?: LARGURAS.last()
        val passo = minutos * 60_000L
        val soma = Array(((duracao + passo - 1) / passo).toInt()) { Trip() }
        for (a in amostras) if (a.tMs in inicioMs..fimMs) {
            // A amostra das 8:03:00 cobre os 15 s anteriores, então pertence ao trecho que termina ali.
            val i = ((a.tMs - inicioMs - 1).coerceAtLeast(0) / passo).toInt()
            soma[i] += Trip(a.km ?: 0.0, a.litros ?: 0.0)
        }
        val kmL = soma.map { s -> if (s.litros > 0) (s.km / s.litros).coerceAtMost(MAXIMO_KML) else MAXIMO_KML.takeIf { s.km > 0 } }
        return if (kmL.any { it != null }) Faixas(minutos, kmL) else null
    }

    /**
     * O tanque em uso vem primeiro e depois os encerrados, do mais novo ao mais antigo.
     * Um abastecimento pertence ao primeiro tanque que terminou depois dele, então nenhum fica de fora.
     */
    fun tanques(encerrados: List<ViagemSalva>, atual: Trip, abastecimentos: List<Abastecimento>, agoraMs: Long): List<TanqueUsado> {
        val ordem = encerrados.sortedBy { it.fimMs }
        val grupos = abastecimentos.sortedByDescending { it.tMs }.groupBy { a -> ordem.firstOrNull { a.tMs < it.fimMs }?.fimMs }
        return listOf(TanqueUsado(ViagemSalva(0, agoraMs, atual), grupos[null].orEmpty(), true)) +
            ordem.reversed().map { TanqueUsado(it, grupos[it.fimMs].orEmpty(), false) }
    }

    /** Custo médio de 100 km por combustível, do mais barato ao mais caro. Só conta tanques encerrados. */
    fun custos(tanques: List<TanqueUsado>, capacidadeL: Double?): List<CustoCombustivel> =
        tanques.filter { !it.emUso && it.viagem.trip.custo > 0 && it.representa(capacidadeL) }.groupBy { it.combustivel!! }
            .mapNotNull { (c, t) -> total(t.map { it.viagem.trip }).custoPorKm?.let { CustoCombustivel(c, it * 100) } }
            .sortedBy { it.por100Km }

    /** Compara com a média de todos os tanques do mesmo combustível. */
    fun compararTanque(t: TanqueUsado, todos: List<TanqueUsado>, capacidadeL: Double?): Comparacao? {
        if (!t.representa(capacidadeL)) return null
        return comparar(t.viagem.trip, total(todos.filter { it.combustivel == t.combustivel && it.representa(capacidadeL) }.map { it.viagem.trip }))
    }

    /** Km por litros de cada dia do tanque ou, se ele durou mais de um mês, de cada semana. */
    fun porData(viagens: List<ViagemSalva>, inicioMs: Long, fimMs: Long, zona: ZoneId): PorData? {
        fun dia(t: Long) = Instant.ofEpochMilli(t).atZone(zona).toLocalDate()
        val primeiro = dia(if (inicioMs > 0) inicioMs else viagens.minOfOrNull { it.comecoMs } ?: return null)
        val n = ChronoUnit.DAYS.between(primeiro, dia(fimMs)).toInt() + 1
        if (n < 2) return null
        val passo = if (n <= 31) 1 else 7
        val soma = Array((n + passo - 1) / passo) { Trip() }
        for (v in viagens) {
            val i = ChronoUnit.DAYS.between(primeiro, dia(v.comecoMs)).toInt()
            if (i in 0 until n) soma[i / passo] += v.trip
        }
        val kmL = soma.map { it.mediaKmL?.coerceAtMost(MAXIMO_KML) }
        return if (kmL.count { it != null } >= 2) PorData(passo, primeiro, kmL) else null
    }

    /** "15 a 27 dez." ou "15 a 27 de dezembro". Sem início, "Até 15 dez.". */
    fun periodo(inicio: LocalDate?, fim: LocalDate, hoje: LocalDate, curto: Boolean): String {
        fun mes(d: LocalDate) = d.month.getDisplayName(TextStyle.FULL, BR).let { if (curto) " ${it.take(3)}." else " de $it" }
        val ate = numeroDoDia(fim) + mes(fim) + if (fim.year == hoje.year) "" else " de ${fim.year}"
        return when {
            inicio == null -> "Até $ate"
            inicio == fim -> ate
            YearMonth.from(inicio) == YearMonth.from(fim) -> "${numeroDoDia(inicio)} a $ate"
            else -> "${numeroDoDia(inicio)}${mes(inicio)} a $ate"
        }
    }

    private fun numeroDoDia(d: LocalDate) = if (d.dayOfMonth == 1) "1º" else "${d.dayOfMonth}"

    fun nomeDoDia(dia: LocalDate, hoje: LocalDate?): String {
        val nome = when (dia) {
            hoje -> "Hoje"
            hoje?.minusDays(1) -> "Ontem"
            else -> maiuscula(dia.dayOfWeek.getDisplayName(TextStyle.FULL, BR).substringBefore('-'))
        }
        return "$nome, ${numeroDoDia(dia)} de ${dia.month.getDisplayName(TextStyle.FULL, BR)}"
    }

    fun nomeDoMes(mes: YearMonth, atual: YearMonth): String =
        maiuscula(mes.month.getDisplayName(TextStyle.FULL, BR)) + if (mes.year == atual.year) "" else " de ${mes.year}"

    private fun maiuscula(s: String) = s.replaceFirstChar { it.titlecase(BR) }
}
