package com.cardashboard.app.telas

import android.view.Gravity
import android.view.View
import android.widget.TextView
import com.cardashboard.app.Central
import com.cardashboard.app.Conexao
import com.cardashboard.app.painel.Destaque
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.ColetaService
import com.cardashboard.nucleo.contratos.TipoTrip

class TelaAgora(t: MainActivity) : Tela(t) {
    private val nome = t.titulo("")
    private val conexao = t.texto("", 16f, forte = true)
    private val aviso = t.texto("", 16f, Tema.laranja)
    private val valor = t.texto("", 88f, forte = true)
    private val unidade = t.texto("", 22f, Tema.suave)
    private val barra = BarraView(t)
    private val abas = TipoTrip.entries.map { tipo ->
        t.texto(if (tipo == TipoTrip.GERAL) "Geral" else "Trip ${tipo.sigla}", 18f, forte = true).apply {
            gravity = Gravity.CENTER; minHeight = t.dp(48); isClickable = true; isFocusable = true
            setOnClickListener { Central.config.tripCartao = tipo; atualizar() }
        }
    }
    private val media = t.numero("", "km/L de média", Tema.laranja)
    private val litros = t.numero("", "litros")
    private val km = t.numero("", "km")
    private val custo = t.numero("", "")
    private val autonomia = t.texto("", 26f, forte = true)
    private val mistura = t.texto("", 15f, Tema.suave)
    private val conectar = t.botao("Conectar") { conectar() }

    override fun montar(): View = tela.run {
        coluna(18) {
            cheio(linha(12) { peso(nome); addView(conexao) })
            cheio(aviso)
            cheio(coluna(8) { addView(linha(10) { addView(valor); addView(unidade) }); cheio(barra, dp(48)) })
            cheio(linha { background = forma(context, Tema.CARTAO); setPadding(dp(4), dp(4), dp(4), dp(4)); abas.forEach { peso(it) } })
            cheio(coluna(16) { cheio(linha { peso(media); peso(litros) }); cheio(linha { peso(km); peso(custo) }) })
            cheio(cartao { cheio(linha(8) { peso(coluna(4) { addView(texto("Autonomia", 18f, forte = true)); addView(mistura) }); addView(autonomia) }) })
            cheio(botao("Registrar abastecimento", true) { abrir { TelaAbastecer(tela, null) } })
            cheio(botao("Zerar este trip") { zerar() })
            cheio(conectar)
        }
    }

    override fun atualizar() {
        val p = Central.painel; val tipo = Central.config.tripCartao; val x = p.trip(tipo); val c = Central.conexao; val d = Destaque(p, c.semDados)
        nome.text = Central.carro.nome
        conexao.text = c.texto
        conexao.setTextColor(when (c) { Conexao.CONECTADO -> Tema.verde; Conexao.SIMULACAO -> Tema.laranja; else -> Tema.suave })
        aviso.text = Central.aviso ?: if (Central.config.leitor == null && !Central.simulando) "Escolha o leitor em Ajustes para começar." else ""
        aviso.visibility = if (aviso.text.isEmpty()) View.GONE else View.VISIBLE
        valor.text = d.numero; unidade.text = "${d.unidade} agora" + (d.situacao?.let { "\n$it" } ?: "")
        barra.mostrar(p, x.mediaKmL)
        abas.forEachIndexed { i, v ->
            val s = i == tipo.ordinal
            v.isSelected = s; v.background = if (s) forma(tela, Tema.texto, 10) else null; v.setTextColor(if (s) Tema.fundo else Tema.suave)
        }
        fun por(v: View, a: String, b: String? = null) { val l = v as android.view.ViewGroup; (l.getChildAt(0) as TextView).text = a; b?.let { (l.getChildAt(1) as TextView).text = it } }
        por(media, Formato.n(x.mediaKmL)); por(litros, Formato.curto(x.litros)); por(km, Formato.curto(x.km))
        if (x.custo > 0) por(custo, Formato.reais(x.custo), "${Formato.reais(x.custoPorKm)} por km") else por(custo, "–", if (x.km < 0.1) "custo" else "custo, sem preço")
        autonomia.text = Formato.autonomia(p)?.let { "≈ $it km" } ?: "–"
        mistura.text = "Etanol no tanque: ${Formato.n(p.etanolPct, 0)}% (${p.origemMistura.nome})" +
            (if (p.misturaDivergente) "\nO carro informa ${Formato.n(p.etanolLidoPct, 0)}%, diferente da estimativa." else "") +
            (if (p.autonomiaKm == null) "\nRegistre um tanque cheio para ver a autonomia." else "")
        conectar.visibility = if (c == Conexao.DESCONECTADO && Central.config.leitor != null) View.VISIBLE else View.GONE
    }

    private fun conectar() { if (!ColetaService.iniciar(tela, "botão Conectar")) tela.avisar("Não foi possível conectar", "Permita o acesso a dispositivos próximos nas configurações do Android e escolha o leitor em Ajustes.") }

    private fun zerar() {
        val tipo = Central.config.tripCartao
        val fazer = {
            val desfazer = Central.zerar(tipo)
            tela.avisar("Trip zerado", "${tipo.nome} começou do zero.", "Desfazer", "OK") { desfazer() }
        }
        if (tipo == TipoTrip.GERAL) tela.avisar("Zerar o geral?", "O total acumulado de ${Central.carro.nome} volta a zero. O histórico de viagens continua.", "Zerar", "Cancelar") { fazer() } else fazer()
    }
}
