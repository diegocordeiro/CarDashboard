package com.cardashboard.app.dados

import android.content.Context
import com.cardashboard.nucleo.contratos.Combustivel
import com.cardashboard.nucleo.contratos.TipoTrip

/** Modos do cartão de mídia a comparar na etapa 0 (specs/prova/spec.md). */
enum class ModoCartao(val nome: String) {
    M1("M1: sem áudio"), M2("M2: áudio em silêncio"), M3("M3: assume o áudio")
}

/** As quatro abas da central, na ordem em que aparecem (RF-11). Sem [trip], é a temperatura do ar. */
enum class Vista(val nome: String, val trip: TipoTrip?) {
    VIAGEM("Viagem", TipoTrip.A), TANQUE("Tanque", TipoTrip.B), TOTAL("Total", TipoTrip.GERAL), AR("Ar", null);

    fun proxima() = entries[(ordinal + 1) % entries.size]

    companion object { fun de(t: TipoTrip) = entries.first { it.trip == t } }
}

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
    var intervaloCartaoS: Int
        get() = p.getInt("intervaloCartao", 2)
        set(v) = p.edit().putInt("intervaloCartao", v).apply()
    /** O que o cartão da central e o widget mostram. */
    var vista: Vista
        get() = Vista.entries[p.getInt("vista", tripCartao.ordinal).coerceIn(0, Vista.entries.lastIndex)]
        set(v) = p.edit().putInt("vista", v.ordinal).apply { v.trip?.let { putInt("tripCartao", it.ordinal) } }.apply()
    /** O último trip mostrado, para voltar a ele depois da temperatura. */
    val tripCartao: TipoTrip get() = TipoTrip.entries[p.getInt("tripCartao", 0).coerceIn(0, 2)]
    var carroAtivo: Long
        get() = p.getLong("carroAtivo", 0)
        set(v) = p.edit().putLong("carroAtivo", v).apply()

    fun etanolPct(c: Combustivel): Double = when (c) {
        Combustivel.GASOLINA -> etanolComum.toDouble()
        Combustivel.PREMIUM -> etanolPremium.toDouble()
        Combustivel.ETANOL -> 100.0
    }
}
