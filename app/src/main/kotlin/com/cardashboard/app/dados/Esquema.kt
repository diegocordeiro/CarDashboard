package com.cardashboard.app.dados

/** Tabelas do banco. Mudar uma delas exige subir [VERSAO] e criar o passo em [atualizar]. */
internal object Esquema {
    const val VERSAO = 4

    /** Tabelas da manutenção (RF-24 a RF-28). Dias são contados desde 1970, sem hora nem fuso. */
    private val MANUTENCAO = listOf(
        "CREATE TABLE plano(carro INTEGER PRIMARY KEY, cadaKm REAL, cadaMeses INTEGER, dia INTEGER NOT NULL, hodometro REAL NOT NULL, contaDaqui INTEGER NOT NULL)",
        // servico: o que informou este valor, quando não foi o motorista direto
        "CREATE TABLE hodometro(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, t INTEGER NOT NULL, km REAL NOT NULL, rodado REAL NOT NULL, servico INTEGER)",
        "CREATE TABLE servico(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, dia INTEGER NOT NULL, hodometro REAL NOT NULL, revisao INTEGER NOT NULL, maoDeObra REAL NOT NULL)",
        "CREATE TABLE peca(id INTEGER PRIMARY KEY AUTOINCREMENT, servico INTEGER NOT NULL, nome TEXT NOT NULL, quantidade INTEGER NOT NULL, preco REAL NOT NULL, nota TEXT, acompanhar INTEGER NOT NULL, limiteKm REAL, limiteMeses INTEGER)",
        "CREATE TABLE aviso(carro INTEGER NOT NULL, chave TEXT NOT NULL, etapa INTEGER NOT NULL, PRIMARY KEY(carro, chave))",
        "CREATE INDEX i_hodometro ON hodometro(carro, t)",
        "CREATE INDEX i_servico ON servico(carro, dia)",
        "CREATE INDEX i_peca ON peca(servico)",
    )

    val CRIAR = listOf(
        "CREATE TABLE carro(id INTEGER PRIMARY KEY AUTOINCREMENT, nome TEXT NOT NULL, tanque REAL, cilindrada REAL NOT NULL, calibracao REAL NOT NULL, fator REAL NOT NULL, bluetooth TEXT, estado TEXT)",
        "CREATE TABLE abastecimento(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, t INTEGER NOT NULL, litros REAL NOT NULL, combustivel TEXT NOT NULL, preco REAL NOT NULL, encheu INTEGER NOT NULL, etanol REAL NOT NULL, antes TEXT)",
        // tipo: A = viagem, B = tanque
        "CREATE TABLE viagem(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, tipo TEXT NOT NULL, inicio INTEGER NOT NULL, fim INTEGER NOT NULL, km REAL NOT NULL, litros REAL NOT NULL, custo REAL NOT NULL, semPreco REAL NOT NULL DEFAULT 0)",
        "CREATE TABLE amostra(carro INTEGER NOT NULL, t INTEGER NOT NULL, kml REAL NOT NULL, km REAL, litros REAL)",
        "CREATE INDEX i_viagem ON viagem(carro, tipo, fim)",
        "CREATE INDEX i_amostra ON amostra(carro, t)",
    ) + MANUTENCAO

    /** Leva um banco da versão [antiga] até a atual sem perder dados. */
    fun atualizar(antiga: Int): List<String> = buildList {
        // Versão 2: km e litros de cada amostra, para o gráfico somar em vez de fazer média de médias (RF-06).
        if (antiga < 2) for (coluna in listOf("km", "litros")) add("ALTER TABLE amostra ADD COLUMN $coluna REAL")
        // Versão 3: km rodados antes do primeiro preço, para o custo por km (RF-17).
        if (antiga < 3) add("ALTER TABLE viagem ADD COLUMN semPreco REAL NOT NULL DEFAULT 0")
        // Versão 4: manutenção. Só tabelas novas.
        if (antiga < 4) addAll(MANUTENCAO)
    }
}
