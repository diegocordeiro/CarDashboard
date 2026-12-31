package com.cardashboard.nucleo.manutencao

import com.cardashboard.nucleo.contratos.PlanoRevisao
import com.cardashboard.nucleo.contratos.Servico
import java.time.LocalDate

/** A revisão ou uma peça, com o quanto falta. [chave] muda quando a contagem recomeça. */
data class ItemAviso(val chave: String, val nome: String, val prazo: Prazo)

data class Aviso(val titulo: String, val texto: String)

/** Decide o que avisar e quando (RF-28). */
object Avisos {
    /** Tudo que tem limite, do mais urgente ao menos. Em empate, a revisão vem primeiro. */
    fun itens(plano: PlanoRevisao?, servicos: List<Servico>, hodometroKm: Double, hoje: LocalDate, ritmoKmDia: Double?): List<ItemAviso> {
        val revisao = plano?.let { Manutencao.proximaRevisao(it, servicos, hodometroKm, hoje, ritmoKmDia) }?.let { ItemAviso("revisao:${it.desde}", "Revisão", it) }
        val pecas = Manutencao.desgaste(servicos, hodometroKm, hoje, ritmoKmDia).filter { it.prazo.fracao != null }
            .map { ItemAviso("${Manutencao.chave(it.peca.nome)}:${it.servico.dia}:${it.servico.hodometroKm.toLong()}", it.peca.nome, it.prazo) }
        return (listOfNotNull(revisao) + pecas).sortedWith(compareByDescending<ItemAviso> { it.prazo.etapa }.thenByDescending { it.prazo.fracao })
    }

    /** O aviso a mostrar, ou nulo se nada mudou desde o último. [avisadas] guarda a etapa já avisada de cada chave. */
    fun novo(itens: List<ItemAviso>, avisadas: Map<String, Etapa>): Aviso? {
        val pendentes = itens.filter { it.prazo.etapa != Etapa.EM_DIA }
        val novos = pendentes.filter { it.prazo.etapa > (avisadas[it.chave] ?: Etapa.EM_DIA) }
        val principal = novos.firstOrNull() ?: return null
        val outros = pendentes - principal
        return Aviso(Textos.tituloAviso(principal), listOfNotNull(
            principal.prazo.takeIf { it.etapa == Etapa.PASSOU }?.let { p -> if (p.porKm) "${Textos.andamento(p)}." else "O prazo terminou em ${Textos.data(p.vence!!)}." },
            outros.takeIf { it.isNotEmpty() }?.let { l -> "Também na hora: ${l.joinToString(", ") { it.nome }}." },
            principal.prazo.takeIf { it.etapa == Etapa.PERTO }?.provavel?.let { d -> if (principal.prazo.porKm) "No seu ritmo, por volta de ${Textos.diaMes(d)}." else "O prazo termina em ${Textos.data(d)}." },
        ).joinToString(" "))
    }

    /** O que guardar depois de avisar. Uma etapa que voltou atrás pode avisar de novo. */
    fun etapas(itens: List<ItemAviso>): Map<String, Etapa> = itens.associate { it.chave to it.prazo.etapa }
}
