package com.cardashboard.nucleo

import com.cardashboard.nucleo.backup.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val pastas = mutableListOf<File>()
    private fun pasta() = File.createTempFile("backup", "").let { it.delete(); it.mkdirs(); pastas += it; it }
    @After fun limpar() { pastas.forEach { it.deleteRecursively() } }

    private val resumo = ResumoBackup(1_798_744_030_000, 4, "0.1.60", "SM-F966B", "ix35 = \"minha\"\nlinha 2 \\ fim", 68_960.0, true)
    private val ajustes = mapOf("etanolComum" to "32", "leitor" to "00:11:22:33:44:55", "vazio" to "")
    private fun arquivo(nome: String, tamanho: Int) = File(pasta(), nome).apply { writeBytes(Random(tamanho).nextBytes(tamanho)) }
    private fun gerar(r: ResumoBackup = resumo, notas: List<File> = listOf(arquivo("a1-b2.jpg", 90_000), arquivo("c3.pdf", 10))): ByteArray =
        ByteArrayOutputStream().also { PacoteBackup.escrever(it, r, ajustes, arquivo("consumo.db", 200_000), notas) }.toByteArray()
    private fun abrir(b: ByteArray, versao: Int = 4) = PacoteBackup.abrir(ByteArrayInputStream(b), pasta(), versao)
    private fun erro(b: ByteArray, versao: Int = 4): String = try { abrir(b, versao); fail("devia recusar"); "" } catch (e: BackupInvalido) { e.message!! }

    @Test fun `RF30 ida e volta devolve os mesmos dados`() {
        val a = abrir(gerar())
        assertEquals(resumo, a.resumo); assertEquals(ajustes, a.ajustes)
        assertArrayEquals(Random(200_000).nextBytes(200_000), a.banco.readBytes())
        assertEquals(listOf("a1-b2.jpg", "c3.pdf"), a.notas.map { it.name })
        assertArrayEquals(Random(90_000).nextBytes(90_000), a.notas[0].readBytes())
    }

    @Test fun `RF30 sem hodometro e sem notas tambem serve`() {
        val r = resumo.copy(hodometroKm = null, comNotas = false)
        val a = abrir(gerar(r, emptyList()))
        assertEquals(r, a.resumo); assertTrue(a.notas.isEmpty())
    }

    @Test fun `RF30 arquivo cortado em qualquer ponto e recusado`() {
        val b = gerar()
        // Os últimos bytes são o índice do zip, que a leitura em sequência não usa. Antes dele, nada pode faltar.
        val indice = (0..b.size - 4).first { b[it] == 'P'.code.toByte() && b[it + 1] == 'K'.code.toByte() && b[it + 2] == 1.toByte() && b[it + 3] == 2.toByte() }
        for (n in listOf(0, 1, 10, 200, 5_000, 150_000, 260_000, indice - 60, indice - 1)) erro(b.copyOf(n))
        assertEquals(resumo, abrir(b.copyOf(indice)).resumo)
    }

    @Test fun `RF30 um byte trocado e percebido`() {
        val b = gerar()
        for (p in listOf(1_000, 100_000, 250_000)) erro(b.copyOf().also { it[p] = (it[p] + 1).toByte() })
    }

    @Test fun `RF30 recusa versao mais nova e aceita a antiga`() {
        assertTrue(erro(gerar(), versao = 3).contains("versão mais nova"))
        assertEquals(2, abrir(gerar(resumo.copy(versaoBanco = 2))).resumo.versaoBanco)
    }

    @Test fun `RF30 recusa zip de outro app e arquivo que nao e zip`() {
        val outro = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("foto.jpg")); z.write(1); z.closeEntry() } }.toByteArray()
        for (b in listOf(outro, "isto não é um zip".toByteArray(), ByteArray(0))) assertTrue(erro(b).contains("não é um backup"))
    }

    @Test fun `RF30 reconhece um backup que ja existe no lugar escolhido`() {
        fun espiar(b: ByteArray) = PacoteBackup.espiar(ByteArrayInputStream(b))
        assertEquals(resumo, espiar(gerar()))
        // Basta o começo: não é preciso baixar tudo para perguntar.
        assertEquals(resumo, espiar(gerar().copyOf(2_000)))
        // Um de versão mais nova também não pode ser apagado sem perguntar.
        assertEquals(9, espiar(gerar(resumo.copy(versaoBanco = 9)))!!.versaoBanco)
        val outro = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("resumo.txt")); z.write("app=Outro\ncriado=1".toByteArray()); z.closeEntry() } }.toByteArray()
        for (b in listOf(ByteArray(0), "isto não é um zip".toByteArray(), outro, gerar().copyOf(40))) assertNull(espiar(b))
    }

    @Test fun `RF30 sobras de um arquivo maior no fim nao atrapalham`() {
        // Alguns apps de nuvem gravam por cima sem apagar o que havia depois.
        val novo = gerar(notas = emptyList()); val antigo = gerar()
        val a = abrir(novo + antigo.copyOfRange(novo.size, antigo.size))
        assertEquals(resumo, a.resumo); assertTrue(a.notas.isEmpty())
    }

    @Test fun `RF30 nada e gravado fora da pasta`() {
        for (nome in listOf("notas/../../fora.jpg", "../fora.db", "/tmp/fora.jpg", "notas/a/b.jpg", "notas/x.exe")) {
            val inteiro = gerar()
            val b = ByteArrayOutputStream().also { o ->
                ZipOutputStream(o).use { z ->
                    java.util.zip.ZipInputStream(ByteArrayInputStream(inteiro)).use { i ->
                        while (true) { val e = i.nextEntry ?: break; if (e.name == "fim.txt") { z.putNextEntry(ZipEntry(nome)); z.write(1); z.closeEntry() }; z.putNextEntry(ZipEntry(e.name)); i.copyTo(z); z.closeEntry() }
                    }
                }
            }.toByteArray()
            val dir = File(pasta(), "dentro").apply { mkdirs() }
            try { PacoteBackup.abrir(ByteArrayInputStream(b), dir, 4); fail(nome) } catch (_: BackupInvalido) { }
            assertEquals(nome, listOf("dentro"), dir.parentFile.list()!!.toList())
        }
    }

    @Test fun `RF30 automatico so na hora certa`() {
        val h = 3_600_000L; val t = 1_798_744_030_000
        assertTrue(Frequencia.DIARIO.naHora(null, t))
        assertFalse(Frequencia.DIARIO.naHora(t, t + 21 * h)); assertTrue(Frequencia.DIARIO.naHora(t, t + 22 * h))
        assertFalse(Frequencia.SEMANAL.naHora(t, t + 6 * 24 * h)); assertTrue(Frequencia.SEMANAL.naHora(t, t + 7 * 24 * h))
        assertFalse(Frequencia.MENSAL.naHora(t, t + 29 * 24 * h)); assertTrue(Frequencia.MENSAL.naHora(t, t + 30 * 24 * h))
        assertFalse(Frequencia.MANUAL.naHora(null, t)); assertFalse(Frequencia.MANUAL.naHora(t, t + 9_999 * h))
        assertTrue("relógio que voltou não trava o backup", Frequencia.DIARIO.naHora(t, t - 400 * 24 * h))
    }

    @Test fun `RF30 avisa quando o automatico para de funcionar`() {
        val d = 24 * 3_600_000L
        assertFalse(Frequencia.DIARIO.parado(0, 6 * d)); assertTrue(Frequencia.DIARIO.parado(0, 7 * d))
        assertFalse(Frequencia.SEMANAL.parado(0, 13 * d)); assertTrue(Frequencia.SEMANAL.parado(0, 14 * d))
        assertFalse(Frequencia.MANUAL.parado(0, 999 * d))
    }
}
