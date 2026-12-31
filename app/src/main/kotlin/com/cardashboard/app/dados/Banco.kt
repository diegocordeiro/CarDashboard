package com.cardashboard.app.dados

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import com.cardashboard.nucleo.contratos.Abastecimento
import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.contratos.Combustivel
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.trips.Amostra
import com.cardashboard.nucleo.trips.EstadoCarro
import com.cardashboard.nucleo.trips.ViagemSalva
import java.io.File

data class AbastecimentoSalvo(val id: Long, val dados: Abastecimento, /** Só o último guarda o estado anterior. */ val antes: EstadoCarro?)

class Banco(ctx: Context, aoEstragar: (String) -> Unit = {}) : SQLiteOpenHelper(ctx, NOME, null, Esquema.VERSAO, Defeito(aoEstragar)) {
    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) = Esquema.CRIAR.forEach(db::execSQL)
    override fun onUpgrade(db: SQLiteDatabase, antiga: Int, nova: Int) = Esquema.atualizar(antiga).forEach(db::execSQL)

    /** Contas da manutenção de cada carro. */
    val manutencao = BancoManutencao(this)

    internal fun <T> consultar(sql: String, vararg args: Any, f: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { c -> buildList { while (c.moveToNext()) add(f(c)) } }

    /** Grava tudo ou nada, para uma queda no meio não deixar os dados pela metade. */
    fun <T> deUmaVez(f: () -> T): T = writableDatabase.run {
        beginTransaction()
        try { f().also { setTransactionSuccessful() } } finally { endTransaction() }
    }

    /** Nada foi gravado ainda, em nenhum carro. */
    fun vazio(): Boolean = consultar("SELECT EXISTS(SELECT 1 FROM viagem) + EXISTS(SELECT 1 FROM abastecimento) + EXISTS(SELECT 1 FROM servico) + EXISTS(SELECT 1 FROM plano)") { it.getInt(0) == 0 }.first()

    /** Falso se alguma parte não puder ser lida. Lê tudo: só vale a pena depois de um defeito. */
    fun integro(): Boolean = try { consultar("PRAGMA integrity_check") { it.getString(0) }.firstOrNull() == "ok" } catch (_: SQLiteException) { false }

    /** Copia de um banco com defeito tudo que ainda der para ler. Só o trecho estragado fica de fora. Este banco precisa estar vazio. */
    fun recuperar(velho: File) {
        val db = writableDatabase
        db.execSQL("ATTACH DATABASE ? AS velho", arrayOf(velho.path))
        try {
            val tabelas = consultar("SELECT name FROM main.sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite%' AND name NOT LIKE 'android%'") { it.getString(0) }
            for (t in tabelas - "amostra") recuperar(db, t)
            criarCarrosPerdidos()
            recuperar(db, "amostra") // a maior por último: se o app cair no meio, só faltam pontos dos gráficos
        } finally {
            db.execSQL("DETACH DATABASE velho")
            close() // juntar dois bancos muda o modo de gravação; ao abrir de novo, volta ao normal
        }
    }

    /** Sem a linha do carro, o que é dele iria parar no próximo carro cadastrado. */
    private fun criarCarrosPerdidos() {
        val donos = listOf("viagem", "abastecimento", "servico", "plano", "hodometro").flatMap { t -> consultar("SELECT DISTINCT carro FROM $t WHERE carro NOT IN (SELECT id FROM carro)") { it.getLong(0) } }
        for (id in donos.toSortedSet()) writableDatabase.insertOrThrow("carro", null, valores(Carro(nome = "Carro $id")).apply { put("id", id) })
    }

    private fun recuperar(db: SQLiteDatabase, tabela: String) {
        fun colunas(banco: String) = consultar("SELECT name FROM pragma_table_info(?, ?)", tabela, banco) { it.getString(0) }
        val velhas = try { colunas("velho") } catch (_: SQLiteException) { emptyList() }
        val c = colunas("main").filter { it in velhas }.joinToString() // um banco antigo tem menos colunas
        if (c.isEmpty()) return
        val ultima = try { consultar("SELECT max(rowid) FROM velho.$tabela") { it.getLong(0) }.first() } catch (_: SQLiteException) { 1L shl 32 }
        var falhas = 0
        // Sem transação em volta: depois de um defeito, o SQLite recusaria o resto dela. Cada faixa entra inteira ou não entra.
        fun copiar(de: Long, ate: Long) {
            if (falhas > 2_000) return // uma tabela perdida não pode prender a abertura do app
            try { db.execSQL("INSERT OR IGNORE INTO main.$tabela($c) SELECT $c FROM velho.$tabela WHERE rowid BETWEEN ? AND ?", arrayOf<Any>(de, ate)) }
            catch (_: SQLiteException) { falhas++; if (de < ate) { val meio = de + (ate - de) / 2; copiar(de, meio); copiar(meio + 1, ate) } }
        }
        copiar(1, ultima)
    }

    /** Km medidos desde [ms], inclusive em uma viagem que o motorista zerou. */
    fun kmDesde(carro: Long, ms: Long): Double = consultar("SELECT TOTAL(km) FROM amostra WHERE carro=? AND t>=?", carro, ms) { it.getDouble(0) }.first()

    /** Cópia íntegra em um arquivo só, mesmo com o app gravando (RF-30). */
    fun copiarPara(f: File) {
        f.delete()
        writableDatabase.execSQL("VACUUM INTO ?", arrayOf(f.path))
    }

    // Carros

    fun carros(): List<Carro> = consultar("SELECT id,nome,tanque,cilindrada,calibracao,fator,bluetooth FROM carro ORDER BY id") {
        Carro(it.getLong(0), it.getString(1), if (it.isNull(2)) null else it.getDouble(2), it.getDouble(3), it.getDouble(4), it.getDouble(5), it.getString(6))
    }

    private fun valores(c: Carro) = ContentValues().apply {
        put("nome", c.nome); put("tanque", c.tanqueL); put("cilindrada", c.cilindradaL)
        put("calibracao", c.calibracao); put("fator", c.fatorDistancia); put("bluetooth", c.bluetoothCentral)
    }

    fun salvarCarro(c: Carro): Long {
        val v = valores(c)
        if (c.id == 0L) return writableDatabase.insertOrThrow("carro", null, v)
        writableDatabase.update("carro", v, "id=?", arrayOf(c.id.toString()))
        return c.id
    }

    fun excluirCarro(id: Long) = deUmaVez {
        manutencao.excluirCarro(id)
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
        val primeiro = primeiroPreco(carro)
        val emCurso = ViagemSalva(0, Long.MAX_VALUE, e.a)
        val viagens = viagens(carro, "A", Int.MAX_VALUE).filter { it.comecoMs != emCurso.comecoMs } + emCurso
        fun separar(t: Trip) = t.copy(kmSemPreco = semPreco(carro, ViagemSalva(0, Long.MAX_VALUE, t), viagens, primeiro))
        return e.copy(a = e.a.copy(kmSemPreco = semPreco(emCurso, primeiro)), b = separar(e.b), geral = separar(e.geral))
    }

    private fun separarHistorico(carro: Long) = deUmaVez {
        val primeiro = primeiroPreco(carro)
        val viagens = viagens(carro, "A", Int.MAX_VALUE)
        (viagens.map { it to semPreco(it, primeiro) } + viagens(carro, "B", Int.MAX_VALUE).map { it to semPreco(carro, it, viagens, primeiro) })
            .forEach { (v, km) -> if (km != v.trip.kmSemPreco) atualizarViagem(v.copy(trip = v.trip.copy(kmSemPreco = km))) }
    }

    /** Momento e preço do primeiro abastecimento. */
    private fun primeiroPreco(carro: Long): Pair<Long, Double>? =
        consultar("SELECT t,preco FROM abastecimento WHERE carro=? ORDER BY t LIMIT 1", carro) { it.getLong(0) to it.getDouble(1) }.firstOrNull()

    /** Sem custo, a viagem toda é sem preço. Na que passou pelo primeiro abastecimento, o custo mostra quantos litros já tinham preço. */
    private fun semPreco(v: ViagemSalva, primeiro: Pair<Long, Double>?): Double = v.trip.run {
        when {
            kmSemPreco > 0 -> kmSemPreco
            custo <= 0 -> km
            primeiro != null && primeiro.first in v.comecoMs until v.fimMs && litros > 0 -> km * (1 - custo / (primeiro.second * litros)).coerceIn(0.0, 1.0)
            else -> 0.0
        }
    }

    /** O mesmo para um tanque ou o total, somando as [viagens] do período. Da que já rodava no começo dele, valem só as leituras seguintes. */
    private fun semPreco(carro: Long, t: ViagemSalva, viagens: List<ViagemSalva>, primeiro: Pair<Long, Double>?): Double {
        if (t.trip.kmSemPreco > 0) return t.trip.kmSemPreco
        if (t.trip.custo <= 0) return t.trip.km
        val de = t.trip.inicioMs
        // O tanque aberto na instalação e fechado no primeiro abastecimento mede exatamente isso, até as viagens zeradas à mão, que não ficam no histórico.
        if (de == 0L && primeiro != null) consultar("SELECT km FROM viagem WHERE carro=? AND tipo='B' AND inicio=0 AND custo=0 AND fim=?", carro, primeiro.first) { it.getDouble(0) }.firstOrNull()?.let { return minOf(t.trip.km, it) }
        return minOf(t.trip.km, viagens.filter { it.fimMs > de && it.comecoMs < t.fimMs }.sumOf { v ->
            val km = semPreco(v, primeiro)
            if (km == 0.0 || v.comecoMs >= de) km
            else minOf(km, consultar("SELECT TOTAL(km) FROM amostra WHERE carro=? AND t > ? AND t <= ?", carro, de, minOf(v.fimMs, primeiro?.first ?: v.fimMs)) { it.getDouble(0) }.first())
        })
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

    companion object {
        private const val COMECO = "(CASE WHEN inicio > 0 THEN inicio ELSE fim END)"
        private const val NOME = "consumo.db"

        fun arquivo(ctx: Context): File = ctx.getDatabasePath(NOME)

        /** Guarda ao lado um banco com defeito, para o app começar outro, e devolve onde ele ficou. */
        fun separar(banco: File): File {
            val outro = "${banco.path}.estragado-${System.currentTimeMillis()}"
            for (s in listOf("", "-wal", "-shm")) File(banco.path + s).renameTo(File(outro + s))
            return File(outro)
        }
    }
}

/**
 * O padrão do Android apaga o banco quando acha um defeito, e o backup seguinte gravaria o vazio por cima do bom.
 * Aqui nada é apagado: um banco que nem abre fica guardado ao lado, e o outro é conferido e recuperado ao abrir o app de novo.
 */
private class Defeito(private val avisar: (String) -> Unit) : DatabaseErrorHandler {
    override fun onCorruption(db: SQLiteDatabase) {
        avisar(if (db.isOpen) "Defeito em parte do banco" else "O banco não abre")
        if (!db.isOpen) Banco.separar(File(db.path))
    }
}
