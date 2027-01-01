package com.cardashboard.app.telas

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import com.cardashboard.app.Central
import com.cardashboard.app.Oficina
import com.cardashboard.app.R
import com.cardashboard.app.dados.Rascunho
import com.cardashboard.app.dados.RascunhoPeca
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.Avisador
import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.contratos.Peca
import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.manutencao.Etapa
import com.cardashboard.nucleo.manutencao.Manutencao
import com.cardashboard.nucleo.manutencao.Textos
import java.time.LocalDate

/** "52,90", e nada quando não há valor: o campo vazio é mais fácil de preencher que um zero. */
private fun digitado(v: Double) = if (v > 0) Formato.n(v, 2).replace(".", "") else ""

/** Um serviço de hoje, já com o hodômetro calculado. Começa como revisão se ela estiver na hora e [revisao] permitir. */
fun rascunhoNovo(carro: Carro, revisao: Boolean): Rascunho {
    val o = Oficina(carro)
    return Rascunho(carro.id, 0, revisao && o.revisao?.let { it.etapa != Etapa.EM_DIA } == true, o.hoje, o.hodometroKm?.let(Textos::numero) ?: "", "", emptyList())
}

/** Para corrigir um serviço gravado. Uma correção que ficou pela metade continua de onde parou. */
fun rascunhoDe(carro: Carro, s: Servico): Rascunho {
    val novo = Rascunho(carro.id, s.id, s.revisao, s.dia, Textos.numero(s.hodometroKm), digitado(s.maoDeObra), s.pecas).apply {
        s.pecas.map { it.nota }.distinct().singleOrNull()?.let { if (s.pecas.size > 1) notaComum = it }
    }
    return Rascunho.ler(Central.config.rascunho(novo.chave))?.takeIf { it.mesmoComeco(novo) } ?: novo
}

/** Guarda o que está sendo preenchido ou, se não há o que guardar, tira o que havia. */
internal fun guardarRascunho(r: Rascunho, mudou: Boolean) = Central.config.guardarRascunho(r.chave, if (mudou) r.texto() else null)

/** Registrar ou corrigir um serviço (RF-24). */
class TelaServico(t: MainActivity, private val r: Rascunho) : Tela(t) {
    override val temCampos = true
    override val semAbas = true
    override val marca = MARCA + r.chave
    private val carro = Central.banco.carros().firstOrNull { it.id == r.carro } ?: Central.carro
    private val o = Oficina(carro)
    /** Como o serviço está gravado, ou nulo se for novo. */
    private val salvo = o.servicos.firstOrNull { it.id == r.id }
    private val noTempo by lazy { o.noTempoSem(r.id) }
    private val tipo = t.coluna {}
    private val efeito = t.texto("", 16f, Tema.suave)
    private val km = Campo(t, "Hodômetro", r.hodometro, TipoCampo.KM) { r.hodometro = it }
    private val dica = t.texto("", 16f, Tema.suave)
    private val dia = CampoData(t, "Data", r.dia) { r.dia = it; sugerir() }
    private val pecas = t.coluna {}
    private val obra = Campo(t, "Mão de obra (R$)", r.maoDeObra, TipoCampo.REAIS) { r.maoDeObra = it; somar() }
    private val total = t.texto("", 30f, forte = true).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; minHeight = t.dp(60); maxLines = 1 }

    override fun montar(): View = tela.run {
        coluna(20) {
            cheio(cabecalho(if (r.id == 0L) "Registrar serviço" else "Corrigir serviço", "Cancelar"))
            if (r.retomado) cheio(linha(12) {
                peso(texto("Continuando de onde você parou.", 16f, Tema.CLARO))
                addView(link("Começar de novo") { guardarRascunho(r, false); voltar(); if (r.id == 0L) registrarServico(carro) else salvo?.let { abrirServico(rascunhoDe(carro, it)) } })
            })
            cheio(coluna(8) { cheio(tipo); cheio(efeito) })
            cheio(coluna(8) { cheio(linha(12) { peso(dia.view); peso(km.view) }); cheio(dica) })
            cheio(coluna(8) {
                val ultima = Manutencao.ultimaRevisao(o.servicos.filter { it.id != r.id })
                cheio(trecho("Peças", if (ultima == null || r.id != 0L) null else link("Copiar da última revisão") { copiar(ultima) }))
                cheio(pecas)
            })
            cheio(linha(12) { gravity = Gravity.BOTTOM; peso(obra.view); peso(coluna(6) { cheio(texto("Total", 16f, Tema.suave).apply { gravity = Gravity.END }); cheio(total) }) })
            if (r.id != 0L) cheio(botao("Excluir serviço") {
                avisar("Excluir este serviço?", "O desgaste das peças, a próxima revisão e os custos são refeitos sem ele. Não é possível desfazer.", "Excluir", "Cancelar") { Central.excluirServico(carro.id, r.id); sair("Serviço excluído") }
            })
            pintarTipo(); pintarPecas(); explicar()
        }
    }

    override fun rodape(): View = tela.botao(if (r.id == 0L) "Salvar serviço" else "Salvar correção", true) { salvar() }

    override fun guardar() = guardarRascunho(r, r.mudou)

    override fun podeSair(): Boolean {
        if (!r.mudou) { guardarRascunho(r, false); return true }
        tela.avisar(if (r.id == 0L) "Descartar este serviço?" else "Descartar as mudanças?", "O que você preencheu será perdido.", "Descartar", "Continuar") { guardarRascunho(r, false); tela.voltar() }
        return false
    }

    private fun pintarTipo() {
        tipo.removeAllViews()
        tipo.cheio(tela.escolha(listOf("Revisão", "Outro serviço"), if (r.revisao) 0 else 1) { r.revisao = it == 0; pintarTipo() })
        efeito.text = if (r.revisao) "A contagem da próxima revisão recomeça." else "A contagem da próxima revisão continua."
    }

    /** Em um serviço novo, o hodômetro acompanha a data enquanto o motorista não digitar outro. O que já foi gravado só ele muda. */
    private fun sugerir() {
        val novo = noTempo?.em(r.dia)?.let(Textos::numero) ?: ""
        if (km.vazio || salvo == null && km.valor == r.sugerido) km.valor = novo
        r.sugerido = novo
        explicar()
    }

    private fun explicar() {
        dica.text = when {
            salvo != null -> "O que o painel marcava no dia do serviço." + if (r.dia == salvo.dia || r.sugerido.isEmpty() || r.sugerido == km.valor) "" else " O app estima ${r.sugerido} km nessa data."
            r.dia == o.hoje -> "Calculado pelo app. Confira no painel do carro."
            r.sugerido.isEmpty() -> "Informe o que o painel marcava nesse dia. Costuma estar na nota da oficina."
            else -> "Estimado para esse dia. Costuma estar na nota da oficina."
        }
    }

    private fun pintarPecas() = tela.run {
        pecas.removeAllViews()
        pecas.cheio(coluna {
            background = forma(context, Tema.CARTAO, 16)
            r.pecas.forEachIndexed { i, p -> cheio(peca(p) { r.peca = rascunhoDaPeca(p, i, r); abrir { TelaPeca(tela, r) } }); cheio(divisoria(Tema.BOTAO, 0)) }
            cheio(linha(8) {
                gravity = Gravity.CENTER; minimumHeight = dp(56); isClickable = true; isFocusable = true; background = tocavel(null)
                addView(icone(R.drawable.ic_mais, Tema.azul, 22)); addView(texto("Adicionar peça", 18f, Tema.azul, true))
                setOnClickListener { r.peca = RascunhoPeca(-1, nota = r.notaComum); abrir { TelaPeca(tela, r) } }
            })
        })
        somar()
    }

    private fun peca(p: Peca, acao: () -> Unit) = tela.run {
        linha(12) {
            background = tocavel(null); setPadding(dp(16), dp(13), dp(16), dp(13)); isClickable = true; isFocusable = true; setOnClickListener { acao() }
            peso(coluna(4) {
                addView(texto(p.nome, 18f, forte = true))
                if (p.quantidade > 1) addView(texto("${p.quantidade} × ${Formato.reais(p.precoCada)}", 16f, Tema.suave))
                addView(linha(4) {
                    if (p.nota != null) addView(icone(R.drawable.ic_clipe, Tema.suave, 17))
                    addView(texto(if (p.nota != null) "nota" else "sem nota", 16f, Tema.suave))
                    if (p.acompanhar) {
                        addView(icone(R.drawable.ic_sino, Tema.suave, 17), LinearLayout.LayoutParams(dp(17), dp(17)).apply { leftMargin = dp(8) })
                        addView(texto(p.limiteKm?.let(Textos::km) ?: p.limiteMeses?.let { Textos.duracao(it) } ?: "acompanhar", 16f, Tema.suave))
                    }
                })
            })
            addView(texto(if (p.custo > 0) Formato.reais(p.custo) else "–", 20f, forte = true))
        }
    }

    private fun somar() { total.text = Formato.reais(r.pecas.sumOf { it.custo } + (obra.reais ?: 0.0)) }

    /** Quem copia a última revisão está fazendo outra. As notas ficam de fora: são de outra compra. */
    private fun copiar(s: Servico) {
        val novas = s.pecas.filter { p -> r.pecas.none { Manutencao.chave(it.nome) == Manutencao.chave(p.nome) } }.map { it.copy(nota = r.notaComum) }
        r.revisao = true; pintarTipo()
        if (novas.isEmpty()) return tela.avisar("Nada para copiar", "As peças da última revisão já estão na lista.")
        r.pecas += novas; pintarPecas()
        Toast.makeText(tela, "Confira os preços: são os de ${Textos.data(s.dia)}", Toast.LENGTH_LONG).show()
    }

    private fun salvar() {
        val h = km.km; val mao = if (obra.vazio) 0.0 else obra.reais
        when {
            h == null -> km.marcar("Informe o hodômetro")
            mao == null -> obra.marcar("Informe um valor válido")
            !r.revisao && r.pecas.isEmpty() && mao <= 0 -> tela.avisar("O que foi feito?", "Adicione uma peça ou o valor da mão de obra.")
            else -> {
                val s = Servico(r.id, r.dia, h, r.revisao, mao, r.pecas.toList())
                val concluir = { Central.salvarServico(carro, s); sair(if (r.id == 0L) "Serviço registrado" else "Serviço corrigido") }
                val agora = Oficina(carro) // o dia pode ter virado com a tela aberta
                val motivo = if (salvo != null && salvo.dia == s.dia && salvo.hodometroKm == h) null else Manutencao.conferir(s, agora.servicos, agora.momento(s))
                if (motivo == null) concluir() else tela.avisar("Confira o hodômetro", "Você informou ${Textos.km(h)}. $motivo", "Salvar assim", "Corrigir") { concluir() }
            }
        }
    }

    private fun sair(aviso: String) {
        guardarRascunho(r, false)
        Avisador.tirar(tela, carro.id)
        tela.voltar()
        Toast.makeText(tela, aviso, Toast.LENGTH_SHORT).show()
    }

    companion object { /** Seguida da chave do rascunho. */ const val MARCA = "servico:" }
}
