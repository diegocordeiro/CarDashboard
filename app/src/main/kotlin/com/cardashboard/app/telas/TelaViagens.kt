package com.cardashboard.app.telas

import android.view.Gravity
import android.view.View
import com.cardashboard.app.Central
import com.cardashboard.app.dados.ViagemSalva
import com.cardashboard.app.painel.Formato
import java.text.SimpleDateFormat
import java.util.Date

class TelaViagens(t: MainActivity) : Tela(t) {
    private val hora = SimpleDateFormat("HH:mm", Formato.BR)
    private val dia = SimpleDateFormat("EEE, d MMM, HH:mm", Formato.BR)

    override fun montar(): View = tela.run {
        coluna(20) {
            cheio(titulo("Viagens"))
            cheio(linha(8) { listOf("Viagens", "Tanques", "Postos").forEachIndexed { i, s ->
                peso(texto(s, 17f, if (i == secao) Tema.fundo else Tema.suave, true).apply {
                    gravity = Gravity.CENTER; minHeight = dp(48); isClickable = true; isFocusable = true; isSelected = i == secao
                    background = forma(context, if (i == secao) Tema.texto else Tema.CARTAO, 12); setOnClickListener { secao = i; escolhida = null; recarregar() }
                })
            } })
            if (secao == 2) postos(this) else lista(this, if (secao == 0) "A" else "B")
        }
    }

    private fun lista(l: android.widget.LinearLayout, tipo: String) = tela.run {
        val id = Central.carro.id
        val itens = Central.banco.viagens(id, tipo)
        val foco = itens.firstOrNull { it.id == escolhida } ?: itens.firstOrNull()
        if (foco == null) {
            l.cheio(texto(if (tipo == "A") "A primeira viagem aparece aqui 30 minutos depois de desligar o carro e ligar de novo." else "O primeiro tanque aparece aqui quando você registrar um tanque cheio.", 17f, Tema.suave))
            return@run
        }
        l.cheio(detalhe(foco, tipo))
        itens.filter { it.id != foco.id }.forEach { v ->
            l.cheio(linha(12) {
                minimumHeight = dp(64); isClickable = true; isFocusable = true
                setOnClickListener { escolhida = v.id; recarregar() }
                peso(coluna(4) { addView(texto(dia.format(Date(v.fimMs)), 17f, forte = true)); addView(texto("${Formato.curto(v.trip.km)} km, ${Formato.reais(v.trip.custo)}", 15f, Tema.suave)) })
                addView(ProporcaoView(context, Tema.azul, Tema.LINHA).apply { fracao = (v.trip.mediaKmL ?: 0.0) / 20 }, android.widget.LinearLayout.LayoutParams(dp(80), dp(12)))
                addView(texto(Formato.n(v.trip.mediaKmL), 22f, forte = true).apply { minWidth = dp(52); gravity = Gravity.END })
            })
        }
    }

    private fun detalhe(v: ViagemSalva, tipo: String) = tela.run {
        cartao(14) {
            val ini = v.trip.inicioMs
            cheio(linha { peso(texto(dia.format(Date(if (ini > 0) ini else v.fimMs)), 19f, forte = true)); if (ini > 0) addView(texto(duracao(v.fimMs - ini), 16f, Tema.suave)) })
            val pontos = if (ini > 0) Central.banco.amostras(Central.carro.id, ini, v.fimMs) else emptyList()
            if (pontos.size >= 2) {
                cheio(GraficoView(context, resumir(pontos), v.trip.mediaKmL), dp(170))
                if (tipo == "A") cheio(linha { peso(texto(hora.format(Date(ini)), 13f, Tema.suave)); addView(texto(hora.format(Date(v.fimMs)), 13f, Tema.suave)) })
            }
            cheio(linha(8) {
                peso(numero(Formato.n(v.trip.mediaKmL), "km/L", Tema.laranja, 23f)); peso(numero(Formato.curto(v.trip.km), "km", tam = 23f))
                peso(numero(Formato.curto(v.trip.litros), "litros", tam = 23f)); peso(numero(Formato.n(v.trip.custo, 2), "reais", tam = 23f))
            })
        }
    }

    private fun postos(l: android.widget.LinearLayout) = tela.run {
        val itens = Central.banco.abastecimentos(Central.carro.id)
        if (itens.isEmpty()) l.cheio(texto("Nenhum abastecimento registrado neste carro.", 17f, Tema.suave))
        itens.forEach { s ->
            val a = s.dados
            l.cheio(coluna(4) {
                minimumHeight = dp(64)
                cheio(linha { peso(texto(dia.format(Date(a.tMs)), 17f, forte = true)); addView(texto(Formato.reais(a.litros * a.precoL), 19f, forte = true)) })
                cheio(texto("${Formato.n(a.litros, 2)} L de ${a.combustivel.nome.lowercase()} (${Formato.n(a.etanolPct, 0)}% etanol), ${Formato.reais(a.precoL)}/L" + if (a.encheu) ", tanque cheio" else "", 15f, Tema.suave))
                if (s.antes != null) addView(texto("Corrigir ou excluir", 16f, Tema.azul, true).apply { minHeight = dp(48); gravity = Gravity.CENTER_VERTICAL; isClickable = true; isFocusable = true; setOnClickListener { abrir { TelaAbastecer(tela, s) } } })
            })
        }
    }

    private fun duracao(ms: Long): String { val m = ms / 60_000; return when { m < 60 -> "$m min"; m < 48 * 60 -> "${m / 60} h ${m % 60} min"; else -> "${m / 1440} dias" } }
    /** Um tanque tem milhares de amostras; o gráfico não precisa de mais que 200 pontos. */
    private fun resumir(p: List<Pair<Long, Double>>): List<Pair<Long, Double>> =
        if (p.size <= 200) p else p.chunked((p.size + 199) / 200).map { g -> g.first().first to g.map { it.second }.average() }

    private companion object { /** Sobrevivem à remontagem da tela. */ var secao = 0; var escolhida: Long? = null }
}
