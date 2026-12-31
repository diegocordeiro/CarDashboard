package com.cardashboard.app.dados

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.cardashboard.nucleo.contratos.Abastecimento
import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.contratos.Combustivel
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.trips.Amostra
import com.cardashboard.nucleo.trips.EstadoCarro
import com.cardashboard.nucleo.trips.ViagemSalva

data class AbastecimentoSalvo(val id: Long, val dados: Abastecimento, /** Só o último guarda o estado anterior. */ val antes: EstadoCarro?)

class Banco(ctx: Context) : SQLiteOpenHelper(ctx, "consumo.db", null, Esquema.VERSAO) {
    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) = Esquema.CRIAR.forEach(db::execSQL)
    override fun onUpgrade(db: SQLiteDatabase, antiga: Int, nova: Int) = Esquema.atualizar(antiga).forEach(db::execSQL)

    private fun <T> consultar(sql: String, vararg args: Any, f: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { c -> buildList { while (c.moveToNext()) add(f(c)) } }

    /** Grava tudo ou nada, para uma queda no meio não deixar os dados pela metade. */
    fun <T> deUmaVez(f: () -> T): T = writableDatabase.run {
        beginTransaction()
        try { f().also { setTransactionSuccessful() } } finally { endTransaction() }
    }

    // Carros

    fun carros(): List<Carro> = consultar("SELECT id,nome,tanque,cilindrada,calibracao,fator,bluetooth FROM carro ORDER BY id") {
        Carro(it.getLong(0), it.getString(1), if (it.isNull(2)) null else it.getDouble(2), it.getDouble(3), it.getDouble(4), it.getDouble(5), it.getString(6))
    }

    fun salvarCarro(c: Carro): Long {
        val v = ContentValues().apply {
            put("nome", c.nome); put("tanque", c.tanqueL); put("cilindrada", c.cilindradaL)
            put("calibracao", c.calibracao); put("fator", c.fatorDistancia); put("bluetooth", c.bluetoothCentral)
        }
        if (c.id == 0L) return writableDatabase.insertOrThrow("carro", null, v)
        writableDatabase.update("carro", v, "id=?", arrayOf(c.id.toString()))
        return c.id
    }

    fun excluirCarro(id: Long) = deUmaVez {
        for (t in listOf("abastecimento", "viagem", "amostra")) writableDatabase.delete(t, "carro=?", arrayOf(id.toString()))
        writableDatabase.delete("carro", "id=?", arrayOf(id.toString()))
    }

    fun estado(carro: Long): EstadoCarro? {
        val s = consultar("SELECT estado FROM carro WHERE id=?", carro) { it.getString(0) }.firstOrNull() ?: return null
        if (!EstadoJson.separaSemPreco(s)) separarHistorico(carro)
        return completar(carro, s)
    }

    /** Estados antigos não separavam os km rodados antes do primeiro preço, e o custo por km sairia baixo (RF-17). */
    private fun completar(carro: Long, s: String): EstadoCarro {
        val e = EstadoJson.ler(s)
        if (EstadoJson.separaSemPreco(s)) return e
        val primeiro = if (e.tanque.precoL > 0) primeiroPrecoMs(carro) else null
        fun separar(t: Trip) = t.copy(kmSemPreco = if (primeiro == null) t.km else minOf(t.km, kmEntre(carro, t.inicioMs, primeiro, e.a)))
        return e.copy(a = separar(e.a), b = separar(e.b), geral = separar(e.geral))
    }

    private fun separarHistorico(carro: Long) = deUmaVez {
        val primeiro = primeiroPrecoMs(carro) ?: Long.MAX_VALUE
        for (tipo in listOf("A", "B")) viagens(carro, tipo, Int.MAX_VALUE).forEach { v ->
            val comeco = if (tipo == "A") v.comecoMs else v.trip.inicioMs
            val km = if (v.fimMs <= primeiro) v.trip.km else minOf(v.trip.km, kmEntre(carro, comeco, primeiro, Trip()))
            if (km > 0 && v.trip.kmSemPreco == 0.0) atualizarViagem(v.copy(trip = v.trip.copy(kmSemPreco = km)))
        }
    }

    private fun primeiroPrecoMs(carro: Long): Long? =
        consultar("SELECT MIN(t) FROM abastecimento WHERE carro=?", carro) { if (it.isNull(0)) null else it.getLong(0) }.firstOrNull()

    /** Km rodados entre dois momentos: viagens inteiras e, das cortadas por um deles, as leituras gravadas. */
    private fun kmEntre(carro: Long, de: Long, ate: Long, emCurso: Trip): Double {
        if (de >= ate) return 0.0
        // O tanque aberto na instalação e fechado nesse momento mede exatamente isso.
        if (de == 0L) consultar("SELECT km FROM viagem WHERE carro=? AND tipo='B' AND inicio=0 AND fim=?", carro, ate) { it.getDouble(0) }.firstOrNull()?.let { return it }
        fun leituras(i: Long, f: Long) = consultar("SELECT TOTAL(km) FROM amostra WHERE carro=? AND t > ? AND t <= ?", carro, i, f) { it.getDouble(0) }.first()
        val gravadas = viagens(carro, "A", Int.MAX_VALUE).filter { it.fimMs > de && it.comecoMs <= ate }.sumOf { v ->
            if (v.comecoMs >= de && v.fimMs <= ate) v.trip.km else minOf(v.trip.km, leituras(maxOf(de, v.comecoMs), minOf(ate, v.fimMs)))
        }
        return gravadas + if (emCurso.km > 0 && emCurso.inicioMs in 1 until ate) minOf(emCurso.km, leituras(maxOf(de, emCurso.inicioMs), ate)) else 0.0
    }

    fun salvarEstado(carro: Long, e: EstadoCarro) {
        writableDatabase.update("carro", ContentValues().apply { put("estado", EstadoJson.escrever(e)) }, "id=?", arrayOf(carro.toString()))
    }

    // Histórico

    fun salvarViagem(carro: Long, tipo: String, t: Trip, fimMs: Long) {
        writableDatabase.insertOrThrow("viagem", null, ContentValues().apply {
            put("carro", carro); put("tipo", tipo); put("inicio", t.inicioMs); put("fim", fimMs)
            put("km", t.km); put("litros", t.litros); put("custo", t.custo); put("semPreco", t.kmSemPreco)
        })
    }

    fun excluirTanque(carro: Long, fimMs: Long) {
        writableDatabase.delete("viagem", "carro=? AND tipo='B' AND fim=?", arrayOf(carro.toString(), fimMs.toString()))
    }

    fun viagens(carro: Long, tipo: String, limite: Int = 200): List<ViagemSalva> =
        consultar("SELECT id,inicio,fim,km,litros,custo,semPreco FROM viagem WHERE carro=? AND tipo=? ORDER BY fim DESC LIMIT $limite", carro, tipo, f = ::viagem)

    /** Viagens que começaram no período. Os limites entram no texto porque o Android passa argumentos como texto, e [COMECO] não os converteria. */
    fun viagensEntre(carro: Long, de: Long, ate: Long): List<ViagemSalva> =
        consultar("SELECT id,inicio,fim,km,litros,custo,semPreco FROM viagem WHERE carro=? AND tipo='A' AND $COMECO >= $de AND $COMECO < $ate ORDER BY fim DESC", carro, f = ::viagem)

    /** Viagens que ainda rodavam depois de [ms]. */
    fun viagensDepois(carro: Long, ms: Long): List<ViagemSalva> =
        consultar("SELECT id,inicio,fim,km,litros,custo,semPreco FROM viagem WHERE carro=? AND tipo='A' AND fim > ? ORDER BY fim", carro, ms, f = ::viagem)

    fun atualizarViagem(v: ViagemSalva) {
        writableDatabase.update("viagem", ContentValues().apply { put("litros", v.trip.litros); put("custo", v.trip.custo); put("semPreco", v.trip.kmSemPreco) }, "id=?", arrayOf(v.id.toString()))
    }

    fun primeiraViagemMs(carro: Long): Long? =
        consultar("SELECT MIN($COMECO) FROM viagem WHERE carro=? AND tipo='A'", carro) { if (it.isNull(0)) null else it.getLong(0) }.firstOrNull()

    private fun viagem(c: Cursor) = ViagemSalva(c.getLong(0), c.getLong(2), Trip(c.getDouble(3), c.getDouble(4), c.getDouble(5), c.getLong(1), c.getDouble(6)))

    /** kml fica zero quando não há como calcular (carro parado ou corte de combustível). */
    fun salvarAmostra(carro: Long, tMs: Long, trecho: Trip) {
        val kmL = if (trecho.litros > 0 && trecho.km > 0.01) (trecho.km / trecho.litros).coerceAtMost(30.0) else 0.0
        writableDatabase.insertOrThrow("amostra", null, ContentValues().apply {
            put("carro", carro); put("t", tMs); put("kml", kmL); put("km", trecho.km); put("litros", trecho.litros)
        })
    }

    /** Refaz as leituras gravadas depois de [ms] quando os litros mudam. */
    fun corrigirAmostras(carro: Long, ms: Long, fatorLitros: Double) {
        writableDatabase.execSQL("UPDATE amostra SET litros = litros * $fatorLitros, kml = MIN(kml / $fatorLitros, 30) WHERE carro = $carro AND t > $ms")
    }

    fun amostras(carro: Long, de: Long, ate: Long): List<Amostra> =
        consultar("SELECT t,kml,km,litros FROM amostra WHERE carro=? AND t BETWEEN ? AND ? ORDER BY t", carro, de, ate) {
            Amostra(it.getLong(0), it.getDouble(1), if (it.isNull(2)) null else it.getDouble(2), if (it.isNull(3)) null else it.getDouble(3))
        }

    // Abastecimentos

    fun salvarAbastecimento(carro: Long, a: Abastecimento, antes: EstadoCarro) {
        writableDatabase.execSQL("UPDATE abastecimento SET antes=NULL WHERE carro=$carro")
        writableDatabase.insertOrThrow("abastecimento", null, valores(a).apply { put("carro", carro); put("antes", EstadoJson.escrever(antes)) })
    }

    fun atualizarAbastecimento(id: Long, a: Abastecimento) {
        writableDatabase.update("abastecimento", valores(a), "id=?", arrayOf(id.toString()))
    }

    fun excluirAbastecimento(id: Long) { writableDatabase.delete("abastecimento", "id=?", arrayOf(id.toString())) }

    private fun valores(a: Abastecimento) = ContentValues().apply {
        put("t", a.tMs); put("litros", a.litros); put("combustivel", a.combustivel.name)
        put("preco", a.precoL); put("encheu", if (a.encheu) 1 else 0); put("etanol", a.etanolPct)
    }

    fun abastecimentos(carro: Long): List<AbastecimentoSalvo> =
        consultar("SELECT id,t,litros,combustivel,preco,encheu,etanol,antes FROM abastecimento WHERE carro=? ORDER BY t DESC LIMIT 200", carro) {
            AbastecimentoSalvo(
                it.getLong(0),
                Abastecimento(it.getLong(1), it.getDouble(2), Combustivel.valueOf(it.getString(3)), it.getDouble(4), it.getInt(5) == 1, it.getDouble(6)),
                it.getString(7)?.let { s -> completar(carro, s) },
            )
        }

    private companion object { const val COMECO = "(CASE WHEN inicio > 0 THEN inicio ELSE fim END)" }
}
