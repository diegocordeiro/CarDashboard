package com.cardashboard.nucleo.obd

import com.cardashboard.nucleo.contratos.Formula

enum class Situacao(val nome: String) {
    UTILIZAVEL("Utilizável"), SEM_VARIACAO("Não variou no teste"), SEM_VALOR("Declarado, sem valor"), AUSENTE("Ausente")
}

data class ResultadoSensor(val pid: Pid, val situacao: Situacao, val ultimo: Double?, val respostasPct: Int)

data class Relatorio(
    val leitor: String, val sensores: List<ResultadoSensor>, val formula: Formula,
    val leiturasPorSegundo: Double, val etanolPct: Double?, val etanolConsulta: String?, val csv: String,
)

/** Teste da etapa 0: mede quais sensores servem e com que velocidade respondem. */
class TesteSensores(private val cliente: ClienteElm, private val relogio: () -> Long) {
    private val precisamVariar = setOf(Pid.MAF, Pid.MAP, Pid.VAZAO)

    fun executar(leitor: String, duracaoMs: Long, continuar: () -> Boolean = { true }, progresso: (Int) -> Unit = {}): Relatorio {
        val declarados = cliente.declarados()
        val ativos = Pid.entries.filter { it.codigo in declarados }
        val tentativas = HashMap<Pid, Int>()
        val valores = HashMap<Pid, MutableList<Double>>()
        val csv = StringBuilder("t_ms;pid;bruto;valor;latencia_ms\n")
        val inicio = relogio()
        var voltas = 0
        while (ativos.isNotEmpty() && continuar() && relogio() - inicio < duracaoMs) {
            for (pid in ativos) {
                val t0 = relogio()
                val bruto = cliente.enviar(pid.comando)
                val t1 = relogio()
                val v = pid.valor(bruto)
                tentativas.merge(pid, 1, Int::plus)
                if (v != null) valores.getOrPut(pid) { mutableListOf() } += v
                csv.append("${t0 - inicio};${pid.comando};${bruto.replace(Regex("[\\r\\n>;]+"), " ").trim()};${v ?: ""};${t1 - t0}\n")
            }
            voltas++
            progresso(((relogio() - inicio) * 100 / duracaoMs).toInt().coerceAtMost(100))
        }
        val sensores = Pid.entries.map { pid ->
            val n = tentativas[pid] ?: 0
            val v = valores[pid].orEmpty()
            val pct = if (n == 0) 0 else v.size * 100 / n
            val situacao = when {
                pid !in ativos -> Situacao.AUSENTE
                pct < 95 -> Situacao.SEM_VALOR
                pid in precisamVariar && v.distinct().size < 2 -> Situacao.SEM_VARIACAO
                else -> Situacao.UTILIZAVEL
            }
            ResultadoSensor(pid, situacao, v.lastOrNull(), pct)
        }
        val uteis = sensores.filter { it.situacao == Situacao.UTILIZAVEL }.map { it.pid }.toSet()
        val formula = when {
            Pid.VAZAO in uteis -> Formula.VAZAO
            Pid.MAF in uteis -> Formula.MAF
            uteis.containsAll(listOf(Pid.MAP, Pid.RPM, Pid.AR)) -> Formula.MAP
            else -> Formula.NENHUMA
        }
        // Velocidade das três leituras essenciais juntas (PB-03).
        val essenciais = listOf(Pid.RPM, Pid.VELOCIDADE, Pid.MAF).filter { it in ativos }
        val t0 = relogio()
        if (essenciais.isNotEmpty()) repeat(10) { essenciais.forEach { cliente.ler(it) } }
        val taxa = if (essenciais.isEmpty()) 0.0 else 10_000.0 / (relogio() - t0).coerceAtLeast(1)

        val padrao = valores[Pid.ETANOL]?.lastOrNull()
        val fabricante = if (padrao == null) cliente.etanolFabricante() else null
        val consulta = when { padrao != null -> "0152"; fabricante != null -> "220052"; else -> null }
        return Relatorio(leitor, sensores, formula, taxa, padrao ?: fabricante, consulta, csv.toString())
    }
}
