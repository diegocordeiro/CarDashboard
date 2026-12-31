package com.cardashboard.app.dados

/** Tabelas do banco. Mudar uma delas exige subir [VERSAO] e criar o passo em [atualizar]. */
internal object Esquema {
    const val VERSAO = 3

    val CRIAR = listOf(
        "CREATE TABLE carro(id INTEGER PRIMARY KEY AUTOINCREMENT, nome TEXT NOT NULL, tanque REAL, cilindrada REAL NOT NULL, calibracao REAL NOT NULL, fator REAL NOT NULL, bluetooth TEXT, estado TEXT)",
        "CREATE TABLE abastecimento(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, t INTEGER NOT NULL, litros REAL NOT NULL, combustivel TEXT NOT NULL, preco REAL NOT NULL, encheu INTEGER NOT NULL, etanol REAL NOT NULL, antes TEXT)",
        // tipo: A = viagem, B = tanque
        "CREATE TABLE viagem(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, tipo TEXT NOT NULL, inicio INTEGER NOT NULL, fim INTEGER NOT NULL, km REAL NOT NULL, litros REAL NOT NULL, custo REAL NOT NULL, semPreco REAL NOT NULL DEFAULT 0)",
        "CREATE TABLE amostra(carro INTEGER NOT NULL, t INTEGER NOT NULL, kml REAL NOT NULL, km REAL, litros REAL)",
        "CREATE INDEX i_viagem ON viagem(carro, tipo, fim)",
        "CREATE INDEX i_amostra ON amostra(carro, t)",
    )

    /** Leva um banco da versão [antiga] até a atual sem perder dados. */
    fun atualizar(antiga: Int): List<String> = buildList {
        // Versão 2: km e litros de cada amostra, para o gráfico somar em vez de fazer média de médias (RF-06).
        if (antiga < 2) for (coluna in listOf("km", "litros")) add("ALTER TABLE amostra ADD COLUMN $coluna REAL")
        // Versão 3: km rodados antes do primeiro preço, para o custo por km (RF-17).
        if (antiga < 3) add("ALTER TABLE viagem ADD COLUMN semPreco REAL NOT NULL DEFAULT 0")
    }
}
