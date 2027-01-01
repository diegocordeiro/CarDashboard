package com.cardashboard.app

import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.contratos.PlanoRevisao
import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.manutencao.Avisos
import com.cardashboard.nucleo.manutencao.Custos
import com.cardashboard.nucleo.manutencao.Etapa
import com.cardashboard.nucleo.manutencao.HodometroNoTempo
import com.cardashboard.nucleo.manutencao.ItemAviso
import com.cardashboard.nucleo.manutencao.Manutencao
import com.cardashboard.nucleo.manutencao.Momento
import com.cardashboard.nucleo.manutencao.PecaEmUso
import com.cardashboard.nucleo.manutencao.Prazo
import com.cardashboard.nucleo.manutencao.Rodada
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Um retrato da manutenção de um carro, para as telas e os avisos fazerem as mesmas contas. */
class Oficina(val carro: Carro) {
    val zona: ZoneId = ZoneId.systemDefault()
    val hoje: LocalDate = LocalDate.now(zona)
    private val emUso = carro.id == Central.carro.id
    private val estado by lazy { if (emUso) null else Central.banco.estado(carro.id) }
    private val leituras = Central.banco.manutencao.leituras(carro.id)
    private val rodadoKm = if (emUso) Central.rodadoKm else estado?.rodado?.km ?: 0.0

    val plano: PlanoRevisao? = Central.banco.manutencao.plano(carro.id)
    val servicos: List<Servico> = Central.banco.manutencao.servicos(carro.id)
    /** Km no painel do carro, ou nulo até o motorista informar. */
    val hodometroKm: Double? = Manutencao.hodometro(leituras.lastOrNull(), rodadoKm)

    /** As viagens gravadas e a atual, que o banco só recebe quando a próxima começa. */
    val rodadas: List<Rodada> by lazy {
        val a = if (emUso) Central.painel.a else estado?.a ?: Trip()
        Central.banco.viagens(carro.id, "A", Int.MAX_VALUE).map { Rodada(dia(it.comecoMs), it.trip) } + listOfNotNull(if (a.km > 0 && a.inicioMs > 0) Rodada(dia(a.inicioMs), a) else null)
    }
    /** Km medidos do começo de [dia] até agora. As amostras incluem uma viagem que o motorista zerou. */
    fun rodouDesdeKm(dia: LocalDate): Double = maxOf(rodadas.filter { it.dia >= dia }.sumOf { it.trip.km }, Central.banco.kmDesde(carro.id, dia.atStartOfDay(zona).toInstant().toEpochMilli()))
    private val ritmo by lazy { Manutencao.ritmoKmDia(rodadas, hoje) }

    val revisao: Prazo? by lazy { val p = plano; val km = hodometroKm; if (p == null || km == null) null else Manutencao.proximaRevisao(p, servicos, km, hoje, ritmo) }
    val pecas: List<PecaEmUso> by lazy { hodometroKm?.let { Manutencao.desgaste(servicos, it, hoje, ritmo) }.orEmpty() }
    fun peca(nome: String): PecaEmUso? = hodometroKm?.let { Manutencao.emUso(servicos, it, hoje, ritmo) }?.firstOrNull { Manutencao.chave(it.peca.nome) == Manutencao.chave(nome) }
    val itens: List<ItemAviso> by lazy { hodometroKm?.let { Avisos.itens(plano, servicos, it, hoje, ritmo) }.orEmpty() }
    /** Há algo perto ou vencido. Não lê as viagens, para poder ser visto a toda hora. */
    val temAviso: Boolean get() = hodometroKm?.let { km -> Avisos.itens(plano, servicos, km, hoje, null).any { it.prazo.etapa != Etapa.EM_DIA } } ?: false
    val custos by lazy { Custos(rodadas, servicos) }
    val noTempo: HodometroNoTempo? by lazy { noTempoSem(0) }
    /** O mesmo sem contar com um serviço, para estimar o hodômetro dele em outra data. */
    fun noTempoSem(servico: Long): HodometroNoTempo? = hodometroKm?.let { HodometroNoTempo(leituras.filter { l -> servico == 0L || l.servico != servico }, servicos.filter { s -> s.id != servico }, rodadas, it, hoje, zona) }

    /** O que o app calcula para a hora de um serviço, para conferir o hodômetro dele. */
    fun momento(s: Servico): Momento = Manutencao.momento(s, servicos, leituras, rodadoKm, System.currentTimeMillis(), zona, ::rodouDesdeKm)

    val ultimaLeitura get() = leituras.lastOrNull()
    fun dia(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zona).toLocalDate()
}
