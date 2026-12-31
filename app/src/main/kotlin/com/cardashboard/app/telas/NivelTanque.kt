package com.cardashboard.app.telas

import android.view.View
import android.widget.LinearLayout
import com.cardashboard.app.Central
import com.cardashboard.app.painel.Formato

/** Nível do tanque e autonomia (RF-18), usado nas telas Agora e Tanques. Diz o que falta quando não há como estimar. */
class NivelTanque(t: MainActivity) {
    private val nivel = ProporcaoView(t, Tema.verde, Tema.fundo).apply { background = forma(context, Tema.fundo, 5); clipToOutline = true }
    private val resta = t.texto("", 18f, Tema.verde, true)
    private val litros = t.texto("", 16f, Tema.CLARO)
    val view: LinearLayout = t.coluna(8) { cheio(nivel, t.dp(18)); cheio(t.linha(12) { peso(resta); addView(litros) }) }

    fun atualizar() {
        val p = Central.painel; val cap = Central.carro.tanqueL; val tem = p.litrosTanque
        nivel.visibility = if (tem != null && cap != null) View.VISIBLE else View.GONE
        if (tem != null && cap != null) { nivel.fracao = tem / cap; litros.text = "${Formato.n(tem, 0)} de ${Formato.n(cap, 0)} L" } else litros.text = ""
        resta.text = Formato.autonomia(p)?.let { "Dá para mais uns $it km" }
            ?: if (cap == null) "Informe a capacidade do tanque em Ajustes para ver a autonomia." else if (tem == null) "Registre um tanque cheio para ver a autonomia." else "A autonomia aparece depois de alguns km."
    }
}
