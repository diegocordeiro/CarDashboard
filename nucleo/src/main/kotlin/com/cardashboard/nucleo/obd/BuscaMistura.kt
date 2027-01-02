package com.cardashboard.nucleo.obd

import com.cardashboard.nucleo.contratos.Leitura
import java.io.IOException

/** Por que a busca parou de vez neste carro. */
enum class FimBusca(val texto: String) {
    RECUSADA("Seu leitor não aceita essas perguntas."),
    TRAVOU("O leitor parou de responder durante essas perguntas."),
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
    /** Perguntas que pararam o leitor. Não são repetidas. */
    val puladas: Set<String> = emptySet(),
    /** Vezes em que o leitor recusou a busca ou parou por causa dela. */
    val falhas: Int = 0,
    /** Vezes seguidas em que o carro se calou depois de uma pergunta. Uma pergunta que dê certo zera. */
    val silencios: Int = 0,
    val fim: FimBusca? = null,
    /** A pergunta depois da qual o carro se calou, até as leituras voltarem. Vazia se ela já tinha dado certo. Não vai para o arquivo. */
    val suspeita: String? = null,
    val suspeitaMs: Long = 0,
) {
    private val respondidas get() = aceitas.count { it in PerguntasMotor.fabricante }

    /** O que dizer ao motorista. */
    fun resumo(agoraMs: Long): String {
        val total = PerguntasMotor.fabricante.size
        if (fim != null) return "${fim.texto} A busca parou, e o app continua com a estimativa pelos abastecimentos."
        val onde = when {
            rodadas == 0 && ultima == null && respondidas > 0 -> "O motor já respondeu a $respondidas de $total perguntas. O app vai perguntar tudo de novo quando o carro parar."
            rodadas == 0 && ultima == null -> "O app ainda não perguntou ao motor. Ele tenta sozinho quando o carro para."
            rodadas == 0 -> "Primeira rodada: ${PerguntasMotor.fabricante.indexOf(ultima) + 1} de $total perguntas."
            respondidas == 0 -> "O motor não respondeu a nenhuma das $total perguntas. O app vai tentar mais uma vez."
            else -> "O motor respondeu a $respondidas de $total perguntas. ${if (rodadas == 1) "1 rodada guardada" else "$rodadas rodadas guardadas"}.\n" +
                "Envie as respostas depois de 2 ou 3 abastecimentos com misturas bem diferentes."
        }
        val descanso = rodadas > 0 && ultima == null // entre duas rodadas, a espera é normal
        return if (falhas > 0 && !descanso && esperaAteMs > agoraMs) "$onde\nO leitor falhou em uma das perguntas. O app espera 1 h para tentar de novo." else onde
    }

    /** Se algo deu errado, pergunta tudo de novo. O que o motor já respondeu continua valendo. */
    fun recomecado() = if (fim == null && falhas + silencios == 0 && puladas.isEmpty()) this else EstadoBusca(aceitas = aceitas)

    fun texto() = "ultima=${ultima ?: ""};rodadas=$rodadas;espera=$esperaAteMs;aceitas=${aceitas.joinToString(",")};puladas=${puladas.joinToString(",")};" +
        "falhas=$falhas;silencios=$silencios;fim=${fim?.name ?: ""}"

    companion object {
        /** Um texto estragado recomeça a busca, sem derrubar nada. */
        fun ler(s: String?): EstadoBusca {
            val m = s.orEmpty().trim().split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            fun lista(k: String) = m[k].orEmpty().split(',').filter { it in PerguntasMotor.todas }.toSet()
            fun numero(k: String) = m[k]?.toIntOrNull() ?: 0
            return EstadoBusca(
                m["ultima"]?.takeIf { it in PerguntasMotor.todas }, numero("rodadas"), m["espera"]?.toLongOrNull() ?: 0, lista("aceitas"), lista("puladas"),
                numero("falhas"), numero("silencios"), FimBusca.entries.firstOrNull { it.name == m["fim"] },
            )
        }
    }
}

/**
 * Procura no motor a resposta que traz a mistura aprendida por ele (RF-15, specs/mistura/spec.md). Só pergunta e guarda:
 * nada daqui entra no consumo. Uma instância vale por uma conexão com o leitor.
 *
 * O consumo vale mais que a busca. Por isso, a leitura normal depois de cada pergunta diz se ela fez mal ao leitor, e toda
 * falha deixa a busca mais perto de parar de vez.
 *
 * [guardar] recebe o estado novo e, quando houver, a linha a gravar: hora; rodada; pergunta; rpm; pressão; ar; resposta.
 */
class BuscaMistura(inicial: EstadoBusca, private val relogio: () -> Long, private val guardar: (EstadoBusca, String?) -> Unit) {
    private var estado = inicial
    /** A leitura normal que ainda não foi vista por [passo]. */
    private var nova: Leitura? = null
    private var boas = 0
    private var paradas = 0
    private var perdas = 0
    private var redeCerta = false
    /** O que foi perguntado ao leitor e ainda não teve uma leitura normal depois. */
    private var emCurso: String? = null
    private var perguntouMs: Long? = null
    /** Não pergunta mais nada até a próxima conexão. */
    private var chega = false

    /** Falso enquanto falta conferir se a última pergunta fez mal ao leitor. */
    val livre get() = emCurso == null

    /** Chegou uma leitura normal. */
    fun leitura(l: Leitura) { nova = l }

    /** A conexão acabou. Sem ser [porVontade] do app, e com tudo funcionando até pouco depois de uma pergunta, a culpa é dela. */
    fun desconectou(porVontade: Boolean) {
        val p = emCurso
        emCurso = null
        if (porVontade || nova != null) return
        if (p != null || recente()) falhou(FimBusca.TRAVOU, estado.sem(p))
    }

    /** Até a leitura anterior estava tudo bem, e a última pergunta foi há pouco: um leitor pode demorar a travar. */
    private fun recente() = boas > 0 && perguntouMs?.let { relogio() - it in 0..CULPA_MS } == true

    /** Chamada entre duas leituras normais. Faz no máximo uma pergunta e, com [podePerguntar] falso, só termina de conferir a última. */
    @Throws(IOException::class)
    fun passo(cliente: ClienteElm, podePerguntar: Boolean, contexto: () -> String) {
        val l = nova ?: return
        nova = null // cada leitura conta uma vez só
        // O mesmo de que a conta do consumo precisa.
        val boa = l.velocidadeKmH != null && l.rpm != null && (l.vazaoLh != null || l.mafGs != null || l.mapKpa != null && l.arC != null)
        val calado = l.velocidadeKmH == null && l.rpm == null && l.vazaoLh == null && l.mafGs == null && l.mapKpa == null
        conferirLeitor(boa, calado, cliente)
        boas = if (boa) boas + 1 else 0
        paradas = if (boa && l.velocidadeKmH == 0.0) paradas + 1 else 0
        if (!podePerguntar || estado.fim != null || chega || boas < BOAS || paradas < PARADAS || !cliente.carroParado) return
        // Uma espera maior que a possível vem de um relógio que foi acertado, e não vale.
        if (estado.esperaAteMs - relogio() in 1..FALHA_MS) return
        if (redeCerta) perguntar(l, cliente, contexto) else conferirRede(cliente)
    }

    private fun conferirLeitor(boa: Boolean, calado: Boolean, cliente: ClienteElm) {
        val p = emCurso
        if (calado && (p != null || recente())) {
            // O leitor pode ter ficado preso no endereço do motor, e reiniciar resolve. Com a ignição desligada, não muda nada.
            cliente.iniciar()
            emCurso = null // ele respondeu: se a conexão cair agora, é outra coisa
            val n = estado.silencios + 1
            mudar(estado.copy(silencios = n, suspeita = p ?: "", suspeitaMs = relogio(), fim = estado.fim ?: FimBusca.TRAVOU.takeIf { n >= SILENCIOS }))
        } else if (p != null) {
            emCurso = null
            if (!boa && ++perdas >= PERDAS) chega = true
            if (estado.silencios > 0) mudar(estado.copy(silencios = 0))
        } else if (boa && estado.suspeita != null) julgar(estado.suspeita!!, cliente)
    }

    /** As leituras voltaram depois de um silêncio. Se o motor não chegou a ser desligado, quem parou foi o leitor, por causa da pergunta. */
    private fun julgar(pergunta: String, cliente: ClienteElm) {
        val fazMs = relogio() - estado.suspeitaMs
        val ligadoHaMs = cliente.motorLigadoHaMs()
        val culpada = if (ligadoHaMs != null) ligadoHaMs >= fazMs else fazMs in 0..REINICIO_MS
        if (culpada) falhou(FimBusca.TRAVOU, estado.sem(pergunta)) else mudar(estado.copy(suspeita = null))
    }

    private fun falhou(motivo: FimBusca, novo: EstadoBusca = estado) {
        emCurso = null // uma falha conta uma vez só
        perguntouMs = null
        val n = novo.falhas + 1
        mudar(novo.copy(falhas = n, suspeita = null, esperaAteMs = relogio() + FALHA_MS, fim = novo.fim ?: motivo.takeIf { n >= FALHAS }))
    }

    /** Segue para a próxima pergunta, sem repetir esta. */
    private fun EstadoBusca.sem(p: String?) = if (p != null && p in PerguntasMotor.todas) copy(ultima = p, puladas = puladas + p) else this

    /** Estes endereços só valem em CAN de 11 bits: 6 (500 kbit/s) e 8 (250 kbit/s). */
    private fun conferirRede(cliente: ClienteElm) {
        emCurso = "ATDPN"
        when (cliente.rede()) {
            '6', '8' -> redeCerta = true
            null -> falhou(FimBusca.RECUSADA)
            else -> mudar(estado.copy(fim = FimBusca.OUTRA_REDE))
        }
    }

    private fun perguntar(l: Leitura, cliente: ClienteElm, contexto: () -> String) {
        val p = proxima() ?: return fecharRodada()
        if (estado.ultima == null) guardar(estado, linha(l, "contexto", contexto()))
        emCurso = p // se a conexão cair aqui dentro, [desconectou] sabe onde foi
        val r = cliente.perguntarAoMotor(p, LIMITE_MS)
        perguntouMs = relogio()
        when (r) {
            is RespostaMotor.Texto -> mudar(estado.copy(ultima = p, aceitas = if (RespostaElm.aceitou(p, r.bruto)) estado.aceitas + p else estado.aceitas), linha(l, p, r.bruto))
            RespostaMotor.Demorou -> { chega = true; mudar(estado.sem(p), linha(l, p, "demorou")) }
            RespostaMotor.Andando -> emCurso = null
            RespostaMotor.LeitorRecusou -> falhou(FimBusca.RECUSADA)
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
        /** Depois de uma falha, só em outra viagem. É a maior espera possível. */
        const val FALHA_MS = 60 * 60_000L
        const val RODADAS_CHEIAS = 2
        /** Leituras incompletas logo depois de uma pergunta que encerram a busca nesta conexão. */
        const val PERDAS = 3
        /** Falhas que encerram a busca neste carro. */
        const val FALHAS = 2
        /** Silêncios sem nenhuma pergunta boa no meio que encerram a busca neste carro. Um por viagem é a ignição sendo desligada. */
        const val SILENCIOS = 3
        const val CULPA_MS = 30_000L
        /** Se o carro não disser há quanto tempo o motor está ligado, quem volta tão rápido é o leitor reiniciado, e não a ignição. */
        const val REINICIO_MS = 15_000L
    }
}
