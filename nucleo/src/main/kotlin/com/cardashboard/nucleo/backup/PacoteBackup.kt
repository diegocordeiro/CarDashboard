package com.cardashboard.nucleo.backup

import java.io.EOFException
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** O arquivo não serve para restaurar. A mensagem aparece para o motorista. */
class BackupInvalido(mensagem: String, causa: Throwable? = null) : IOException(mensagem, causa)

/** O que identifica um backup antes de restaurar. */
data class ResumoBackup(
    val criadoMs: Long,
    val versaoBanco: Int,
    val versaoApp: String,
    val aparelho: String,
    val carro: String,
    val hodometroKm: Double?,
    val comNotas: Boolean,
)

/** Um backup aberto e conferido em uma pasta temporária. */
class BackupAberto(val resumo: ResumoBackup, val ajustes: Map<String, String>, val banco: File, val notas: List<File>)

/** Formato do arquivo de backup (RF-30). Não depende do Android, para ser testado por inteiro. */
object PacoteBackup {
    const val FORMATO = 1
    private const val RESUMO = "resumo.txt"
    private const val AJUSTES = "ajustes.txt"
    private const val BANCO = "consumo.db"
    private const val NOTAS = "notas/"
    private const val FIM = "fim.txt"
    private const val APP = "CarDashboard"
    private val NOTA = Regex("[A-Za-z0-9-]{1,64}\\.(jpg|pdf)")
    /** Protege o celular de um zip feito para encher a memória. */
    private const val MAXIMO = 2_000_000_000L

    fun notaValida(nome: String) = NOTA.matches(nome)

    fun escrever(saida: OutputStream, r: ResumoBackup, ajustes: Map<String, String>, banco: File, notas: List<File>) {
        val z = ZipOutputStream(saida.buffered())
        var arquivos = 0
        fun texto(nome: String, linhas: Map<String, String>) {
            z.putNextEntry(ZipEntry(nome)); z.write(linhas.entries.joinToString("\n") { "${it.key}=${escapar(it.value)}" }.toByteArray()); z.closeEntry(); arquivos++
        }
        fun arquivo(nome: String, f: File) { z.putNextEntry(ZipEntry(nome)); f.inputStream().use { it.copyTo(z) }; z.closeEntry(); arquivos++ }
        texto(RESUMO, buildMap {
            put("app", APP); put("formato", "$FORMATO"); put("criado", "${r.criadoMs}"); put("banco", "${r.versaoBanco}"); put("versao", r.versaoApp)
            put("aparelho", r.aparelho); put("carro", r.carro); r.hodometroKm?.let { put("hodometro", "$it") }; put("notas", "${r.comNotas}")
        })
        texto(AJUSTES, ajustes)
        arquivo(BANCO, banco)
        notas.filter { notaValida(it.name) }.forEach { arquivo(NOTAS + it.name, it) }
        texto(FIM, mapOf("arquivos" to "$arquivos"))
        z.finish(); z.flush()
    }

    /** De quem é um arquivo que já existe, ou nulo se não for um backup. Serve para não gravar por cima de outro sem perguntar. */
    fun espiar(entrada: InputStream): ResumoBackup? = try {
        ZipInputStream(entrada.buffered()).let { z -> if (z.nextEntry?.name == RESUMO) linhas(z).takeIf { it["app"] == APP && it["criado"]?.toLongOrNull() != null }?.let(::resumo) else null }
    } catch (_: ZipException) { null } catch (_: EOFException) { null }

    private fun resumo(r: Map<String, String>) = ResumoBackup(
        r.getValue("criado").toLong(), r["banco"]?.toIntOrNull() ?: 0, r["versao"].orEmpty(), r["aparelho"].orEmpty(), r["carro"].orEmpty(),
        r["hodometro"]?.toDoubleOrNull(), r["notas"] == "true",
    )

    /** Extrai para [pasta], que deve estar vazia, e confere tudo. Só devolve um backup completo e que esta versão do app entende. */
    fun abrir(entrada: InputStream, pasta: File, versaoBanco: Int): BackupAberto {
        var resumo: Map<String, String>? = null
        var ajustes: Map<String, String>? = null
        var banco: File? = null
        val notas = mutableListOf<File>()
        var fim: Map<String, String>? = null
        var arquivos = 0
        var total = 0L
        try {
            ZipInputStream(entrada.buffered()).use { z ->
                fun copiar(f: File) = f.outputStream().use { o ->
                    val b = ByteArray(64 * 1024)
                    while (true) {
                        val n = z.read(b); if (n < 0) break
                        total += n; if (total > MAXIMO) throw BackupInvalido("O arquivo é grande demais para ser um backup do CarDashboard.")
                        o.write(b, 0, n)
                    }
                    o.fd.sync() // vai substituir os dados atuais: precisa estar mesmo no disco se a bateria acabar logo depois
                }
                while (true) {
                    val e = z.nextEntry ?: break
                    val nome = e.name
                    // O resumo vem primeiro: sem ele, nem adianta extrair o resto.
                    if (resumo == null && nome != RESUMO) throw BackupInvalido(OUTRO)
                    when {
                        nome == RESUMO -> resumo = linhas(z).also { conferir(it, versaoBanco) }
                        nome == AJUSTES -> ajustes = linhas(z)
                        nome == FIM -> { fim = linhas(z); arquivos-- }
                        nome == BANCO -> banco = File(pasta, BANCO).also { copiar(it) }
                        // Só nomes simples, para nada ser gravado fora da pasta.
                        nome.startsWith(NOTAS) && notaValida(nome.removePrefix(NOTAS)) -> {
                            val dir = File(pasta, "notas").apply { mkdirs() }
                            notas += File(dir, nome.removePrefix(NOTAS)).also { copiar(it) }
                        }
                        else -> throw BackupInvalido("O arquivo tem conteúdo que não é do CarDashboard.")
                    }
                    arquivos++
                }
            }
        } catch (e: ZipException) { throw BackupInvalido(if (resumo == null) OUTRO else ESTRAGADO, e) }
        catch (e: EOFException) { throw BackupInvalido(ESTRAGADO, e) }
        val r = resumo ?: throw BackupInvalido(OUTRO)
        if (fim?.get("arquivos")?.toIntOrNull() != arquivos) throw BackupInvalido(ESTRAGADO)
        return BackupAberto(resumo(r), ajustes ?: throw BackupInvalido(ESTRAGADO), banco ?: throw BackupInvalido(ESTRAGADO), notas)
    }

    private fun conferir(r: Map<String, String>, versaoBanco: Int) {
        if (r["app"] != APP || r["criado"]?.toLongOrNull() == null) throw BackupInvalido(OUTRO)
        val formato = r["formato"]?.toIntOrNull(); val banco = r["banco"]?.toIntOrNull()
        if (formato == null || banco == null) throw BackupInvalido(OUTRO)
        if (formato > FORMATO || banco > versaoBanco) throw BackupInvalido("Este backup é de uma versão mais nova do CarDashboard. Atualize o app e tente de novo.")
    }

    /** Lê a entrada atual sem fechar o zip. */
    private fun linhas(z: ZipInputStream): Map<String, String> {
        val semFechar = object : FilterInputStream(z) { override fun close() = Unit }
        val b = semFechar.readNBytes(100_000)
        return String(b).lines().filter { '=' in it }.associate { it.substringBefore('=') to restaurar(it.substringAfter('=')) }
    }

    private fun escapar(s: String) = s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r")
    private fun restaurar(s: String) = Regex("\\\\(.)").replace(s) { when (it.groupValues[1]) { "n" -> "\n"; "r" -> "\r"; else -> it.groupValues[1] } }

    private const val OUTRO = "Este arquivo não é um backup do CarDashboard."
    private const val ESTRAGADO = "O arquivo está incompleto ou estragado. Espere o Drive terminar de enviar ou escolha outro backup."
}

enum class Frequencia(val nome: String, val dias: Int?) {
    DIARIO("Diário", 1), SEMANAL("Semanal", 7), MENSAL("Mensal", 30), MANUAL("Só quando eu tocar", null);

    /** Com uma folga de 2 h, para o backup de todo dia não ir atrasando um pouco a cada dia. */
    fun naHora(ultimoMs: Long?, agoraMs: Long): Boolean =
        dias != null && (ultimoMs == null || agoraMs < ultimoMs || agoraMs - ultimoMs >= dias * DIA - 2 * HORA)

    /** O automático está falhando há tempo demais: 7 dias, ou dois períodos se forem maiores. [referenciaMs] é o último que deu certo ou o dia em que foi ligado. */
    fun parado(referenciaMs: Long, agoraMs: Long): Boolean = dias != null && agoraMs - referenciaMs >= maxOf(7, 2 * dias) * DIA

    private companion object { const val HORA = 3_600_000L; const val DIA = 24 * HORA }
}
