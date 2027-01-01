package com.cardashboard.app.dados

import com.cardashboard.nucleo.calculo.ConfiancaEtanol
import com.cardashboard.nucleo.calculo.Tanque
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.trips.ConferenciaEtanol
import com.cardashboard.nucleo.trips.EstadoCarro
import com.cardashboard.nucleo.trips.FaixaAr
import com.cardashboard.nucleo.trips.Medido
import org.json.JSONObject

object EstadoJson {
    fun escrever(e: EstadoCarro): String = JSONObject().apply {
        put("a", trip(e.a)); put("b", trip(e.b)); put("geral", trip(e.geral)); put("rodado", trip(e.rodado))
        put("tanque", JSONObject().apply { putOpt("litros", e.tanque.litros); put("etanol", e.tanque.etanolFracao); put("preco", e.tanque.precoL) })
        putOpt("motor", e.ultimoMotorMs); put("referencia", e.temReferencia); put("parciais", e.parciaisL)
        put("confianca", e.confiancaEtanol.name); putOpt("etanolLido", e.etanolLidoPct)
        e.medido?.let { put("medido", JSONObject().put("litros", it.litros).put("bruto", it.brutoL).put("ar", it.ar).put("direto", it.diretoL)) }
        putOpt("referenciaBruto", e.referenciaBrutoL); put("etanolManual", e.etanolManual)
        e.ar?.let { put("externa", JSONObject().put("min", it.minC).put("max", it.maxC).put("soma", it.somaCs).put("segundos", it.segundos)) }
        e.conferenciaEtanol?.let { put("conferencia", JSONObject().put("carro", it.carroAntes).put("estimado", it.estimadoAntes).put("km", it.kmRodado)) }
    }.toString()

    fun ler(s: String): EstadoCarro = JSONObject(s).run {
        val t = getJSONObject("tanque")
        val geral = trip(getJSONObject("geral"))
        val medido = optJSONObject("medido")?.takeIf { it.has("litros") }?.let { Medido(it.getDouble("litros"), it.getDouble("bruto"), it.getDouble("ar"), it.getDouble("direto")) }
        EstadoCarro(
            a = trip(getJSONObject("a")), b = trip(getJSONObject("b")), geral = geral,
            // Estados gravados por versões antigas não têm os contadores.
            rodado = optJSONObject("rodado")?.let(::trip) ?: geral,
            etanolManual = optBoolean("etanolManual"),
            // Até a versão de 1º/1/2027, "ar" guardava a faixa do ar de admissão, que não serve aqui (RF-23).
            ar = optJSONObject("externa")?.let { FaixaAr(it.getDouble("min"), it.getDouble("max"), it.getDouble("soma"), it.getDouble("segundos")) },
            medido = medido,
            referenciaBrutoL = if (medido == null) null else numero("referenciaBruto"), // uma sem a outra não serve
            tanque = Tanque(t.numero("litros"), t.getDouble("etanol"), t.getDouble("preco")),
            ultimoMotorMs = if (has("motor")) getLong("motor") else null,
            temReferencia = getBoolean("referencia"), parciaisL = getDouble("parciais"),
            confiancaEtanol = ConfiancaEtanol.valueOf(getString("confianca")), etanolLidoPct = numero("etanolLido"),
            conferenciaEtanol = optJSONObject("conferencia")?.let { ConferenciaEtanol(it.getDouble("carro"), it.getDouble("estimado"), it.getDouble("km")) },
        )
    }

    private fun JSONObject.numero(k: String) = if (has(k)) getDouble(k) else null
    private fun trip(t: Trip) = JSONObject().put("km", t.km).put("litros", t.litros).put("custo", t.custo).put("inicio", t.inicioMs).put("semPreco", t.kmSemPreco)
    private fun trip(j: JSONObject) = Trip(j.getDouble("km"), j.getDouble("litros"), j.getDouble("custo"), j.getLong("inicio"), j.optDouble("semPreco", 0.0))

    /** Falso nos estados gravados antes de o app separar os km sem preço. */
    fun separaSemPreco(s: String) = JSONObject(s).getJSONObject("geral").has("semPreco")
}
