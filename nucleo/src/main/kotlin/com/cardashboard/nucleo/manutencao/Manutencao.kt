package com.cardashboard.nucleo.manutencao

import com.cardashboard.nucleo.contratos.LeituraHodometro
import com.cardashboard.nucleo.contratos.Peca
import com.cardashboard.nucleo.contratos.PlanoRevisao
import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.contratos.Trip
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/** Uma viagem vista pela manutenção: o dia em que começou e o que rodou. */
data class Rodada(val dia: LocalDate, val trip: Trip)

data class PecaEmUso(val peca: Peca, val servico: Servico, val prazo: Prazo)

/** Quanto rodou a peça que um serviço tirou do carro. [atual] é a que está nele hoje. */
data class Substituida(val km: Double, val atual: Boolean)

/** Uma troca e quanto ela durou. A primeira da lista ainda está em uso. */
data class Troca(val servico: Servico, val km: Double, val meses: Int, val emUso: Boolean)

/** O que o app calcula para a hora de um serviço, sem contar com o que o próprio serviço informou. */
data class Momento(
    /** Nulo se o motorista ainda não informou nenhum hodômetro. */
    val calculadoKm: Double?,
    /** O calculado é o de agora, e não o da hora do serviço. */
    val deHoje: Boolean,
    /** O serviço foi lançado no próprio dia: até um valor menor que o calculado informa o hodômetro. */
    val noDia: Boolean,
    /** O motorista leu o painel depois do serviço, o que vale mais que qualquer conta. */
    val superado: Boolean,
    /** Km medidos no mesmo dia até ali: a oficina pode ter anotado antes deles. */
    val antesKm: Double,
    /** Km medidos desde o último hodômetro informado. */
    val medidoKm: Double,
    /** De quando seria a leitura informada pelo serviço, e os km medidos entre ele e ela. */
    val tMs: Long,
    val rodadoKm: Double,
    val depoisKm: Double,
)

/** Hodômetro, revisão e desgaste (RF-24 a RF-27). */
object Manutencao {
    private const val DIAS_RITMO = 60L
    private const val MINIMO_DIAS = 7L
    private const val MINIMO_KM_DIA = 1.0
    /** Quanto um hodômetro digitado pode passar do calculado sem pedir para conferir. */
    private const val FOLGA_KM = 2_000.0
    /** O mesmo para um serviço lançado em outro dia. A oficina arredonda, e as viagens daquele dia contam de modos diferentes. */
    private const val FOLGA_DIA_KM = 30.0
    private val ORDEM = compareBy<Servico>({ it.dia }, { it.hodometroKm }, { it.id })

    /** Quanto a distância medida pelo leitor pode passar da do painel. */
    private fun aMais(medidoKm: Double) = maxOf(50.0, medidoKm * 0.05)

    // Hodômetro (RF-25)

    /** Km inteiros, como no painel do carro. Nulo até o motorista informar o primeiro valor. */
    fun hodometro(ultima: LeituraHodometro?, rodadoKm: Double): Double? =
        ultima?.let { floor(it.hodometroKm + (rodadoKm - it.rodadoKm).coerceAtLeast(0.0) + 1e-6) }

    /** [leituras] vem da mais antiga para a mais nova, e [rodouDesde] soma o que o app mediu do começo de um dia até agora. */
    fun momento(s: Servico, servicos: List<Servico>, leituras: List<LeituraHodometro>, rodadoKm: Double, agoraMs: Long, zona: ZoneId, rodouDesde: (LocalDate) -> Double): Momento {
        fun dia(ms: Long) = Instant.ofEpochMilli(ms).atZone(zona).toLocalDate()
        /** O que um serviço informou vale pelo dia dele, mesmo lançado depois. */
        fun dia(l: LeituraHodometro) = servicos.firstOrNull { it.id == l.servico }?.dia ?: dia(l.tMs)
        val hoje = dia(agoraMs)
        val (proprias, outras) = leituras.partition { s.id != 0L && it.servico == s.id }
        val sua = proprias.lastOrNull()?.takeIf { dia(it.tMs) == s.dia }
        val ultima = outras.lastOrNull()
        val agora = hodometro(ultima, rodadoKm)
        val medido = ultima?.let { (rodadoKm - it.rodadoKm).coerceAtLeast(0.0) } ?: 0.0
        val depois = rodouDesde(s.dia.plusDays(1))
        return when {
            ultima != null && if (sua != null) ultima.tMs > sua.tMs else dia(ultima) > s.dia -> Momento(agora, true, false, true, 0.0, medido, agoraMs, rodadoKm, depois)
            sua != null -> Momento(hodometro(ultima, sua.rodadoKm), s.dia == hoje, true, false, (rodouDesde(s.dia) - (rodadoKm - sua.rodadoKm)).coerceAtLeast(0.0), medido, sua.tMs, sua.rodadoKm, 0.0)
            s.dia == hoje -> Momento(agora, true, true, false, rodouDesde(hoje), medido, agoraMs, rodadoKm, 0.0)
            else -> Momento(agora?.let { floor(it - depois + 1e-6) }, false, false, false, rodouDesde(s.dia) - depois, medido, agoraMs, rodadoKm, depois)
        }
    }

    /** O serviço já marcava mais do que o app calcula para aquela hora: houve viagens sem o leitor. */
    private fun atrasado(s: Servico, m: Momento) = s.hodometroKm > m.calculadoKm!! + if (m.noDia || m.superado) 0.0 else maxOf(FOLGA_DIA_KM, m.depoisKm * 0.03)

    /**
     * O hodômetro que um serviço informa, ou nulo se ele não corrige nada.
     * No próprio dia, vale um valor que não cabe nas viagens dele. Lançado depois, só um que prove que o app está atrasado.
     */
    fun leituraDe(s: Servico, m: Momento): LeituraHodometro? {
        val nada = if (m.calculadoKm == null) !m.noDia else !atrasado(s, m) && (!m.noDia || s.hodometroKm >= m.calculadoKm - m.antesKm - 1)
        return if (nada) null else LeituraHodometro(m.tMs, s.hodometroKm + m.depoisKm, m.rodadoKm, s.id)
    }

    /**
     * O hodômetro do cadastro também serve de começo da contagem. No mesmo dia, a correção vale para os dois.
     * Depois, só um valor que não cabe nos [rodouKm] medidos desde o cadastro prova que ele estava errado:
     * um maior pode ser de viagens sem o leitor. Nulo se não há o que mudar.
     */
    fun corrigirInicio(plano: PlanoRevisao, antesKm: Double, novoKm: Double, rodouKm: Double, hoje: LocalDate): PlanoRevisao? = when {
        novoKm == antesKm -> null
        plano.dia == hoje -> plano.hodometroKm + novoKm - antesKm
        novoKm < plano.hodometroKm + rodouKm - aMais(rodouKm) -> novoKm - rodouKm
        else -> null
    }?.let { plano.copy(hodometroKm = floor(it.coerceAtLeast(0.0) + 1e-6)) }

    /** Motivo para o motorista conferir o hodômetro digitado, ou nulo se está coerente. */
    fun conferir(novo: Servico, outros: List<Servico>, m: Momento): String? {
        val resto = outros.filter { it.id != novo.id }
        resto.filter { it.dia < novo.dia && it.hodometroKm > novo.hodometroKm }.maxByOrNull { it.hodometroKm }
            ?.let { return "É menos que os ${Textos.km(it.hodometroKm)} do serviço de ${Textos.data(it.dia)}, que é anterior." }
        resto.filter { it.dia > novo.dia && it.hodometroKm < novo.hodometroKm }.minByOrNull { it.hodometroKm }
            ?.let { return "É mais que os ${Textos.km(it.hodometroKm)} do serviço de ${Textos.data(it.dia)}, que é posterior." }
        val calculado = m.calculadoKm ?: return null
        val quando = if (m.deHoje) "hoje" else "para esse dia"
        if (!m.noDia && atrasado(novo, m)) return "É mais que os ${Textos.km(calculado)} que o app calcula $quando. Se estiver certo, o hodômetro do app também será corrigido."
        // Para cima, pode ser de viagens sem o leitor. Para baixo, só o que o leitor mede a mais.
        val menor = !m.superado && novo.hodometroKm < calculado - m.antesKm - aMais(m.medidoKm)
        return if (menor || novo.hodometroKm > calculado + FOLGA_KM) "O app calcula ${Textos.km(calculado)} $quando." else null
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
        return Prazo(desde, km, hoje, (hodometroKm - km).coerceAtLeast(0.0), plano.cadaKm, plano.cadaMeses, ritmoKmDia)
    }

    // Desgaste (RF-27)

    /** Para comparar nomes sem depender de acento, maiúscula ou espaço a mais. */
    fun chave(nome: String): String =
        Normalizer.normalize(nome.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ")

    /** A última de cada peça, acompanhada ou não. Se um serviço tem a mesma peça duas vezes, vale a acompanhada. */
    fun emUso(servicos: List<Servico>, hodometroKm: Double, hoje: LocalDate, ritmoKmDia: Double? = null): List<PecaEmUso> =
        servicos.sortedWith(ORDEM.reversed()).flatMap { s -> s.pecas.sortedByDescending { it.acompanhar }.map { it to s } }.distinctBy { chave(it.first.nome) }
            .map { (p, s) -> PecaEmUso(p, s, Prazo(s.dia, s.hodometroKm, hoje, (hodometroKm - s.hodometroKm).coerceAtLeast(0.0), p.limiteKm, p.limiteMeses, ritmoKmDia)) }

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

    /** A peça que [novo] tira do carro, ou nulo se for a primeira. */
    fun substitui(nome: String, novo: Servico, servicos: List<Servico>): Substituida? {
        val k = chave(nome)
        val (antes, depois) = servicos.filter { it.id != novo.id && it.pecas.any { p -> chave(p.nome) == k } }.partition { ORDEM.compare(it, novo.copy(id = Long.MAX_VALUE)) < 0 }
        return antes.maxWithOrNull(ORDEM)?.let { Substituida((novo.hodometroKm - it.hodometroKm).coerceAtLeast(0.0), atual = novo.id == 0L && depois.isEmpty()) }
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
        s.pecas.size == 1 -> s.pecas[0].let { if (it.quantidade > 1) "${it.nome} (${it.quantidade})" else it.nome }
        s.pecas.size == 2 -> "${s.pecas[0].nome} e ${Textos.minuscula(s.pecas[1].nome)}"
        else -> "${s.pecas[0].nome} e mais ${s.pecas.size - 1}"
    }
}
