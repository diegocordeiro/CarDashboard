package com.cardashboard.app.dados

import android.content.Context
import com.cardashboard.nucleo.contratos.Combustivel
import com.cardashboard.nucleo.contratos.TipoTrip

/** Modos do cartão de mídia a comparar na etapa 0 (specs/prova/spec.md). */
enum class ModoCartao(val nome: String) {
    M1("M1: sem áudio"), M2("M2: áudio em silêncio"), M3("M3: assume o áudio")
}

enum class EstiloCartao(val nome: String) { TEXTO("Texto e gráfico"), PAINEL("Painel completo") }

class Config(ctx: Context) {
    private val p = ctx.getSharedPreferences("config", Context.MODE_PRIVATE)

    var etanolComum: Int
        get() = p.getInt("etanolComum", 32)
        set(v) = p.edit().putInt("etanolComum", v.coerceIn(0, 100)).apply()
    var etanolPremium: Int
        get() = p.getInt("etanolPremium", 25)
        set(v) = p.edit().putInt("etanolPremium", v.coerceIn(0, 100)).apply()
    var leitor: String?
        get() = p.getString("leitor", null)
        set(v) = p.edit().putString("leitor", v).apply()
    var conectarSozinho: Boolean
        get() = p.getBoolean("conectarSozinho", true)
        set(v) = p.edit().putBoolean("conectarSozinho", v).apply()
    var cartaoAtivo: Boolean
        get() = p.getBoolean("cartaoAtivo", true)
        set(v) = p.edit().putBoolean("cartaoAtivo", v).apply()
    var modoCartao: ModoCartao
        get() = ModoCartao.entries[p.getInt("modoCartao", 0).coerceIn(0, 2)]
        set(v) = p.edit().putInt("modoCartao", v.ordinal).apply()
    var estiloCartao: EstiloCartao
        get() = EstiloCartao.entries[p.getInt("estiloCartao", 0).coerceIn(0, 1)]
        set(v) = p.edit().putInt("estiloCartao", v.ordinal).apply()
    var intervaloCartaoS: Int
        get() = p.getInt("intervaloCartao", 2)
        set(v) = p.edit().putInt("intervaloCartao", v).apply()
    var tripCartao: TipoTrip
        get() = TipoTrip.entries[p.getInt("tripCartao", 0).coerceIn(0, 2)]
        set(v) = p.edit().putInt("tripCartao", v.ordinal).apply()
    var carroAtivo: Long
        get() = p.getLong("carroAtivo", 0)
        set(v) = p.edit().putLong("carroAtivo", v).apply()

    fun etanolPct(c: Combustivel): Double = when (c) {
        Combustivel.GASOLINA -> etanolComum.toDouble()
        Combustivel.PREMIUM -> etanolPremium.toDouble()
        Combustivel.ETANOL -> 100.0
    }
}
