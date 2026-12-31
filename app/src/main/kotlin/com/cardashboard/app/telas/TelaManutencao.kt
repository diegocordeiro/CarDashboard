package com.cardashboard.app.telas

import android.content.Intent
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.cardashboard.app.Central
import com.cardashboard.app.Oficina
import com.cardashboard.app.R
import com.cardashboard.app.dados.Rascunho
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.Avisador
import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.contratos.Peca
import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.manutencao.Etapa
import com.cardashboard.nucleo.manutencao.LinhaCusto
import com.cardashboard.nucleo.manutencao.Manutencao
import com.cardashboard.nucleo.manutencao.PecaEmUso
import com.cardashboard.nucleo.manutencao.Prazo
import com.cardashboard.nucleo.manutencao.Textos
import java.time.LocalDate

val Etapa.cor get() = when (this) { Etapa.EM_DIA -> Tema.azul; Etapa.PERTO -> Tema.laranja; Etapa.PASSOU -> Tema.CORAL }

/** Próxima revisão, desgaste das peças, serviços e custos (RF-24 a RF-29). Sem [carroId], é o carro em uso. */
class TelaManutencao(t: MainActivity, private val carroId: Long? = null) : Tela(t) {
    private val carro = Central.banco.carros().firstOrNull { it.id == carroId } ?: Central.carro
    private val o = Oficina(carro)
    private val inicio = if (o.plano == null || o.hodometroKm == null) PrimeiroUso(t, o) else null
    private val montada = situacao()
    override val temCampos = inicio != null

    /** Os números mudam a cada km rodado, então a tela só é refeita nessa hora. */
    override fun atualizar() { if (inicio == null && situacao() != montada) tela.recarregar() }
    private fun situacao(): List<Any?> = listOf(if (carroId == null) Central.carro.id else null, LocalDate.now(), if (carro.id == Central.carro.id) Central.hodometroKm else null)

    override fun montar(): View = inicio?.montar() ?: tela.run {
        coluna(16) {
            cheio(linha(12) {
                peso(coluna(2) { addView(titulo("Manutenção")); if (carro.id != Central.carro.id) addView(texto(carro.nome, 17f, Tema.suave)) })
                addView(coluna(1) {
                    minimumHeight = dp(48); gravity = Gravity.CENTER_VERTICAL; isClickable = true; isFocusable = true; background = tocavel(null)
                    addView(texto(Textos.km(o.hodometroKm!!), 20f, forte = true)); addView(texto("no hodômetro", 16f, Tema.suave)); alinhar(this, Gravity.END)
                    contentDescription = "Hodômetro: ${Textos.km(o.hodometroKm)}. Toque para corrigir."
                    setOnClickListener { abrir { TelaHodometro(tela, carro) } }
                })
            })
            cheio(secoes(listOf("Revisão", "Serviços", "Custos"), secao) { secao = it; recarregar() })
            when (secao) { 0 -> revisao(this); 1 -> servicos(this); else -> custos(this) }
        }
    }

    override fun rodape(): View? = inicio?.rodape() ?: if (secao == 2) null else tela.botao("Registrar serviço", true) { tela.registrarServico(carro) }

    // Revisão e desgaste

    private fun revisao(l: LinearLayout) = tela.run {
        o.revisao?.let { l.cheio(cartaoRevisao(it)) }
        if (!Avisador.permitido(tela) && o.itens.isNotEmpty()) l.cheio(linha(12) {
            peso(texto("As notificações estão desligadas, então o app não consegue avisar você.", 16f, Tema.CLARO))
            addView(link("Ligar") { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) })
        })
        if (o.pecas.isEmpty()) l.cheio(vazio("Desgaste das peças", "Ao registrar um serviço, ligue \"Acompanhar o desgaste\" nas peças que quer ver aqui."))
        else l.cheio(coluna(8) {
            cheio(trecho("Desgaste das peças", texto("km desde a troca", 16f, Tema.suave)))
            cheio(lista(o.pecas) { peca(it) })
        })
    }

    private fun cartaoRevisao(p: Prazo) = tela.run {
        val risco = when (p.etapa) { Etapa.EM_DIA -> 0xFF2F5775.toInt(); Etapa.PERTO -> 0xFF6B5733.toInt(); Etapa.PASSOU -> 0xFF7A4A42.toInt() }
        coluna {
            background = forma(context, when (p.etapa) { Etapa.EM_DIA -> Tema.SELECAO; Etapa.PERTO -> 0xFF31291D.toInt(); Etapa.PASSOU -> 0xFF38211E.toInt() }, 16, p.etapa.cor)
            cheio(coluna(12) {
                setPadding(dp(18), dp(16), dp(18), dp(16))
                cheio(linha(6) {
                    peso(texto("Próxima revisão", 18f, forte = true).apply { isAccessibilityHeading = true })
                    if (p.etapa != Etapa.EM_DIA) { addView(icone(R.drawable.ic_sino, p.etapa.cor, 20)); addView(texto(if (p.etapa == Etapa.PERTO) "Perto da hora" else "Passou da hora", 16f, p.etapa.cor, true)) }
                })
                cheio(coluna(6) { cheio(umaLinha(Textos.falta(p)!!, 44f)); frase(p)?.let { cheio(texto(it, 17f, Tema.CLARO)) } })
                cheio(coluna(8) {
                    p.limiteKm?.let { cheio(medida("Km", p.fracaoKm!!, p.etapaKm, "${Textos.numero(p.rodouKm)} de ${Textos.numero(it)}")) }
                    p.limiteMeses?.let { cheio(medida("Tempo", p.fracaoTempo!!, p.etapaTempo, "${p.meses} de ${if (it == 1) "1 mês" else "$it meses"}")) }
                })
            })
            cheio(divisoria(risco, 18))
            cheio(linha(12) {
                setPadding(dp(18), dp(6), dp(18), dp(6)); minimumHeight = dp(48)
                peso(texto(Textos.vencimento(o.hodometroKm!! - p.rodouKm, p), 16f, Tema.CLARO)); addView(link("Mudar") { abrir { TelaPlano(tela, carro) } }.apply { contentDescription = "Mudar o intervalo da revisão" })
            })
        }
    }

    private fun frase(p: Prazo): String? = when {
        p.etapa == Etapa.PASSOU -> if (p.porKm) Textos.andamento(p) else "O prazo terminou em ${Textos.data(p.vence!!)}"
        p.provavel == null -> null
        p.porKm -> "No seu ritmo, por volta de ${Textos.previsao(p.provavel!!, p.hoje)}"
        else -> "O prazo termina em ${Textos.data(p.provavel!!)}"
    }

    private fun medida(nome: String, fracao: Double, etapa: Etapa, valor: String) = tela.run {
        linha(10) {
            addView(texto(nome, 16f, Tema.CLARO).apply { minWidth = dp(54) })
            peso(ProporcaoView(context, etapa.cor, Tema.fundo).apply { this.fracao = fracao; background = forma(context, Tema.fundo, 5); clipToOutline = true }, altura = dp(14))
            addView(texto(valor, 16f).apply { minWidth = dp(120); gravity = Gravity.END })
        }
    }

    private fun peca(x: PecaEmUso) = tela.run {
        val p = x.prazo
        coluna(8) {
            background = tocavel(null); setPadding(dp(16), dp(12), dp(16), dp(13)); isClickable = true; isFocusable = true; setOnClickListener { abrir { TelaPecaEmUso(tela, carro, x.peca.nome) } }
            cheio(linha(12) {
                peso(coluna(3) { addView(texto(x.peca.nome, 18f, forte = true)); addView(texto(Textos.situacao(p), 16f, if (p.etapa == Etapa.EM_DIA) Tema.suave else p.etapa.cor, p.etapa != Etapa.EM_DIA)) })
                addView(coluna(3) {
                    addView(texto("", 23f, forte = true).apply { text = comUnidade(Textos.numero(p.rodouKm), "km", tam = 0.7f) })
                    addView(texto(if (p.fracao == null) "sem limite" else if (p.porKm) "de ${Textos.numero(p.limiteKm!!)}" else Textos.andamento(p)!!, 16f, Tema.suave)); alinhar(this, Gravity.END)
                })
            })
            p.fracao?.let { f -> cheio(ProporcaoView(context, p.etapa.cor, Tema.BOTAO).apply { fracao = if (p.porKm) p.fracaoKm!! else p.fracaoTempo ?: f; background = forma(context, Tema.BOTAO, 4); clipToOutline = true }, dp(8)) }
        }
    }

    // Serviços

    private fun servicos(l: LinearLayout) = tela.run {
        if (o.servicos.isEmpty()) l.cheio(vazio("Nenhum serviço ainda", "Registre a última revisão ou troca de peça. O que é antigo também vale, e o app sugere o hodômetro do dia."))
        o.servicos.groupBy { it.dia.year }.forEach { (ano, s) ->
            l.cheio(coluna(8) { cheio(trecho("$ano", s.sumOf { it.custo }.takeIf { it > 0 }?.let { texto(Formato.reais(it), 16f, Tema.suave) })); cheio(lista(s) { servico(it) }) })
        }
    }

    private fun servico(s: Servico) = tela.run {
        val notas = s.pecas.mapNotNull { it.nota }.distinct().size
        val semValores = s.pecas.isEmpty() && s.maoDeObra <= 0
        linha(12) {
            background = tocavel(null); setPadding(dp(16), dp(13), dp(16), dp(13)); isClickable = true; isFocusable = true; gravity = Gravity.TOP
            setOnClickListener { abrirServico(rascunhoDe(carro, s)) }
            peso(coluna(3) {
                addView(texto(Manutencao.titulo(s), 18f, forte = true))
                if (s.pecas.size > 2 || s.revisao && s.pecas.isNotEmpty()) addView(texto(Textos.juntar(s.pecas.map { it.nome }), 16f, Tema.CLARO))
                addView(texto("${s.dia.dayOfMonth}/%02d · ${Textos.km(s.hodometroKm)}".format(s.dia.monthValue), 16f, Tema.suave))
            })
            addView(coluna(5) {
                gravity = Gravity.END
                if (semValores) addView(texto("Completar", 16f, Tema.azul, true)) else {
                    addView(texto(Formato.reais(s.custo), 20f, forte = true).apply { gravity = Gravity.END })
                    addView(linha(4) { gravity = Gravity.END or Gravity.CENTER_VERTICAL; if (notas > 0) addView(icone(R.drawable.ic_clipe, Tema.suave, 17)); addView(texto(when (notas) { 0 -> "sem nota"; 1 -> "1 nota"; else -> "$notas notas" }, 16f, Tema.suave)) })
                }
            })
        }
    }

    // Custos

    private fun custos(l: LinearLayout) = tela.run {
        val c = o.custos
        l.cheio(linha(8) { listOf("Mês", "Ano", "Km rodado").forEachIndexed { i, s -> peso(pilula(s, i == modo) { modo = i; aberta = null; recarregar() }, if (i == 2) 1.35f else 1f) } })
        if (c.anos.isEmpty()) { l.cheio(vazio("Nenhum gasto ainda", "Os custos aparecem com a primeira viagem ou o primeiro serviço.")); return@run }
        val ano = anoEscolhido?.takeIf { it in c.anos } ?: c.anos.first()
        val linhas = when (modo) { 0 -> c.meses(ano); 1 -> c.porAno(); else -> c.porFaixa { o.noTempo?.em(it) } }
        val soma = if (modo == 0) c.doAno(ano) else c.medido()
        l.cheio(cartao(14) {
            setPadding(dp(14), dp(14), dp(14), dp(16))
            cheio(linha {
                minimumHeight = dp(48)
                val i = c.anos.indexOf(ano)
                if (modo == 0) addView(seta("‹", "Ano anterior", i < c.anos.lastIndex) { anoEscolhido = c.anos[i + 1]; aberta = null; recarregar() })
                peso(texto(if (modo == 0) "$ano" else soma.nome, 20f, forte = true).apply { gravity = Gravity.CENTER; isAccessibilityHeading = true })
                if (modo == 0) addView(seta("›", "Próximo ano", i > 0) { anoEscolhido = c.anos[i - 1]; aberta = null; recarregar() })
            })
            cheio(linha {
                listOf(Formato.reais(soma.total, 0) to "gastos", Textos.numero(soma.rodado.km) to "km rodados", (soma.porKm?.let { Formato.reais(it) } ?: "–") to "por km")
                    .forEach { (v, s) -> peso(numero(v, s, tam = 25f).also { alinhar(it, Gravity.CENTER_HORIZONTAL) }) }
            })
            cheio(divisoria(Tema.BOTAO, 0))
            cheio(linha(12) { peso(parcela("Combustível", soma.combustivel, COMBUSTIVEL)); peso(parcela("Manutenção", soma.manutencao, Tema.azul)) })
            soma.semPorKm?.takeIf { soma.rodado.km >= 1 }?.let { cheio(texto(Textos.maiuscula(it) + ".", 16f, Tema.suave)) }
        })
        val teto = linhas.maxOfOrNull { it.total } ?: 0.0
        // As colunas têm a mesma largura em todas as linhas, para as barras poderem ser comparadas.
        val nomes = maxOf(largura(linhas.map { it.nome }), largura(linhas.map(::rodou), 16f, false)); val totais = largura(linhas.map { Formato.reais(it.total, 0) })
        l.cheio(lista(linhas) { custo(it, teto, nomes, totais) })
    }

    private fun rodou(x: LinhaCusto) = if (x.rodado.km >= 1) Textos.km(x.rodado.km) else ""
    private fun largura(s: List<String>, tam: Float = 18f, forte: Boolean = true): Int { val p = tela.texto("", tam, forte = forte).paint; return ((s.maxOfOrNull { p.measureText(it) } ?: 0f) + 1).toInt() }

    private fun parcela(nome: String, valor: Double, cor: Int) = tela.run {
        linha(10) { gravity = Gravity.TOP; addView(View(context).apply { background = forma(context, cor, 3) }, LinearLayout.LayoutParams(dp(14), dp(14)).apply { topMargin = dp(3) }); addView(coluna(2) { addView(texto(nome, 16f, Tema.CLARO)); addView(texto(Formato.reais(valor, 0), 19f, forte = true)) }) }
    }

    private fun custo(x: LinhaCusto, teto: Double, nomes: Int, totais: Int) = tela.run {
        val expandida = aberta == x.nome
        coluna(10) {
            background = tocavel(null); setPadding(dp(16), dp(12), dp(16), dp(12)); isClickable = true; isFocusable = true
            stateDescription = if (expandida) "Aberto" else "Fechado"
            setOnClickListener { aberta = if (expandida) null else x.nome; recarregar() }
            cheio(coluna(3) {
                cheio(linha(12) {
                    addView(texto(x.nome, 18f, forte = true), nomes, LinearLayout.LayoutParams.WRAP_CONTENT)
                    peso(CustoView(context, if (teto > 0) x.combustivel / teto else 0.0, if (teto > 0) x.manutencao / teto else 0.0), altura = dp(14))
                    addView(texto(Formato.reais(x.total, 0), 18f, forte = true).apply { gravity = Gravity.END }, totais, LinearLayout.LayoutParams.WRAP_CONTENT)
                })
                cheio(linha(12) {
                    addView(texto(rodou(x), 16f, Tema.suave), nomes, LinearLayout.LayoutParams.WRAP_CONTENT)
                    peso(texto(x.porKm?.let { "${Formato.reais(it)} por km" } ?: x.semPorKm!!, 16f, Tema.suave))
                })
            })
            if (expandida) cheio(coluna(8) {
                background = forma(context, Tema.fundo, 10); setPadding(dp(12), dp(11), dp(12), dp(11))
                fun item(cor: Int, nome: String, valor: Double) = cheio(linha(8) { addView(View(context).apply { background = forma(context, cor, 3) }, dp(14), dp(14)); peso(texto(nome, 16f)); addView(texto(Formato.reais(valor, 0), 16f)) })
                if (x.combustivel > 0) item(COMBUSTIVEL, "Combustível", x.combustivel)
                x.servicos.forEach { s -> item(Tema.azul, "${Manutencao.titulo(s)}, " + if (modo == 0) "dia ${s.dia.dayOfMonth}" else "%d/%02d/%d".format(s.dia.dayOfMonth, s.dia.monthValue, s.dia.year), s.custo) }
            })
        }
    }

    /** Um texto grande que diminui para caber em uma linha. */
    private fun umaLinha(s: String, tam: Float): TextView = tela.texto(s, tam, forte = true).apply {
        maxLines = 1; gravity = Gravity.CENTER_VERTICAL
        height = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, tam * 1.2f, resources.displayMetrics).toInt()
        setAutoSizeTextTypeUniformWithConfiguration(20, tam.toInt(), 1, TypedValue.COMPLEX_UNIT_SP)
    }

    companion object {
        const val COMBUSTIVEL = 0xFF5C7A92.toInt()
        // Sobrevivem à remontagem da tela. Ano nulo é o mais novo.
        internal var secao = 0
        private var modo = 0
        private var anoEscolhido: Int? = null
        private var aberta: String? = null
    }
}

/** Abre o formulário. Um serviço novo que ficou pela metade continua de onde parou. [peca] é a que vai ser trocada. */
fun MainActivity.registrarServico(carro: Carro, peca: Peca? = null) {
    val r = Rascunho.ler(Central.config.rascunhoServico)?.takeIf { it.id == 0L && it.carro == carro.id } ?: rascunhoNovo(carro, revisao = peca == null)
    if (peca != null && r.pecas.none { Manutencao.chave(it.nome) == Manutencao.chave(peca.nome) }) r.pecas += peca.copy(nota = r.notaComum)
    abrirServico(r)
}

fun MainActivity.abrirServico(r: Rascunho) { abrir { TelaServico(this, r) }; if (r.peca != null) abrir { TelaPeca(this, r) } }
