package com.cardashboard.app.telas

import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import com.cardashboard.app.Central
import com.cardashboard.app.dados.AbastecimentoSalvo
import com.cardashboard.app.painel.Formato
import com.cardashboard.nucleo.contratos.Abastecimento
import com.cardashboard.nucleo.contratos.Combustivel
import com.cardashboard.nucleo.trips.AbastecimentoProcessado

/** Novo abastecimento ou, com [corrigir], ajuste do último (RF-14). */
class TelaAbastecer(t: MainActivity, private val corrigir: AbastecimentoSalvo?) : Tela(t) {
    override val temCampos = true
    private val base = corrigir?.dados
    private var tipo = base?.combustivel ?: Combustivel.GASOLINA
    private val litros = t.campo("Litros", base?.let { Formato.n(it.litros, 2).replace(".", "") } ?: "")
    private val preco = t.campo("Preço por litro", base?.let { Formato.n(it.precoL, 2) } ?: "")
    private var encheu = base?.encheu ?: true
    private val total = t.texto("", 30f, forte = true)
    private val mistura = t.texto("", 18f, forte = true)
    private val faixa = ProporcaoView(t, Tema.verde, Tema.laranja)
    private val efeito = t.texto("", 16f, Tema.suave)
    private val botoes = Combustivel.entries.map { c ->
        t.texto(c.nome + if (c == Combustivel.ETANOL) "" else "\n${Formato.n(pct(c), 0)}% etanol", 17f, forte = true).apply {
            gravity = Gravity.CENTER; minHeight = t.dp(72); isClickable = true; isFocusable = true
            setOnClickListener { tipo = c; pintar() }
        }
    }

    /** Ao corrigir, mantém o percentual gravado no dia. Só usa o ajuste atual se o combustível mudou (RF-20). */
    private fun pct(c: Combustivel) = if (base != null && c == base.combustivel) base.etanolPct else Central.config.etanolPct(c)

    override fun montar(): View {
        for (e in listOf(litros.second, preco.second)) e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = pintar()
        })
        return tela.run {
            coluna(20) {
                cheio(cabecalho(if (corrigir == null) "Abastecimento" else "Corrigir"))
                cheio(linha(10) { botoes.forEach { peso(it) } })
                cheio(linha(12) { peso(litros.first); peso(preco.first) })
                cheio(chave("Enchi o tanque", encheu) { encheu = it; pintar() })
                cheio(cartao { cheio(texto("Mistura no tanque", 18f, forte = true)); cheio(faixa, dp(28)); cheio(mistura) })
                cheio(linha { peso(texto("Total", 20f, Tema.suave)); addView(total) })
                cheio(efeito)
                cheio(botao(if (corrigir == null) "Salvar abastecimento" else "Salvar correção", true) { salvar() })
                if (corrigir != null) cheio(botao("Excluir abastecimento") {
                    avisar("Excluir abastecimento?", "O tanque volta a contar desde o anterior, e o que você rodou depois é recalculado com o preço e a mistura de antes.", "Excluir", "Cancelar") { Central.corrigirAbastecimento(corrigir, null); voltar() }
                })
            }.also { pintar() }
        }
    }

    private fun ler(): Abastecimento? {
        val l = litros.second.numero()?.takeIf { it in 0.1..500.0 } ?: return null
        val p = preco.second.numero()?.takeIf { it in 0.01..100.0 } ?: return null
        return Abastecimento(base?.tMs ?: System.currentTimeMillis(), l, tipo, p, encheu, pct(tipo))
    }

    private fun pintar() {
        botoes.forEachIndexed { i, b -> val s = i == tipo.ordinal; b.isSelected = s; b.background = forma(tela, if (s) Tema.SELECAO else Tema.CARTAO, 14, if (s) Tema.azul else Tema.LINHA) }
        val a = ler()
        total.text = Formato.reais(a?.let { it.litros * it.precoL })
        val tanque = corrigir?.antes?.tanque ?: Central.tanque
        val novo = a?.let { tanque.abastecer(it, Central.carro.tanqueL) }
        val e = novo?.etanolFracao ?: tanque.etanolFracao
        faixa.fracao = e
        mistura.text = "${Formato.n(e * 100, 0)}% de etanol" + if (novo != null && novo.litros == null) ", sem contar a sobra" else " (estimativa)"
        efeito.text = when {
            encheu && Central.carro.tanqueL == null -> "Informe a capacidade do tanque em Ajustes para calcular a sobra e a autonomia. Ao salvar, o tanque começa do zero."
            encheu -> "Ao salvar, o tanque atual vai para o histórico e outro começa do zero."
            else -> "O tanque atual continua contando, porque não foi cheio."
        } + if (corrigir != null) " O que você rodou desde este abastecimento é recalculado com os dados certos." else ""
    }

    private fun salvar() {
        val a = ler()
        val cap = Central.carro.tanqueL
        when {
            a == null -> marcar(if (litros.second.numero()?.let { it in 0.1..500.0 } != true) litros.second else preco.second)
            cap != null && a.litros > cap * 1.1 -> tela.avisar("Confira os litros", "Você informou ${Formato.n(a.litros)} L, mais que a capacidade de ${Formato.n(cap, 0)} L deste carro.", "Salvar assim", "Corrigir") { concluir(a) }
            else -> concluir(a)
        }
    }

    private fun marcar(e: EditText) { e.error = "Informe um valor válido"; e.requestFocus() }

    private fun concluir(a: Abastecimento) {
        val r = if (corrigir == null) Central.abastecer(a) else Central.corrigirAbastecimento(corrigir, a)
        tela.voltar()
        r?.let(::proporCalibracao)
    }

    /** O motorista decide; o app nunca muda a calibração sozinho (RF-16). */
    private fun proporCalibracao(r: AbastecimentoProcessado) {
        val k = r.calibracaoProposta ?: return
        val c = Central.carro
        if (kotlin.math.abs(k / c.calibracao - 1) < 0.01) return
        tela.avisar("Ajustar o cálculo?", "Neste tanque o app calculou ${Formato.n(r.litrosCalculados)} L e a bomba marcou ${Formato.n(r.litrosBomba)} L. A correção passa de ${Formato.n(c.calibracao, 2)} para ${Formato.n(k, 2)}, só daqui em diante.", "Ajustar", "Manter") {
            Central.salvarCarro(Central.carro.copy(calibracao = k))
        }
    }
}
