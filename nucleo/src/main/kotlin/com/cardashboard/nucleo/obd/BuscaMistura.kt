package com.cardashboard.nucleo.obd

import com.cardashboard.nucleo.contratos.Leitura
import java.io.IOException

/** Por que a busca parou de vez neste carro. */
enum class FimBusca(val texto: String) {
    RECUSADA("Seu leitor não aceita essas perguntas."),
    TRAVOU("Seu leitor travou com essas perguntas, e a busca parou."),
    SEM_RESPOSTA("O motor não respondeu a nenhuma dessas perguntas."),
    OUTRA_REDE("A rede deste carro não serve para essas perguntas."),
}

/** Onde a busca está, para continuar na próxima viagem. */
data class EstadoBusca(
    /** A última pergunta feita na rodada atual. Nulo entre uma rodada e outra. */
    val ultima: String? = null,
    val rodadas: Int = 0,
    /** Não pergunta antes desta hora: é o descanso entre rodadas ou depois de uma falha. */
    val esperaAteMs: Long = 0,
    /** Perguntas que o motor já respondeu. */
    val aceitas: Set<String> = emptySet(),
    /** Perguntas que o leitor não conseguiu terminar. Não são repetidas. */
    val puladas: Set<String> = emptySet(),
    /** A pergunta em curso, até chegar uma leitura normal. Se o leitor cair ou se calar antes disso, a culpa pode ser dela. */
    val suspeita: String? = null,
    val suspeitaMs: Long = 0,
    val falhas: Int = 0,
    val fim: FimBusca? = null,
) {
    private val respondidas get() = aceitas.count { it in PerguntasMotor.fabricante }

    /** O que dizer ao motorista. */
    fun resumo(): String {
        val total = PerguntasMotor.fabricante.size
        return when {
            fim != null -> "${fim.texto} O app continua com a estimativa pelos abastecimentos."
            rodadas == 0 && ultima == null -> "O app ainda não perguntou ao motor. Ele tenta sozinho quando o carro para."
            rodadas == 0 -> "Primeira rodada: ${PerguntasMotor.fabricante.indexOf(ultima) + 1} de $total perguntas."
            respondidas == 0 -> "O motor não respondeu a nenhuma das $total perguntas. O app vai tentar mais uma vez."
            else -> "O motor respondeu a $respondidas de $total perguntas. ${if (rodadas == 1) "1 rodada guardada" else "$rodadas rodadas guardadas"}.\n" +
                "Envie as respostas depois de 2 ou 3 abastecimentos com misturas bem diferentes."
        }
    }

    /** Se algo deu errado, pergunta tudo de novo. O que o motor já respondeu continua valendo. */
    fun recomecado() = if (fim == null && falhas == 0 && puladas.isEmpty()) this else EstadoBusca(aceitas = aceitas)

    fun texto() = "ultima=${ultima ?: ""};rodadas=$rodadas;espera=$esperaAteMs;aceitas=${aceitas.joinToString(",")};puladas=${puladas.joinToString(",")};" +
        "suspeita=${suspeita ?: ""};suspeitaMs=$suspeitaMs;falhas=$falhas;fim=${fim?.name ?: ""}"

    companion object {
        /** Um texto estragado recomeça a busca, sem derrubar nada. */
        fun ler(s: String?): EstadoBusca {
            val m = s.orEmpty().trim().split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            fun uma(k: String) = m[k]?.takeIf { it in PerguntasMotor.todas }
            fun lista(k: String) = m[k].orEmpty().split(',').filter { it in PerguntasMotor.todas }.toSet()
            return EstadoBusca(
                uma("ultima"), m["rodadas"]?.toIntOrNull() ?: 0, m["espera"]?.toLongOrNull() ?: 0, lista("aceitas"), lista("puladas"),
                uma("suspeita"), m["suspeitaMs"]?.toLongOrNull() ?: 0, m["falhas"]?.toIntOrNull() ?: 0, FimBusca.entries.firstOrNull { it.name == m["fim"] },
            )
        }
    }
}

/**
 * Procura no motor a resposta que traz a mistura aprendida por ele (RF-15, specs/mistura/spec.md). Só pergunta e guarda:
 * nada daqui entra no consumo. Uma instância vale por uma conexão com o leitor.
 *
 * [guardar] recebe o estado novo e, quando houver, a linha a gravar: hora; rodada; pergunta; rpm; pressão; ar; resposta.
 */
class BuscaMistura(inicial: EstadoBusca, private val relogio: () -> Long, private val guardar: (EstadoBusca, String?) -> Unit) {
    private var estado = inicial
    private var boas = 0
    private var paradas = 0
    private var perdas = 0
    private var redeCerta = false
    /** Fez uma pergunta e ainda não viu a leitura normal seguinte. */
    private var perguntou = false
    /** Não pergunta mais nada até a próxima conexão. */
    private var chega = false

    /** Chamada entre duas leituras normais, com a última delas. Faz no máximo uma pergunta. */
    @Throws(IOException::class)
    fun passo(l: Leitura, cliente: ClienteElm, contexto: () -> String) {
        if (estado.fim != null) return
        val ar = l.mapKpa ?: l.mafGs ?: l.vazaoLh
        val boa = l.velocidadeKmH != null && l.rpm != null && ar != null
        conferirLeitor(boa, calado = l.velocidadeKmH == null && l.rpm == null && ar == null, cliente)
        boas = if (boa) boas + 1 else 0
        paradas = if (boa && l.velocidadeKmH == 0.0) paradas + 1 else 0
        if (estado.fim != null || chega || boas < BOAS || paradas < PARADAS || !cliente.carroParado) return
        // Uma espera maior que a possível vem de um relógio que foi acertado, e não vale.
        if (estado.esperaAteMs - relogio() in 1..FALHA_MS) return
        if (redeCerta) perguntar(l, cliente, contexto) else conferirRede(cliente)
    }

    /** O próprio app parou de ler, talvez no meio de uma pergunta. O leitor não tem culpa. */
    fun encerrar() { if (estado.suspeita != null) mudar(estado.copy(suspeita = null)) }

    /** O consumo vale mais que a busca: a leitura normal depois de cada pergunta diz se ela fez mal ao leitor. */
    private fun conferirLeitor(boa: Boolean, calado: Boolean, cliente: ClienteElm) {
        if (perguntou) {
            perguntou = false
            // Calado de vez, ele pode ter ficado preso no endereço do motor, e reiniciar resolve. Com a ignição desligada, não muda nada.
            if (calado) { cliente.iniciar(); return }
            if (!boa && ++perdas >= PERDAS) chega = true
            mudar(estado.copy(suspeita = null))
        } else if (boa && estado.suspeita != null) julgar(estado.suspeita!!)
    }

    /** As leituras voltaram depois de parar em uma pergunta. Se foi logo, a culpa era dela. Se demorou, era a ignição desligada. */
    private fun julgar(pergunta: String) {
        val logo = relogio() - estado.suspeitaMs in 0..VOLTA_MS
        estado = estado.copy(suspeita = null)
        if (!logo) return mudar(estado)
        estado = estado.copy(ultima = pergunta, puladas = estado.puladas + pergunta)
        falhou(FimBusca.TRAVOU)
    }

    /** Estes endereços só valem em CAN de 11 bits: 6 (500 kbit/s) e 8 (250 kbit/s). */
    private fun conferirRede(cliente: ClienteElm) {
        when (cliente.rede()) {
            '6', '8' -> redeCerta = true
            null -> falhou(FimBusca.RECUSADA)
            else -> mudar(estado.copy(fim = FimBusca.OUTRA_REDE))
        }
    }

    private fun perguntar(l: Leitura, cliente: ClienteElm, contexto: () -> String) {
        val p = proxima() ?: return fecharRodada()
        if (estado.ultima == null) guardar(estado, linha(l, "contexto", contexto()))
        // Guardada antes de perguntar: se a conexão cair, a próxima sabe onde foi. Quem reconecta é o ciclo de leitura.
        mudar(estado.copy(suspeita = p, suspeitaMs = relogio()))
        val r = cliente.perguntarAoMotor(p, LIMITE_MS)
        perguntou = r is RespostaMotor.Texto || r == RespostaMotor.Demorou
        when (r) {
            is RespostaMotor.Texto -> mudar(estado.copy(ultima = p, aceitas = if (RespostaElm.aceitou(p, r.bruto)) estado.aceitas + p else estado.aceitas), linha(l, p, r.bruto))
            RespostaMotor.Demorou -> { chega = true; mudar(estado.copy(ultima = p, puladas = estado.puladas + p), linha(l, p, "demorou")) }
            RespostaMotor.Andando -> mudar(estado.copy(suspeita = null))
            RespostaMotor.LeitorRecusou -> { estado = estado.copy(suspeita = null); falhou(FimBusca.RECUSADA) }
        }
    }

    /** As primeiras rodadas perguntam tudo, porque uma resposta boa pode se perder. Depois, só o que o motor já respondeu. */
    private fun proxima(): String? {
        val resto = if (estado.ultima == null) PerguntasMotor.todas else PerguntasMotor.todas.dropWhile { it != estado.ultima }.drop(1)
        return resto.firstOrNull { it !in estado.puladas && (estado.rodadas < RODADAS_CHEIAS || it in PerguntasMotor.contexto || it in estado.aceitas) }
    }

    private fun fecharRodada() {
        val n = estado.rodadas + 1
        val mudo = n >= RODADAS_CHEIAS && estado.aceitas.none { it in PerguntasMotor.fabricante }
        mudar(estado.copy(ultima = null, rodadas = n, esperaAteMs = relogio() + DESCANSO_MS, fim = if (mudo) FimBusca.SEM_RESPOSTA else null))
    }

    private fun falhou(motivo: FimBusca) {
        chega = true
        val n = estado.falhas + 1
        mudar(estado.copy(falhas = n, esperaAteMs = relogio() + FALHA_MS, fim = if (n >= FALHAS) motivo else null))
    }

    private fun mudar(novo: EstadoBusca, linha: String? = null) { estado = novo; guardar(novo, linha) }

    private fun linha(l: Leitura, pergunta: String, resposta: String) =
        listOf(relogio(), estado.rodadas + 1, pergunta, l.rpm ?: "", l.mapKpa ?: "", l.arC ?: "", RespostaElm.emUmaLinha(resposta)).joinToString(";")

    private companion object {
        /** Leituras normais completas e seguidas antes de perguntar. */
        const val BOAS = 10
        /** Leituras seguidas com o carro parado, para não perguntar no instante em que ele para ou sai. */
        const val PARADAS = 3
        const val LIMITE_MS = 1_500L
        const val DESCANSO_MS = 20 * 60_000L
        /** Depois de uma falha, só na próxima viagem. É a maior espera possível. */
        const val FALHA_MS = 60 * 60_000L
        const val RODADAS_CHEIAS = 2
        /** Leituras incompletas logo depois de uma pergunta que encerram a busca nesta conexão. */
        const val PERDAS = 3
        /** Falhas do leitor que encerram a busca neste carro. */
        const val FALHAS = 2
        /** Tempo para reiniciar o leitor ou reconectar. Uma parada com a ignição desligada costuma demorar mais. */
        const val VOLTA_MS = 60_000L
    }
}
