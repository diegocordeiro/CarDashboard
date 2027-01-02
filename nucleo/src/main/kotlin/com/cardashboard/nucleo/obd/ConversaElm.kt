package com.cardashboard.nucleo.obd

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** A conversa em texto com o ELM327, por qualquer conexão que leve bytes. [agora] é um relógio que nunca volta, em milissegundos. */
class ConversaElm(
    private val entrada: InputStream, private val saida: OutputStream,
    private val agora: () -> Long, private val dormir: (Long) -> Unit = { Thread.sleep(it) },
) : Canal {
    override fun perguntar(comando: String): String {
        escrever(comando)
        // Ao procurar o protocolo do carro, na primeira consulta ou depois de uma pausa, o leitor demora mais.
        return lerAtePronto(if (comando == "0100") LENTO_MS else NORMAL_MS, LENTO_MS) ?: throw IOException("O leitor não respondeu a $comando")
    }

    override fun perguntar(comando: String, limiteMs: Long): String? {
        escrever(comando)
        lerAtePronto(limiteMs, limiteMs)?.let { return it }
        // Qualquer caractere interrompe o que o leitor estiver fazendo, e ele ignora o espaço se já estiver livre.
        saida.write(' '.code); saida.flush()
        lerAtePronto(INTERROMPER_MS, INTERROMPER_MS) ?: throw IOException("O leitor travou em $comando")
        return null
    }

    private fun escrever(comando: String) {
        var n = 0
        while (entrada.available() > 0 && n++ < SEM_FIM) ler() // descarta sobra da resposta anterior
        saida.write("$comando\r".toByteArray(Charsets.US_ASCII)); saida.flush()
    }

    /** O texto até o leitor ficar pronto, ou nulo se o prazo acabar antes. [procurandoMs] vale se ele avisar que procura a rede do carro. */
    private fun lerAtePronto(limiteMs: Long, procurandoMs: Long): String? {
        val inicio = agora()
        var limite = inicio + limiteMs
        val sb = StringBuilder()
        var atrasados = 0
        while (true) {
            val acabou = agora() >= limite
            // Se o celular congelar, a resposta pode já ter chegado: depois do prazo, ainda lê o que há.
            if (entrada.available() == 0 || acabou && atrasados++ >= SEM_FIM) { if (acabou) return null; dormir(4); continue }
            val b = ler()
            if (b == '>'.code) return sb.toString()
            sb.append(b.toChar())
            if (sb.length == PROCURANDO.length && sb.startsWith(PROCURANDO)) limite = inicio + procurandoMs
        }
    }

    private fun ler() = entrada.read().also { if (it < 0) throw IOException("O leitor encerrou a conexão") }

    private companion object {
        const val NORMAL_MS = 5_000L
        const val LENTO_MS = 15_000L
        const val INTERROMPER_MS = 1_000L
        /** Nenhuma resposta tem tantos caracteres: um leitor que não para de mandar texto não pode prender a leitura. */
        const val SEM_FIM = 4_000
        const val PROCURANDO = "SEARCHING"
    }
}
