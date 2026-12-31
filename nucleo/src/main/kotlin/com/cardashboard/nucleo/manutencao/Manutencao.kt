package com.cardashboard.nucleo.manutencao

import com.cardashboard.nucleo.contratos.LeituraHodometro
import com.cardashboard.nucleo.contratos.Peca
import com.cardashboard.nucleo.contratos.PlanoRevisao
import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.contratos.Trip
import java.text.Normalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/** Uma viagem vista pela manutenção: o dia em que começou e o que rodou. */
data class Rodada(val dia: LocalDate, val trip: Trip)

data class PecaEmUso(val peca: Peca, val servico: Servico, val prazo: Prazo)

/** Uma troca e quanto ela durou. A primeira da lista ainda está em uso. */
data class Troca(val servico: Servico, val km: Double, val meses: Int, val emUso: Boolean)

/** Hodômetro, revisão e desgaste (RF-24 a RF-27). */
object Manutencao {
    private const val DIAS_RITMO = 60L
    private const val MINIMO_DIAS = 7L
    private const val MINIMO_KM_DIA = 1.0
    /** Folga antes de pedir para conferir um hodômetro digitado. */
    private const val FOLGA_KM = 2_000.0
    private val ORDEM = compareBy<Servico>({ it.dia }, { it.hodometroKm }, { it.id })

    // Hodômetro (RF-25)

    /** Km inteiros, como no painel do carro. Nulo até o motorista informar o primeiro valor. */
    fun hodometro(ultima: LeituraHodometro?, rodadoKm: Double): Double? =
        ultima?.let { floor(it.hodometroKm + (rodadoKm - it.rodadoKm).coerceAtLeast(0.0) + 1e-6) }

    /**
     * Só um serviço de hoje pode corrigir o que o painel marca agora. Um valor que cabe nas viagens de hoje não corrige:
     * a oficina pode ter anotado o hodômetro antes delas.
     */
    fun leituraDe(s: Servico, hoje: LocalDate, agoraMs: Long, rodadoKm: Double, calculadoKm: Double?, rodouHojeKm: Double): LeituraHodometro? =
        if (s.dia != hoje || calculadoKm != null && s.hodometroKm <= calculadoKm && s.hodometroKm >= calculadoKm - rodouHojeKm - 1) null
        else LeituraHodometro(agoraMs, s.hodometroKm, rodadoKm)

    /** Motivo para o motorista conferir o hodômetro digitado, ou nulo se está coerente. */
    fun conferir(novo: Servico, outros: List<Servico>, agoraKm: Double?): String? {
        val resto = outros.filter { it.id != novo.id }
        resto.filter { it.dia < novo.dia && it.hodometroKm > novo.hodometroKm }.maxByOrNull { it.hodometroKm }
            ?.let { return "É menos que os ${Textos.km(it.hodometroKm)} do serviço de ${Textos.data(it.dia)}, que é anterior." }
        resto.filter { it.dia > novo.dia && it.hodometroKm < novo.hodometroKm }.minByOrNull { it.hodometroKm }
            ?.let { return "É mais que os ${Textos.km(it.hodometroKm)} do serviço de ${Textos.data(it.dia)}, que é posterior." }
        if (agoraKm != null && novo.hodometroKm > agoraKm + FOLGA_KM) return "O app calcula ${Textos.km(agoraKm)} hoje."
        return null
    }

    // Revisão (RF-26)

    /** Média dos últimos 60 dias. Nula com menos de 7 dias de dados ou com o carro quase parado. */
    fun ritmoKmDia(rodadas: List<Rodada>, hoje: LocalDate): Double? {
        val primeira = rodadas.filter { it.trip.km > 0 }.minOfOrNull { it.dia } ?: return null
        val de = maxOf(primeira, hoje.minusDays(DIAS_RITMO - 1))
        val dias = ChronoUnit.DAYS.between(de, hoje) + 1
        if (dias < MINIMO_DIAS) return null
        return (rodadas.filter { it.dia >= de && it.dia <= hoje }.sumOf { it.trip.km } / dias).takeIf { it >= MINIMO_KM_DIA }
    }

    fun proximaRevisao(plano: PlanoRevisao, servicos: List<Servico>, hodometroKm: Double, hoje: LocalDate, ritmoKmDia: Double?): Prazo {
        val ultima = servicos.filter { it.revisao }.maxWithOrNull(ORDEM)
        // Uma revisão antiga, registrada depois, não desfaz a contagem que o motorista mandou começar no cadastro.
        val vale = ultima?.takeIf { !plano.contaDaqui || it.dia >= plano.dia }
        val desde = vale?.dia ?: plano.dia
        val km = vale?.hodometroKm ?: plano.hodometroKm
        return Prazo(desde, hoje, (hodometroKm - km).coerceAtLeast(0.0), plano.cadaKm, plano.cadaMeses, ritmoKmDia)
    }

    // Desgaste (RF-27)

    /** Para comparar nomes sem depender de acento, maiúscula ou espaço a mais. */
    fun chave(nome: String): String =
        Normalizer.normalize(nome.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ")

    /** A última de cada peça, acompanhada ou não. Se um serviço tem a mesma peça duas vezes, vale a acompanhada. */
    fun emUso(servicos: List<Servico>, hodometroKm: Double, hoje: LocalDate, ritmoKmDia: Double? = null): List<PecaEmUso> =
        servicos.sortedWith(ORDEM.reversed()).flatMap { s -> s.pecas.sortedByDescending { it.acompanhar }.map { it to s } }.distinctBy { chave(it.first.nome) }
            .map { (p, s) -> PecaEmUso(p, s, Prazo(s.dia, hoje, (hodometroKm - s.hodometroKm).coerceAtLeast(0.0), p.limiteKm, p.limiteMeses, ritmoKmDia)) }

    /** As peças acompanhadas, da mais perto do limite para a mais longe. As sem limite ficam no fim, da mais rodada para a menos. */
    fun desgaste(servicos: List<Servico>, hodometroKm: Double, hoje: LocalDate, ritmoKmDia: Double? = null): List<PecaEmUso> =
        emUso(servicos, hodometroKm, hoje, ritmoKmDia).filter { it.peca.acompanhar }
            .sortedWith(compareByDescending<PecaEmUso> { it.prazo.etapa }.thenByDescending { it.prazo.fracao ?: -1.0 }.thenByDescending { it.prazo.rodouKm })

    /** Todas as trocas de uma peça, da mais nova para a mais antiga. */
    fun trocas(nome: String, servicos: List<Servico>, hodometroKm: Double, hoje: LocalDate): List<Troca> {
        val k = chave(nome)
        val l = servicos.filter { s -> s.pecas.any { chave(it.nome) == k } }.sortedWith(ORDEM.reversed())
        return l.mapIndexed { i, s ->
            val fimKm = if (i == 0) hodometroKm else l[i - 1].hodometroKm
            val fim = if (i == 0) hoje else l[i - 1].dia
            Troca(s, (fimKm - s.hodometroKm).coerceAtLeast(0.0), ChronoUnit.MONTHS.between(s.dia, fim).toInt().coerceAtLeast(0), i == 0)
        }
    }

    // Formulário (RF-24)

    /** Quantos km rodou a peça que [novo] tira do carro, ou nulo se for a primeira. */
    fun substitui(nome: String, novo: Servico, servicos: List<Servico>): Double? {
        val k = chave(nome)
        val antes = servicos.filter { it.id != novo.id && ORDEM.compare(it, novo.copy(id = Long.MAX_VALUE)) < 0 && it.pecas.any { p -> chave(p.nome) == k } }.maxWithOrNull(ORDEM)
        return antes?.let { (novo.hodometroKm - it.hodometroKm).coerceAtLeast(0.0) }
    }

    private val COMUNS = listOf(
        "Óleo do motor", "Filtro de óleo", "Filtro de ar", "Filtro de cabine", "Filtro de combustível", "Pastilhas dianteiras", "Pastilhas traseiras",
        "Fluido de freio", "Discos de freio", "Velas", "Pneus", "Bateria", "Palhetas", "Líquido de arrefecimento", "Correia", "Amortecedores",
    )

    /** Nomes para escolher em vez de digitar: primeiro os já usados neste carro, depois os mais comuns. */
    fun sugestoes(servicos: List<Servico>, digitado: String): List<String> {
        val d = chave(digitado)
        return (servicos.sortedWith(ORDEM.reversed()).flatMap { s -> s.pecas.map { it.nome } } + COMUNS)
            .distinctBy { chave(it) }.filter { d.isEmpty() || d in chave(it) }.take(8)
    }

    /** Como a peça foi registrada da última vez, sem a nota, que é de outra compra. */
    fun ultimaPeca(nome: String, servicos: List<Servico>): Peca? {
        val k = chave(nome)
        return servicos.sortedWith(ORDEM.reversed()).firstNotNullOfOrNull { s -> s.pecas.lastOrNull { chave(it.nome) == k } }?.copy(nota = null)
    }

    fun ultimaRevisao(servicos: List<Servico>): Servico? = servicos.filter { it.revisao && it.pecas.isNotEmpty() }.maxWithOrNull(ORDEM)

    /** O que mostrar no lugar do serviço em listas e no relatório. */
    fun titulo(s: Servico): String = when {
        s.revisao -> "Revisão"
        s.pecas.isEmpty() -> "Mão de obra"
        s.pecas.size == 1 -> s.pecas[0].nome
        s.pecas.size == 2 -> "${s.pecas[0].nome} e ${Textos.minuscula(s.pecas[1].nome)}"
        else -> "${s.pecas[0].nome} e mais ${s.pecas.size - 1}"
    }
}
