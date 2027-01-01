package com.cardashboard.nucleo.manutencao

import com.cardashboard.nucleo.contratos.PlanoRevisao
import com.cardashboard.nucleo.contratos.Servico
import java.time.LocalDate

/** A revisão ou uma peça, com o quanto falta. [chave] muda quando a contagem recomeça. */
data class ItemAviso(val chave: String, val nome: String, val prazo: Prazo) { val revisao get() = chave.startsWith("revisao:") }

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
        val detalhe = Textos.detalhe(principal.prazo)
        val resto = outros.takeIf { it.isNotEmpty() }?.let { l -> "${Textos.juntar(l.map { it.nome })} também ${if (l.size == 1) "está" else "estão"} na hora" }
        return Aviso(Textos.tituloAviso(principal), (if (principal.prazo.etapa == Etapa.PASSOU) listOf(detalhe, resto) else listOf(resto, detalhe)).filterNotNull().joinToString(" ") { "$it." })
    }

    /** O que guardar depois de avisar. Uma etapa que voltou atrás pode avisar de novo. */
    fun etapas(itens: List<ItemAviso>): Map<String, Etapa> = itens.associate { it.chave to it.prazo.etapa }
}
