package com.cardashboard.app.dados

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.cardashboard.nucleo.contratos.LeituraHodometro
import com.cardashboard.nucleo.contratos.Peca
import com.cardashboard.nucleo.contratos.PlanoRevisao
import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.manutencao.Etapa
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Plano de revisão, hodômetro, serviços e avisos já mostrados, por carro (RF-24 a RF-28). */
class BancoManutencao(private val b: Banco) {
    private val db get() = b.writableDatabase

    fun plano(carro: Long): PlanoRevisao? = b.consultar("SELECT cadaKm,cadaMeses,dia,hodometro,contaDaqui FROM plano WHERE carro=?", carro) {
        PlanoRevisao(if (it.isNull(0)) null else it.getDouble(0), if (it.isNull(1)) null else it.getInt(1), LocalDate.ofEpochDay(it.getLong(2)), it.getDouble(3), it.getInt(4) == 1)
    }.firstOrNull()

    fun salvarPlano(carro: Long, p: PlanoRevisao) {
        db.insertWithOnConflict("plano", null, ContentValues().apply {
            put("carro", carro); put("cadaKm", p.cadaKm); put("cadaMeses", p.cadaMeses); put("dia", p.dia.toEpochDay()); put("hodometro", p.hodometroKm); put("contaDaqui", if (p.contaDaqui) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // Hodômetro (RF-25)

    fun leituras(carro: Long): List<LeituraHodometro> =
        b.consultar("SELECT t,km,rodado FROM hodometro WHERE carro=? ORDER BY t,id", carro) { LeituraHodometro(it.getLong(0), it.getDouble(1), it.getDouble(2)) }

    fun informar(carro: Long, l: LeituraHodometro, servico: Long? = null) {
        db.insertOrThrow("hodometro", null, ContentValues().apply { put("carro", carro); put("t", l.tMs); put("km", l.hodometroKm); put("rodado", l.rodadoKm); put("servico", servico) })
    }

    // Serviços (RF-24)

    fun servicos(carro: Long): List<Servico> {
        val pecas = b.consultar("SELECT servico,nome,quantidade,preco,nota,acompanhar,limiteKm,limiteMeses FROM peca WHERE servico IN (SELECT id FROM servico WHERE carro=?) ORDER BY id", carro) {
            it.getLong(0) to Peca(it.getString(1), it.getInt(2), it.getDouble(3), it.getString(4), it.getInt(5) == 1, if (it.isNull(6)) null else it.getDouble(6), if (it.isNull(7)) null else it.getInt(7))
        }.groupBy({ it.first }, { it.second })
        return b.consultar("SELECT id,dia,hodometro,revisao,maoDeObra FROM servico WHERE carro=? ORDER BY dia DESC,hodometro DESC,id DESC", carro) {
            Servico(it.getLong(0), LocalDate.ofEpochDay(it.getLong(1)), it.getDouble(2), it.getInt(3) == 1, it.getDouble(4), pecas[it.getLong(0)].orEmpty())
        }
    }

    /**
     * Grava um serviço novo ou corrigido. [leitura] é o hodômetro que um serviço de hoje informa, ou nulo.
     * Corrigir o hodômetro de um serviço corrige também o valor que ele tinha informado no dia.
     */
    fun salvarServico(carro: Long, s: Servico, leitura: LeituraHodometro?): Long = b.deUmaVez {
        val v = ContentValues().apply { put("carro", carro); put("dia", s.dia.toEpochDay()); put("hodometro", s.hodometroKm); put("revisao", if (s.revisao) 1 else 0); put("maoDeObra", s.maoDeObra) }
        val id = if (s.id == 0L) db.insertOrThrow("servico", null, v) else s.id.also { db.update("servico", v, "id=?", arrayOf("$it")) }
        db.delete("peca", "servico=?", arrayOf("$id"))
        for (p in s.pecas) db.insertOrThrow("peca", null, ContentValues().apply {
            put("servico", id); put("nome", p.nome); put("quantidade", p.quantidade); put("preco", p.precoCada); put("nota", p.nota)
            put("acompanhar", if (p.acompanhar) 1 else 0); put("limiteKm", p.limiteKm); put("limiteMeses", p.limiteMeses)
        })
        val informou = b.consultar("SELECT t FROM hodometro WHERE servico=?", id) { it.getLong(0) }.firstOrNull()
        if (informou != null && Instant.ofEpochMilli(informou).atZone(ZoneId.systemDefault()).toLocalDate() == s.dia)
            db.update("hodometro", ContentValues().apply { put("km", s.hodometroKm) }, "servico=?", arrayOf("$id"))
        else {
            db.delete("hodometro", "servico=?", arrayOf("$id"))
            if (leitura != null) informar(carro, leitura, id)
        }
        id
    }

    fun excluirServico(id: Long) = b.deUmaVez {
        db.delete("hodometro", "servico=?", arrayOf("$id")); db.delete("peca", "servico=?", arrayOf("$id")); db.delete("servico", "id=?", arrayOf("$id"))
    }

    /** As notas de todos os carros que alguma peça usa. */
    fun notasUsadas(): Set<String> = b.consultar("SELECT DISTINCT nota FROM peca WHERE nota IS NOT NULL") { it.getString(0) }.toSet()

    // Avisos (RF-28)

    fun avisadas(carro: Long): Map<String, Etapa> =
        b.consultar("SELECT chave,etapa FROM aviso WHERE carro=?", carro) { it.getString(0) to Etapa.entries[it.getInt(1).coerceIn(0, Etapa.entries.lastIndex)] }.toMap()

    fun guardarAvisadas(carro: Long, m: Map<String, Etapa>) = b.deUmaVez {
        db.delete("aviso", "carro=?", arrayOf("$carro"))
        for ((k, e) in m) db.insertOrThrow("aviso", null, ContentValues().apply { put("carro", carro); put("chave", k); put("etapa", e.ordinal) })
    }

    internal fun excluirCarro(id: Long) {
        db.delete("peca", "servico IN (SELECT id FROM servico WHERE carro=?)", arrayOf("$id"))
        for (t in listOf("servico", "hodometro", "plano", "aviso")) db.delete(t, "carro=?", arrayOf("$id"))
    }
}
