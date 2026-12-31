package com.cardashboard.app.dados

import com.cardashboard.nucleo.calculo.ConfiancaEtanol
import com.cardashboard.nucleo.calculo.Tanque
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.trips.ConferenciaEtanol
import com.cardashboard.nucleo.trips.EstadoCarro
import com.cardashboard.nucleo.trips.Medido
import org.json.JSONObject

object EstadoJson {
    fun escrever(e: EstadoCarro): String = JSONObject().apply {
        put("a", trip(e.a)); put("b", trip(e.b)); put("geral", trip(e.geral)); put("rodado", trip(e.rodado))
        put("tanque", JSONObject().apply { putOpt("litros", e.tanque.litros); put("etanol", e.tanque.etanolFracao); put("preco", e.tanque.precoL) })
        putOpt("motor", e.ultimoMotorMs); put("referencia", e.temReferencia); put("parciais", e.parciaisL)
        put("confianca", e.confiancaEtanol.name); putOpt("etanolLido", e.etanolLidoPct)
<<<<<<< HEAD
        e.medido?.let { put("medido", JSONObject().put("bruto", it.brutoL).put("ar", it.ar).put("direto", it.diretoL)) }
        putOpt("referenciaBruto", e.referenciaBrutoL)
=======
        e.medido?.let { put("medido", JSONObject().put("litros", it.litros).put("bruto", it.brutoL).put("ar", it.ar).put("direto", it.diretoL)) }
        putOpt("referenciaBruto", e.referenciaBrutoL); put("etanolManual", e.etanolManual)
>>>>>>> trips/correcoes
        e.conferenciaEtanol?.let { put("conferencia", JSONObject().put("carro", it.carroAntes).put("estimado", it.estimadoAntes).put("km", it.kmRodado)) }
    }.toString()

    fun ler(s: String): EstadoCarro = JSONObject(s).run {
        val t = getJSONObject("tanque")
        val geral = trip(getJSONObject("geral"))
        EstadoCarro(
            a = trip(getJSONObject("a")), b = trip(getJSONObject("b")), geral = geral,
            // Estados gravados por versões antigas não têm os contadores.
            rodado = optJSONObject("rodado")?.let(::trip) ?: geral,
<<<<<<< HEAD
            medido = optJSONObject("medido")?.let { Medido(it.getDouble("bruto"), it.getDouble("ar"), it.getDouble("direto")) },
=======
            etanolManual = optBoolean("etanolManual"),
            medido = optJSONObject("medido")?.takeIf { it.has("litros") }?.let { Medido(it.getDouble("litros"), it.getDouble("bruto"), it.getDouble("ar"), it.getDouble("direto")) },
>>>>>>> trips/correcoes
            referenciaBrutoL = numero("referenciaBruto"),
            tanque = Tanque(t.numero("litros"), t.getDouble("etanol"), t.getDouble("preco")),
            ultimoMotorMs = if (has("motor")) getLong("motor") else null,
            temReferencia = getBoolean("referencia"), parciaisL = getDouble("parciais"),
            confiancaEtanol = ConfiancaEtanol.valueOf(getString("confianca")), etanolLidoPct = numero("etanolLido"),
            conferenciaEtanol = optJSONObject("conferencia")?.let { ConferenciaEtanol(it.getDouble("carro"), it.getDouble("estimado"), it.getDouble("km")) },
        )
    }

    private fun JSONObject.numero(k: String) = if (has(k)) getDouble(k) else null
    private fun trip(t: Trip) = JSONObject().put("km", t.km).put("litros", t.litros).put("custo", t.custo).put("inicio", t.inicioMs)
    private fun trip(j: JSONObject) = Trip(j.getDouble("km"), j.getDouble("litros"), j.getDouble("custo"), j.getLong("inicio"))
}
