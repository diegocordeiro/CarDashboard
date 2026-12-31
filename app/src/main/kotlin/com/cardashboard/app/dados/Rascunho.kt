package com.cardashboard.app.dados

import com.cardashboard.nucleo.contratos.Peca
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Um serviço sendo preenchido (RF-24). Vive fora das telas, e o app o guarda ao sair da frente:
 * abrir a câmera pode fazer o Android fechar o app. Os números ficam como foram digitados.
 */
class Rascunho(val carro: Long, val id: Long, var revisao: Boolean, var dia: LocalDate, var hodometro: String, var maoDeObra: String, pecas: List<Peca>) {
    val pecas = pecas.toMutableList()
    /** O último hodômetro sugerido. Enquanto o campo não for alterado, mudar a data muda o valor. */
    var sugerido = hodometro
    /** A nota que as próximas peças deste serviço já recebem. */
    var notaComum: String? = null
    /** A peça aberta na tela de peça. */
    var peca: RascunhoPeca? = null
    private var original = conteudo().toString()

    /** Veio do que estava guardado, e o motorista ainda não mexeu nele. */
    var retomado = false

    val chave get() = chave(carro, id)

    /** Os dois partiram do mesmo serviço gravado. Se ele mudou depois, o que estava pela metade não vale mais. */
    fun mesmoComeco(outro: Rascunho) = original == outro.original

    /** O motorista alterou alguma coisa. */
    val mudou get() = conteudo().toString() != original
    val notas: Set<String> get() = (pecas.map { it.nota } + notaComum + peca?.nota).filterNotNull().toSet()

    private fun conteudo() = JSONObject().put("revisao", revisao).put("dia", dia.toEpochDay()).put("hodometro", hodometro).put("obra", maoDeObra).put("pecas", JSONArray(pecas.map(::escrever)))

    fun texto(): String = conteudo().put("carro", carro).put("id", id).put("sugerido", sugerido).putOpt("comum", notaComum).put("original", original).putOpt("peca", peca?.json()).toString()

    companion object {
        /** Um serviço novo tem [id] zero. */
        fun chave(carro: Long, id: Long) = "$carro.$id"

        /** Nulo se não houver rascunho ou se ele for de um formato que esta versão não entende. */
        fun ler(s: String?): Rascunho? = try {
            s?.let(::JSONObject)?.let { j ->
                val l = j.getJSONArray("pecas")
                Rascunho(j.getLong("carro"), j.getLong("id"), j.getBoolean("revisao"), LocalDate.ofEpochDay(j.getLong("dia")), j.getString("hodometro"), j.getString("obra"), (0 until l.length()).map { ler(l.getJSONObject(it)) }).apply {
                    sugerido = j.getString("sugerido"); notaComum = j.texto("comum"); original = j.getString("original"); peca = j.optJSONObject("peca")?.let(RascunhoPeca::ler); retomado = true
                }
            }
        } catch (_: JSONException) { null }

        private fun escrever(p: Peca) = JSONObject().put("nome", p.nome).put("quantidade", p.quantidade).put("preco", p.precoCada).putOpt("nota", p.nota).put("acompanhar", p.acompanhar).putOpt("km", p.limiteKm).putOpt("meses", p.limiteMeses)
        private fun ler(j: JSONObject) = Peca(
            j.getString("nome"), j.getInt("quantidade"), j.getDouble("preco"), j.texto("nota"), j.getBoolean("acompanhar"),
            if (j.has("km")) j.getDouble("km") else null, if (j.has("meses")) j.getInt("meses") else null,
        )
    }
}

/** Uma peça sendo preenchida. [indice] é a posição na lista do serviço, ou -1 para uma nova. [notaAntes] é a que ela tinha ao abrir a tela. */
class RascunhoPeca(
    val indice: Int, var nome: String = "", var quantidade: Int = 1, var preco: String = "", var nota: String? = null, var notaEmTodas: Boolean = true,
    var acompanhar: Boolean = false, var limiteKm: String = "", var limiteMeses: String = "", val notaAntes: String? = nota,
) {
    internal fun json() = JSONObject().put("indice", indice).put("nome", nome).put("quantidade", quantidade).put("preco", preco).putOpt("nota", nota).put("todas", notaEmTodas).put("acompanhar", acompanhar).put("km", limiteKm).put("meses", limiteMeses).putOpt("notaAntes", notaAntes)

    internal companion object {
        fun ler(j: JSONObject) = RascunhoPeca(j.getInt("indice"), j.getString("nome"), j.getInt("quantidade"), j.getString("preco"), j.texto("nota"), j.getBoolean("todas"), j.getBoolean("acompanhar"), j.getString("km"), j.getString("meses"), j.texto("notaAntes"))
    }
}

private fun JSONObject.texto(k: String): String? = if (has(k)) getString(k) else null
