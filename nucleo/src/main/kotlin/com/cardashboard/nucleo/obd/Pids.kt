package com.cardashboard.nucleo.obd

enum class Pid(val codigo: Int, val nome: String, val unidade: String, val bytes: Int, val minimo: Double, val maximo: Double, val converter: (IntArray) -> Double) {
    INJECAO(0x03, "Estado da injeção", "", 2, 0.0, 255.0, { it[0].toDouble() }),
    CARGA(0x04, "Carga do motor", "%", 1, 0.0, 100.0, { it[0] * 100.0 / 255 }),
    CORRECAO_CURTA(0x06, "Correção curta", "%", 1, -100.0, 99.3, { it[0] * 100.0 / 128 - 100 }),
    CORRECAO_LONGA(0x07, "Correção longa", "%", 1, -100.0, 99.3, { it[0] * 100.0 / 128 - 100 }),
    MAP(0x0B, "Pressão do coletor", "kPa", 1, 5.0, 255.0, { it[0].toDouble() }),
    RPM(0x0C, "Rotação", "rpm", 2, 0.0, 9000.0, { (it[0] * 256 + it[1]) / 4.0 }),
    VELOCIDADE(0x0D, "Velocidade", "km/h", 1, 0.0, 255.0, { it[0].toDouble() }),
    AR(0x0F, "Ar de admissão", "°C", 1, -40.0, 215.0, { it[0] - 40.0 }),
    MAF(0x10, "Fluxo de ar", "g/s", 2, 0.0, 655.35, { (it[0] * 256 + it[1]) / 100.0 }),
    BORBOLETA(0x11, "Borboleta", "%", 1, 0.0, 100.0, { it[0] * 100.0 / 255 }),
    NIVEL(0x2F, "Nível do tanque", "%", 1, 0.0, 100.0, { it[0] * 100.0 / 255 }),
    /** Sem o sensor, a resposta costuma ser o começo ou o fim da escala: -40 ou 215 °C. */
    AMBIENTE(0x46, "Temperatura externa", "°C", 1, -39.0, 80.0, { it[0] - 40.0 }),
    LAMBDA(0x44, "Relação ar-combustível", "λ", 2, 0.3, 2.0, { (it[0] * 256 + it[1]) * 2.0 / 65536 }),
    TIPO_COMBUSTIVEL(0x51, "Tipo de combustível", "", 1, 0.0, 255.0, { it[0].toDouble() }),
    ETANOL(0x52, "Percentual de etanol", "%", 1, 0.0, 100.0, { it[0] * 100.0 / 255 }),
    VAZAO(0x5E, "Vazão de combustível", "L/h", 2, 0.0, 200.0, { (it[0] * 256 + it[1]) / 20.0 }),
    // As duas distâncias só no teste, para saber se o hodômetro pode ser conferido sozinho (RF-25).
    DISTANCIA(0x31, "Distância desde que as falhas foram apagadas", "km", 2, 0.0, 65535.0, { it[0] * 256.0 + it[1] }),
    HODOMETRO(0xA6, "Hodômetro", "km", 4, 0.0, 2_000_000.0, { b -> b.fold(0L) { s, x -> s * 256 + x } / 10.0 });

    val comando = "01%02X".format(codigo)

    fun valor(bruto: String): Double? =
        RespostaElm.dados(comando, bruto, bytes)?.let(converter)?.takeIf { it in minimo..maximo }
}
