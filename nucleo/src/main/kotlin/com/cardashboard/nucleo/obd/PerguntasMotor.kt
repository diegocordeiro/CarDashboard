package com.cardashboard.nucleo.obd

/**
 * As perguntas de leitura que a busca da mistura pode fazer ao motor (RF-15). A lista é fechada: o resto é bloqueado (RNF-05).
 * Saiu das listas públicas de Hyundai e Kia do projeto OBDb. Aumentar exige aprovação do dono do projeto.
 */
object PerguntasMotor {
    /** Consultas comuns, já permitidas, que ajudam a interpretar as respostas: módulos, água, correções da mistura e tensão. */
    val contexto = listOf("0100", "0105", "0106", "0107", "0142")

    /** Modo 21: um bloco de dados por número. Modo 22: um dado por endereço. Os dois só leem. */
    val fabricante = (
        "00 01 02 03 04 05 06 07 08 0A 0B 0D 0E 13 14 15 16 17 18 19 1A 1B 1D 20 21 22 23 27 A0 B3".split(" ").map { "21$it" } +
            ("21A0 E001 E002 E003 E004 E005 E006 E007 E009 E00A E00D E00E E010 E011 E013 E014 E019 E01D E020 E021 E023 E0F1 E0F2 " +
                "ED01 ED02 ED03 ED04 ED05 ED06 ED07 ED08 ED13 ED1D ED27 ED29 ED94").split(" ").map { "22$it" }
        )

    val todas = contexto + fabricante
}
