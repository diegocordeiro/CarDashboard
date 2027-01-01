package com.cardashboard.app.telas

import android.view.Gravity
import android.view.View
import android.widget.CompoundButton
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.cardashboard.app.Central
import com.cardashboard.app.Oficina
import com.cardashboard.app.R
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.Avisador
import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.contratos.Peca
import com.cardashboard.nucleo.manutencao.Etapa
import com.cardashboard.nucleo.manutencao.Manutencao
import com.cardashboard.nucleo.manutencao.PecaEmUso
import com.cardashboard.nucleo.manutencao.Textos
import com.cardashboard.nucleo.manutencao.Troca

/** Uma peça que está no carro: quanto rodou, quanto duraram as anteriores e o aviso (RF-27). */
class TelaPecaEmUso(t: MainActivity, private val carro: Carro, private val nome: String) : Tela(t) {
    private val o = Oficina(carro)
    private val uso = o.peca(nome)

    override fun montar(): View = tela.run {
        coluna(18) {
            val x = uso
            if (x == null) { cheio(topo(nome, "")); cheio(vazio("Esta peça não está mais em nenhum serviço", "Ela pode ter sido removida ou mudado de nome.")); return@coluna }
            val p = x.prazo
            cheio(topo(x.peca.nome, "Desde ${Textos.data(x.servico.dia)} · ${Textos.km(x.servico.hodometroKm)}"))
            cheio(coluna(14) {
                addView(texto("", 72f, forte = true).apply { text = comUnidade(Textos.numero(p.rodouKm), "km rodados", tam = 0.31f) })
                if (p.fracao != null) {
                    cheio(ProporcaoView(context, p.etapa.cor, Tema.LINHA).apply { fracao = if (p.porKm) p.fracaoKm!! else p.fracaoTempo!!; background = forma(context, Tema.LINHA, 5); clipToOutline = true }, dp(20))
                    cheio(linha(12) {
                        peso(texto(Textos.falta(p)!!, 17f, if (p.etapa == Etapa.EM_DIA) Tema.texto else p.etapa.cor, true))
                        addView(texto(if (p.porKm) "Troca aos ${Textos.km(p.limiteKm!!)}" else "Vale até ${Textos.data(p.vence!!)}", 17f, Tema.CLARO))
                    })
                }
            })
            val trocas = Manutencao.trocas(nome, o.servicos, o.hodometroKm!!, o.hoje)
            if (trocas.size > 1) cheio(duracoes(trocas))
            cheio(aviso(x)); cheio(compra(x))
        }
    }

    override fun rodape(): View? = uso?.let { tela.botao("Registrar troca", true) { tela.registrarServico(carro, it.peca) } }

    private fun duracoes(t: List<Troca>) = tela.run {
        cartao(14) {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            cheio(texto("Quanto durou cada troca", 18f, forte = true).apply { isAccessibilityHeading = true })
            val teto = t.maxOf { it.km }.coerceAtLeast(1.0)
            t.take(8).forEach { x ->
                cheio(linha(12) {
                    gravity = Gravity.TOP
                    addView(texto(Textos.maiuscula(Textos.mesAno(x.servico.dia)), 17f, forte = true), dp(104), LinearLayout.LayoutParams.WRAP_CONTENT)
                    peso(coluna(5) {
                        cheio(CustoView(context, 0.0, x.km / teto, if (x.emUso) Tema.azul else Tema.ABAIXO), dp(16))
                        cheio(linha(8) { peso(texto(Textos.km(x.km), 16f)); addView(texto(if (x.emUso) "em uso" else Textos.duracao(x.meses), 16f, Tema.suave)) })
                    })
                })
            }
            val prontas = t.filter { !it.emUso }
            if (prontas.size > 1) { cheio(divisoria(Tema.BOTAO, 0)); cheio(texto("Em média, uma troca durou ${Textos.km(prontas.sumOf { it.km } / prontas.size)}.", 16f, Tema.CLARO)) }
        }
    }

    private fun aviso(x: PecaEmUso) = tela.run {
        val temLimite = x.prazo.fracao != null
        cartaoLink(
            null, if (!x.peca.acompanhar) "Sem acompanhar" else if (temLimite) "Aviso ligado" else "Sem aviso",
            if (!x.peca.acompanhar) "Não aparece no desgaste das peças" else if (temLimite) Textos.intervalo(x.peca.limiteKm, x.peca.limiteMeses) else "Só mostra quanto a peça já rodou", "Mudar",
        ) { abrir { TelaLimite(tela, carro, nome) } }
    }

    private fun compra(x: PecaEmUso) = tela.run {
        val q = x.peca.quantidade; val nota = x.peca.nota
        val custo = if (q > 1) "$q × ${Formato.reais(x.peca.precoCada)} = ${Formato.reais(x.peca.custo)}" else if (x.peca.custo > 0) Formato.reais(x.peca.custo) else "Sem valor informado"
        if (nota != null) cartaoLink(R.drawable.ic_nota, "Nota fiscal", custo, "Abrir") { abrirNota(nota) }
        else cartaoLink(null, "Compra sem nota fiscal", custo, "Ver serviço") { abrirServico(rascunhoDe(carro, x.servico)) }
    }

    private fun MainActivity.cartaoLink(figura: Int?, titulo: String, sub: String, acao: String, f: () -> Unit) = linha(14) {
        background = forma(context, Tema.CARTAO, 16); setPadding(dp(16), dp(16), dp(16), dp(16))
        figura?.let { addView(ImageView(context).apply { setImageResource(it); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, dp(44), dp(56)) }
        peso(coluna(4) { addView(texto(titulo, 18f, forte = true)); addView(texto(sub, 16f, Tema.suave)) })
        addView(link(acao, f).apply { contentDescription = "$acao: $titulo" })
    }
}

/** "Acompanhar o desgaste" e os limites, ao registrar uma peça e ao mudar o aviso dela. */
class Acompanhar(t: MainActivity, ligado: Boolean, km: String, meses: String, private val mudou: (Boolean, String, String) -> Unit = { _, _, _ -> }) {
    var ligado = ligado; private set
    private var textoKm = km; private var textoMeses = meses
    private val limites = Intervalo(t, "Trocar a cada", "", km, meses) { a, b -> textoKm = a; textoMeses = b; mudou(this.ligado, a, b) }
    private val dentro = t.coluna(10) { cheio(limites.view); cheio(context.texto("O app avisa 1.000 km ou 30 dias antes. Sem limite, só mostra quanto a peça já rodou.", 16f, Tema.suave)) }
    private val chave = t.chave("Acompanhar o desgaste", ligado) { v -> this.ligado = v; mostrar(view); mudou(v, textoKm, textoMeses) }
    val view: View = t.cartao(10) { cheio(chave); cheio(dentro) }.also { mostrar(it) }

    private fun mostrar(v: View) { dentro.visibility = if (ligado) View.VISIBLE else View.GONE; v.setPadding(v.context.dp(16), v.context.dp(8), v.context.dp(16), v.context.dp(if (ligado) 16 else 8)) }
    fun por(p: Peca) { (chave as CompoundButton).isChecked = p.acompanhar; limites.por(p.limiteKm, p.limiteMeses) }
    fun conferir() = !ligado || limites.conferir(exige = false)
    fun em(p: Peca) = p.copy(acompanhar = ligado, limiteKm = limites.km.takeIf { ligado }, limiteMeses = limites.meses.takeIf { ligado })
}

/** Muda o aviso de uma peça sem mexer no resto do serviço (RF-28). */
class TelaLimite(t: MainActivity, private val carro: Carro, nome: String) : Tela(t) {
    override val temCampos = true
    override val semAbas = true
    private val o = Oficina(carro)
    private val uso = o.peca(nome)!!
    private val acompanhar = Acompanhar(t, uso.peca.acompanhar, uso.peca.limiteKm?.let(Textos::numero) ?: "", uso.peca.limiteMeses?.toString() ?: "")

    override fun montar(): View = tela.run { coluna(18) { cheio(cabecalho(uso.peca.nome, "Cancelar")); cheio(acompanhar.view) } }

    override fun rodape(): View = tela.botao("Salvar", true) {
        if (acompanhar.conferir()) {
            Central.salvarServico(carro, uso.servico.copy(pecas = uso.servico.pecas.map { if (Manutencao.chave(it.nome) == Manutencao.chave(uso.peca.nome)) acompanhar.em(it) else it }))
            Avisador.tirar(tela, carro.id)
            tela.voltar()
        }
    }
}
