package com.cardashboard.app.dados

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.cardashboard.nucleo.backup.PacoteBackup
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Fotos e PDFs das notas fiscais, guardados em arquivos do app (RF-24). */
object Notas {
    /** Basta para ler uma nota inteira fotografada, com cerca de 1 MB. */
    private const val LADO = 2_400
    private const val MAXIMO_PDF = 20_000_000L
    const val FOTO = "nota.jpg"

    fun pasta(ctx: Context): File = File(ctx.filesDir, "notas").apply { mkdirs() }
    fun arquivo(ctx: Context, nome: String): File? = File(pasta(ctx), nome).takeIf { PacoteBackup.notaValida(nome) && it.isFile }

    /** Onde a câmera deixa a foto antes de ela ser reduzida. */
    fun fotoTemporaria(ctx: Context): File = File(File(ctx.cacheDir, "foto").apply { mkdirs() }, FOTO)

    fun uri(ctx: Context, tipo: String, nome: String): Uri = Uri.Builder().scheme("content").authority("${ctx.packageName}.arquivos").appendPath(tipo).appendPath(nome).build()

    /** Copia uma foto ou um PDF escolhido pelo motorista e devolve o nome do arquivo. */
    fun guardar(ctx: Context, origem: Uri): String {
        val r = ctx.contentResolver
        return if (r.getType(origem) == "application/pdf") novo(ctx, "pdf") { f ->
            (r.openInputStream(origem) ?: throw FileNotFoundException("Não consegui abrir o arquivo.")).use { i ->
                f.outputStream().use { o ->
                    val b = ByteArray(64 * 1024); var total = 0L
                    while (true) { val n = i.read(b); if (n < 0) break; total += n; if (total > MAXIMO_PDF) throw IOException("O PDF tem mais de 20 MB."); o.write(b, 0, n) }
                }
            }
        } else reduzir(ctx, ImageDecoder.createSource(r, origem))
    }

    fun guardarFoto(ctx: Context): String = fotoTemporaria(ctx).let { f -> reduzir(ctx, ImageDecoder.createSource(f)).also { f.delete() } }

    private fun reduzir(ctx: Context, fonte: ImageDecoder.Source): String {
        val foto = try {
            ImageDecoder.decodeBitmap(fonte) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val maior = max(info.size.width, info.size.height)
                if (maior > LADO) d.setTargetSize((info.size.width.toDouble() * LADO / maior).roundToInt().coerceAtLeast(1), (info.size.height.toDouble() * LADO / maior).roundToInt().coerceAtLeast(1))
            }
        } catch (e: ImageDecoder.DecodeException) { throw IOException("Este arquivo não é uma foto nem um PDF.", e) }
        return novo(ctx, "jpg") { f -> f.outputStream().use { if (!foto.compress(Bitmap.CompressFormat.JPEG, 82, it)) throw IOException("Não consegui guardar a foto.") } }
    }

    private fun novo(ctx: Context, tipo: String, gravar: (File) -> Unit): String {
        val f = File(pasta(ctx), "${UUID.randomUUID()}.$tipo")
        try { gravar(f) } catch (e: Exception) { f.delete(); throw e }
        return f.name
    }

    /** Apaga as que nenhuma peça usa. As de menos de um dia ficam, porque podem ser de um serviço sendo preenchido. */
    fun limpar(ctx: Context, usadas: Set<String>) {
        val ontem = System.currentTimeMillis() - 24 * 3_600_000L
        pasta(ctx).listFiles()?.filter { it.name !in usadas && it.lastModified() < ontem }?.forEach { it.delete() }
    }
}

/** Recebe a foto da câmera e mostra as notas em outros apps. Fechado: só abre o que o app autorizar em cada pedido. */
class ArquivosProvider : ContentProvider() {
    override fun onCreate() = true

    private fun arquivo(uri: Uri): File {
        val ctx = context ?: throw FileNotFoundException()
        val p = uri.pathSegments
        return when {
            p.size == 2 && p[0] == "notas" -> Notas.arquivo(ctx, p[1])
            p.size == 2 && p[0] == "foto" && p[1] == Notas.FOTO -> Notas.fotoTemporaria(ctx)
            else -> null
        } ?: throw FileNotFoundException("$uri")
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(arquivo(uri), if (uri.pathSegments[0] == "foto") ParcelFileDescriptor.parseMode(mode) else ParcelFileDescriptor.MODE_READ_ONLY)

    override fun getType(uri: Uri): String = if (uri.lastPathSegment?.endsWith(".pdf") == true) "application/pdf" else "image/jpeg"

    override fun query(uri: Uri, projecao: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
        val f = arquivo(uri)
        val colunas = (projecao ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        return MatrixCursor(colunas.toTypedArray(), 1).apply { addRow(colunas.map { if (it == OpenableColumns.SIZE) f.length() else "Nota fiscal.${f.extension}" }) }
    }

    override fun insert(uri: Uri, v: ContentValues?): Uri = throw UnsupportedOperationException()
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = throw UnsupportedOperationException()
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = throw UnsupportedOperationException()
}
