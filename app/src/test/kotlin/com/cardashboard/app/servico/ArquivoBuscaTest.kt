package com.cardashboard.app.servico

import com.cardashboard.nucleo.obd.EstadoBusca
import com.cardashboard.nucleo.obd.FimBusca
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class ArquivoBuscaTest {
    private val raiz = Files.createTempDirectory("mistura").toFile()
    private val pasta = File(raiz, "mistura")
    private fun arquivo(carro: Long = 1, limite: Int = 2_000_000) = ArquivoBusca(pasta, carro, limite)

    @After fun limpar() { raiz.deleteRecursively() }

    @Test fun `RF15 BM05 a situacao e as respostas continuam depois de fechar o app, cada carro com as suas`() {
        assertEquals(EstadoBusca(), arquivo().ler()); assertFalse(arquivo().temRespostas); assertEquals("", arquivo().respostas())
        val e = EstadoBusca("2104", 1, 9, setOf("2101"), setOf("2103"), 1, 2, FimBusca.TRAVOU)
        arquivo().apply { guardar(EstadoBusca("2101")); guardar(e); anotar("1;a"); anotar("2;b") }
        assertEquals(e, arquivo().ler()); assertEquals("1;a\n2;b\n", arquivo().respostas()); assertTrue(arquivo().temRespostas)
        assertEquals(EstadoBusca(), arquivo(2).ler()); assertFalse(arquivo(2).temRespostas)
        arquivo().apagar(); assertEquals(EstadoBusca(), arquivo().ler()); assertFalse(arquivo().temRespostas)
    }

    @Test fun `RF15 uma linha cortada ao fechar o app nao estraga a seguinte`() {
        arquivo().anotar("1;a"); File(pasta, "1.csv").appendText("2;met")
        arquivo().apply { anotar("3;c"); anotar("4;d") }
        assertEquals("1;a\n2;met\n3;c\n4;d\n", arquivo().respostas())
    }

    @Test fun `RF15 o arquivo de respostas tem limite e perde as linhas mais antigas inteiras`() {
        val a = arquivo(limite = 1_000); for (i in 1..500) { a.anotar("$i;resposta"); assertTrue(File(pasta, "1.csv").length() <= 1_020) }
        val linhas = a.respostas().trim().lines(); val n = linhas.map { it.substringBefore(';').toInt() }
        assertTrue(linhas.all { it.endsWith(";resposta") }); assertEquals((n.first()..500).toList(), n); assertTrue(n.size > 30)
    }

    @Test fun `RF15 se a gravacao falhar o arquivo de antes continua inteiro`() {
        val a = arquivo(); val e = EstadoBusca("2101", aceitas = setOf("2101")); a.guardar(e)
        File(pasta, "1.txt.novo").apply { mkdir(); File(this, "x").writeText("") } // não dá para gravar ao lado
        assertThrows(IOException::class.java) { a.guardar(EstadoBusca("2102")) }; assertEquals(e, arquivo().ler())
        File(pasta, "2.txt").mkdirs(); assertEquals(EstadoBusca(), arquivo(2).ler())
    }
}
