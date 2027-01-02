package com.cardashboard.app.servico

import com.cardashboard.nucleo.obd.EstadoBusca
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** Os arquivos da busca da mistura de um carro: onde ela está e o que o motor respondeu. */
class ArquivoBusca(private val pasta: File, carro: Long, private val limite: Int = 2_000_000) {
    private val situacao = File(pasta, "$carro.txt")
    private val csv = File(pasta, "$carro.csv")
    private var conferido = false

    val temRespostas get() = csv.length() > 0

    fun ler(): EstadoBusca = EstadoBusca.ler(try { situacao.takeIf { it.isFile }?.readText() } catch (_: IOException) { null })
    fun respostas(): String = try { csv.readText() } catch (_: IOException) { "" }

    fun guardar(e: EstadoBusca) = trocar(situacao, e.texto())

    fun anotar(linha: String) {
        pasta.mkdirs()
        if (csv.length() > limite) trocar(csv, csv.readText().takeLast(limite / 2).substringAfter('\n'))
        // O app pode ter sido fechado no meio da última linha.
        val cortada = !conferido && temRespostas && RandomAccessFile(csv, "r").use { it.seek(it.length() - 1); it.read() != '\n'.code }
        conferido = true
        csv.appendText(if (cortada) "\n$linha\n" else "$linha\n")
    }

    fun apagar() { situacao.delete(); csv.delete() }

    /** Grava ao lado e troca de uma vez: se o app fechar no meio, o arquivo de antes continua inteiro. */
    private fun trocar(f: File, texto: String) {
        pasta.mkdirs()
        val novo = File("$f.novo")
        novo.writeText(texto)
        if (!novo.renameTo(f)) throw IOException("Não consegui trocar ${f.name}")
    }
}
