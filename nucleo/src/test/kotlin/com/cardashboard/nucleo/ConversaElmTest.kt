package com.cardashboard.nucleo

import com.cardashboard.nucleo.obd.ConversaElm
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Um ELM327 ligado por um cabo de mentira, com relógio virtual: cada byte tem a hora de chegar. */
private class Cabo(val responde: (String) -> Pair<Long, String>?, val interrompe: Boolean = true) {
    var t = 0L
    val recebidos = mutableListOf<String>()
    private val chegando = ArrayDeque<Pair<Long, Int>>()
    private val linha = StringBuilder()
    private var livreEm = 0L
    var desligado = false

    private fun mandar(em: Long, s: String) { s.forEach { chegando += em to it.code } }
    val entrada = object : InputStream() {
        override fun available() = if (desligado) 1 else chegando.count { it.first <= t }
        override fun read() = if (desligado) -1 else chegando.removeFirst().second
    }
    val saida = object : OutputStream() {
        override fun write(b: Int) {
            if (t < livreEm && interrompe) { // ocupado: qualquer caractere interrompe e se perde
                chegando.removeAll { it.first > t }; livreEm = t + 20; mandar(livreEm, "STOPPED\r\r>"); return
            }
            if (b != '\r'.code) { linha.append(b.toChar()); return }
            val c = linha.toString().replace(" ", ""); linha.clear(); recebidos += c
            val (ms, r) = responde(c) ?: (Long.MAX_VALUE / 4 to "")
            if (r.startsWith(PROCURA)) mandar(t + 100, PROCURA)
            livreEm = t + ms; mandar(livreEm, r.removePrefix(PROCURA))
        }
    }
    val conversa = ConversaElm(entrada, saida, { t }, { t += it })

    private companion object { const val PROCURA = "SEARCHING..." }
}

class ConversaElmTest {
    private val normal = { c: String -> if (c == "010D") 120L to "410D00\r\r>" else 300L to "$c ok\r\r>" }
    private fun falha(f: () -> Unit) = assertThrows(IOException::class.java) { f() }.message!!

    @Test fun `RF02 espera a resposta normal por 5 s e a primeira consulta por 15`() {
        for ((comando, ms, chega) in listOf(Triple("010C", 4_900L, true), Triple("010C", 5_100L, false), Triple("0100", 14_900L, true), Triple("0100", 15_100L, false))) {
            val c = Cabo({ ms to "41\r\r>" }, interrompe = false)
            if (chega) assertEquals("41\r\r", c.conversa.perguntar(comando)) else assertEquals("O leitor não respondeu a $comando", falha { c.conversa.perguntar(comando) })
        }
    }

    @Test fun `RF01 espera mais quando o leitor avisa que procura a rede do carro`() {
        for ((ms, chega) in listOf(9_000L to true, 14_900L to true, 15_100L to false)) {
            val c = Cabo({ ms to "SEARCHING...410D00\r\r>" }, interrompe = false)
            if (chega) assertEquals("SEARCHING...410D00\r\r", c.conversa.perguntar("010D")) else falha { c.conversa.perguntar("010D") }
            // Uma pergunta com prazo não espera mais por isso.
            val d = Cabo({ ms to "SEARCHING...410D00\r\r>" }); assertNull(d.conversa.perguntar("2101", 1_500)); assertTrue("${d.t}", d.t < 1_600)
        }
    }

    @Test fun `RF15 BM03 uma pergunta com prazo e interrompida e a leitura seguinte vem certa`() {
        for (demora in listOf(1_490L, 1_498L, 1_502L, 1_510L, 4_000L, 60_000L)) {
            val c = Cabo({ if (it == "2102") demora to "610255\r\r>" else normal(it) })
            val r = c.conversa.perguntar("2102", 1_500)
            assertEquals("$demora ms", if (demora < 1_500) "610255\r\r" else null, r); assertTrue("$demora ms: ${c.t}", c.t < 1_600)
            repeat(3) { assertEquals("$demora ms", "410D00\r\r", c.conversa.perguntar("010D")) }
            assertEquals(listOf("2102", "010D", "010D", "010D"), c.recebidos)
        }
    }

    @Test fun `RF15 BM03 leitor que nao se deixa interromper cai em menos de 3 s`() {
        val c = Cabo({ null }, interrompe = false)
        assertEquals("O leitor travou em 2104", falha { c.conversa.perguntar("2104", 1_500) }); assertTrue("${c.t}", c.t in 2_500..2_600)
    }

    @Test fun `RF15 com o celular congelado a resposta que ja chegou nao se perde`() {
        // O Android para o app logo depois do envio e só volta 4 s depois, com a resposta esperando.
        for (limite in listOf(1_500L, null)) {
            val c = Cabo(normal); var congelou = false
            val e = ConversaElm(c.entrada, c.saida, { c.t }, { c.t += if (congelou) it else { congelou = true; 6_000 } })
            assertEquals("2101 ok\r\r", if (limite == null) e.perguntar("2101") else e.perguntar("2101", limite))
        }
    }

    @Test fun `RF02 texto sem fim ou conexao encerrada nao prendem a leitura`() {
        val c = Cabo(normal)
        val semFim = ConversaElm(object : InputStream() { override fun available() = 1; override fun read(): Int { c.t += 1; return 'A'.code } }, c.saida, { c.t }, { c.t += it })
        assertEquals("O leitor não respondeu a 010D", falha { semFim.perguntar("010D") }); assertTrue("${c.t}", c.t in 13_000..13_100)
        val d = Cabo(normal).apply { desligado = true }
        val fim = ConversaElm(object : InputStream() { var n = 0; override fun available() = if (n++ == 0) 0 else 1; override fun read() = -1 }, d.saida, { d.t }, { d.t += it })
        assertEquals("O leitor encerrou a conexão", falha { fim.perguntar("010D") })
    }

    @Test fun `RF02 sobra da resposta anterior nao entra na seguinte`() {
        val c = Cabo(normal); val sobra = Cabo({ if (it == "010D") 120L to "410D00\r\r>410C0000\r\r>" else 120L to "$it ok\r\r>" })
        assertEquals("410D00\r\r", sobra.conversa.perguntar("010D")); sobra.t += 50; assertEquals("010B ok\r\r", sobra.conversa.perguntar("010B"))
        assertEquals("410D00\r\r", c.conversa.perguntar("010D"))
    }
}
