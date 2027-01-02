package com.cardashboard.app.dados

import android.content.Context
import com.cardashboard.nucleo.backup.Frequencia
import com.cardashboard.nucleo.contratos.Combustivel
import com.cardashboard.nucleo.contratos.TipoTrip

/** Modos do cartão de mídia a comparar na etapa 0 (specs/prova/spec.md). */
enum class ModoCartao(val nome: String) {
    M1("M1: sem áudio"), M2("M2: áudio em silêncio"), M3("M3: assume o áudio")
}

/** As quatro abas da central, na ordem em que aparecem (RF-11). Sem [trip], é a temperatura externa. */
enum class Vista(val nome: String, val trip: TipoTrip?) {
    VIAGEM("Viagem", TipoTrip.A), TANQUE("Tanque", TipoTrip.B), TOTAL("Total", TipoTrip.GERAL), AR("Externa", null);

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
    /** Perguntar ao motor, com o carro parado, qual é a mistura (RF-15). */
    var buscaMistura: Boolean
        get() = p.getBoolean("buscaMistura", true)
        set(v) = p.edit().putBoolean("buscaMistura", v).apply()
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

    // Backup (RF-30)

    /** O arquivo escolhido pelo motorista, no Google Drive ou em outro lugar. */
    var backupDestino: String?
        get() = p.getString("local.backupDestino", null)
        set(v) = p.edit().putString("local.backupDestino", v).apply()
    var backupFrequencia: Frequencia
        get() = Frequencia.entries[p.getInt("frequenciaBackup", 0).coerceIn(0, Frequencia.entries.lastIndex)]
        set(v) = p.edit().putInt("frequenciaBackup", v.ordinal).apply()
    var backupComNotas: Boolean
        get() = p.getBoolean("notasNoBackup", true)
        set(v) = p.edit().putBoolean("notasNoBackup", v).apply()
    /** O último que deu certo. */
    var backupMs: Long?
        get() = p.getLong("local.backupMs", 0).takeIf { it > 0 }
        set(v) = p.edit().putLong("local.backupMs", v ?: 0).apply()
    var backupBytes: Long
        get() = p.getLong("local.backupBytes", 0)
        set(v) = p.edit().putLong("local.backupBytes", v).apply()
    /** Impressão digital do conteúdo do último, para não enviar de novo o que não mudou. */
    var backupConteudo: String?
        get() = p.getString("local.backupConteudo", null)
        set(v) = p.edit().putString("local.backupConteudo", v).apply()
    var backupErro: String?
        get() = p.getString("local.backupErro", null)
        set(v) = p.edit().putString("local.backupErro", v).apply()
    /** De quando contar um backup parado: o último que deu certo ou o dia em que foi ligado. */
    var backupDesdeMs: Long
        get() = p.getLong("local.backupDesdeMs", 0)
        set(v) = p.edit().putLong("local.backupDesdeMs", v).apply()
    var backupAvisado: Boolean
        get() = p.getBoolean("local.backupAvisado", false)
        set(v) = p.edit().putBoolean("local.backupAvisado", v).apply()

    // O que está sendo preenchido em cada serviço, para sobreviver ao fechamento do app (RF-24).

    fun rascunho(chave: String): String? = p.getString(RASCUNHO + chave, null)
    fun guardarRascunho(chave: String, texto: String?) = p.edit().putString(RASCUNHO + chave, texto).apply()
    val rascunhos: List<String> get() = p.all.filterKeys { it.startsWith(RASCUNHO) }.values.filterIsInstance<String>()

    /** O Android achou um defeito no banco. Até o motorista decidir, nada vai por cima do último backup. */
    var bancoEstragado: Boolean
        get() = p.getBoolean("local.bancoEstragado", false)
        set(v) { p.edit().putBoolean("local.bancoEstragado", v).commit() }

    /** Enquanto o arquivo está sendo regravado, ele não vale. Se o app morrer no meio, isto continua registrado. */
    fun marcarBackupIncompleto(motivo: String) { p.edit().remove("local.backupConteudo").remove("local.backupMs").remove("local.backupBytes").putString("local.backupErro", motivo).commit() }

    /** Os ajustes que vão para o backup. O que começa com [LOCAL] é só deste celular. */
    fun exportar(): Map<String, String> = p.all.filterKeys { !it.startsWith(LOCAL) }.mapNotNull { (k, v) ->
        when (v) { is Int -> k to "i$v"; is Long -> k to "l$v"; is Boolean -> k to "b$v"; is String -> k to "s$v"; else -> null }
    }.toMap().toSortedMap()

    /**
     * Troca tudo pelos ajustes de um backup, de uma vez só. O que era deste celular também sai: o rascunho é de outro histórico,
     * e os próximos backups vão para [destino], feito em [feitoMs]. Um valor que esta versão não entende fica de fora.
     */
    fun trocar(m: Map<String, String>, destino: String?, feitoMs: Long, bytes: Long) {
        val e = p.edit().clear()
        for ((k, v) in m) if (!k.startsWith(LOCAL) && v.isNotEmpty()) v.drop(1).let { x ->
            when (v[0]) { 'i' -> x.toIntOrNull()?.let { e.putInt(k, it) }; 'l' -> x.toLongOrNull()?.let { e.putLong(k, it) }; 'b' -> e.putBoolean(k, x == "true"); 's' -> e.putString(k, x) }
        }
        if (destino != null) e.putString("local.backupDestino", destino).putLong("local.backupMs", feitoMs).putLong("local.backupBytes", bytes).putLong("local.backupDesdeMs", System.currentTimeMillis())
        e.commit()
    }

    private companion object { const val LOCAL = "local."; const val RASCUNHO = "local.rascunho." }

    fun etanolPct(c: Combustivel): Double = when (c) {
        Combustivel.GASOLINA -> etanolComum.toDouble()
        Combustivel.PREMIUM -> etanolPremium.toDouble()
        Combustivel.ETANOL -> 100.0
    }
}
