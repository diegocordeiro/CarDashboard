package com.cardashboard.app.dados

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EsquemaTest {
    /** Tabelas como a versão 1 as criou. Nunca mude este texto: é o que está nos celulares antigos. */
    private val versao1 = listOf(
        "CREATE TABLE carro(id INTEGER PRIMARY KEY AUTOINCREMENT, nome TEXT NOT NULL, tanque REAL, cilindrada REAL NOT NULL, calibracao REAL NOT NULL, fator REAL NOT NULL, bluetooth TEXT, estado TEXT)",
        "CREATE TABLE abastecimento(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, t INTEGER NOT NULL, litros REAL NOT NULL, combustivel TEXT NOT NULL, preco REAL NOT NULL, encheu INTEGER NOT NULL, etanol REAL NOT NULL, antes TEXT)",
        "CREATE TABLE viagem(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, tipo TEXT NOT NULL, inicio INTEGER NOT NULL, fim INTEGER NOT NULL, km REAL NOT NULL, litros REAL NOT NULL, custo REAL NOT NULL)",
        "CREATE TABLE amostra(carro INTEGER NOT NULL, t INTEGER NOT NULL, kml REAL NOT NULL)",
    )
    private val versao2 = versao1.dropLast(1) + "CREATE TABLE amostra(carro INTEGER NOT NULL, t INTEGER NOT NULL, kml REAL NOT NULL, km REAL, litros REAL)"
    private val versao3 = versao2.map { if (it.startsWith("CREATE TABLE viagem")) it.dropLast(1) + ", semPreco REAL NOT NULL DEFAULT 0)" else it }

    private fun tabelas(comandos: List<String>): Map<String, List<String>> = buildMap {
        for (c in comandos) {
            Regex("CREATE TABLE (\\w+)\\((.*)\\)").matchEntire(c)?.let { put(it.groupValues[1], it.groupValues[2].split(", ")) }
            Regex("ALTER TABLE (\\w+) ADD COLUMN (.*)").matchEntire(c)?.let { put(it.groupValues[1], getValue(it.groupValues[1]) + it.groupValues[2]) }
        }
    }

    @Test fun `RF17 banco antigo atualizado fica igual ao banco novo`() {
        val novo = tabelas(Esquema.CRIAR)
        assertEquals(setOf("carro", "abastecimento", "viagem", "amostra", "plano", "hodometro", "servico", "peca", "aviso"), novo.keys)
        assertEquals(novo, tabelas(versao1 + Esquema.atualizar(1)))
        assertEquals(novo, tabelas(versao2 + Esquema.atualizar(2)))
        assertEquals(novo, tabelas(versao3 + Esquema.atualizar(3)))
        assertEquals("os índices novos também", Esquema.CRIAR.filter { "INDEX" in it }.toSet() - Esquema.atualizar(3).toSet(), setOf("CREATE INDEX i_viagem ON viagem(carro, tipo, fim)", "CREATE INDEX i_amostra ON amostra(carro, t)"))
        assertEquals(emptyList<String>(), Esquema.atualizar(Esquema.VERSAO))
    }

    @Test fun `RNF06 a atualizacao so acrescenta colunas e tabelas`() {
        for (v in 1 until Esquema.VERSAO) for (c in Esquema.atualizar(v)) {
            val nova = Regex("CREATE (TABLE|INDEX) (\\w+).*").matchEntire(c)
            assertTrue(c, nova != null || Regex("ALTER TABLE \\w+ ADD COLUMN .*").matches(c))
            // Criar uma tabela que já existe falharia e deixaria o app sem abrir.
            if (nova != null) { assertTrue(c, versao3.none { it.startsWith("CREATE TABLE ${nova.groupValues[2]}(") }); continue }
            // O SQLite recusa coluna obrigatória sem valor padrão quando a tabela já tem linhas.
            assertTrue(c, !c.contains("NOT NULL") || c.contains("DEFAULT"))
        }
    }
}
