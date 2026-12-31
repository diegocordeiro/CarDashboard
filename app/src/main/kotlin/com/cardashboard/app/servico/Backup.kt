package com.cardashboard.app.servico

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.cardashboard.app.Central
import com.cardashboard.app.Oficina
import com.cardashboard.app.carro.ConsumoWidget
import com.cardashboard.app.dados.Config
import com.cardashboard.app.dados.Esquema
import com.cardashboard.app.dados.Notas
import com.cardashboard.nucleo.backup.BackupAberto
import com.cardashboard.nucleo.backup.BackupInvalido
import com.cardashboard.nucleo.backup.PacoteBackup
import com.cardashboard.nucleo.backup.ResumoBackup
import com.cardashboard.nucleo.manutencao.Textos
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import org.json.JSONObject

/**
 * Backup no arquivo que o motorista escolheu no Google Drive, e restauração (RF-30).
 * Quem envia para a nuvem é o app do Drive: este aqui não tem permissão de internet.
 * O que lê ou grava arquivos roda na fila da [Rotina], para um backup e uma restauração nunca se cruzarem.
 */
object Backup {
    const val NOME = "CarDashboard-backup.zip"
    private const val ACESSO = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    /** Onde o backup é aberto e conferido antes da troca. */
    private const val PASTA = "restauracao"
    /** Existe quando está tudo conferido e a troca começou. Guarda os ajustes do backup. */
    private const val PRONTO = "pronto.json"
    private const val VOLTA = "antes-da-restauracao.zip"
    private const val ESTRAGADO = "Os dados deste backup estão estragados. Escolha outro arquivo."

    @Volatile var trabalhando = false; private set

    val ligado get() = Central.config.backupDestino != null

    // Onde guardar

    /** O backup que já está neste arquivo, para não gravar por cima sem perguntar. */
    fun existente(ctx: Context, destino: Uri): ResumoBackup? = try { ctx.contentResolver.openInputStream(destino)?.use(PacoteBackup::espiar) } catch (e: Exception) {
        // Um arquivo recém-criado pode não abrir. Um com conteúdo que não abre pode ser um backup: na dúvida, não grava.
        if (tamanho(ctx, destino) > 0) throw BackupInvalido("Este arquivo já tem conteúdo, e não consegui ver qual é. Confira a internet e tente de novo.", e)
        null
    }

    /** Guarda o acesso ao arquivo escolhido. Falso se o lugar não deixar gravar nele depois. */
    fun escolher(ctx: Context, destino: Uri): Boolean {
        try { ctx.contentResolver.takePersistableUriPermission(destino, ACESSO) }
        catch (e: SecurityException) { Diario.falha("Backup sem acesso permanente", e); return false }
        val c = Central.config
        c.backupDestino?.takeIf { it != "$destino" }?.let { soltar(ctx, Uri.parse(it)) }
        c.backupDestino = "$destino"
        c.backupMs = null; c.backupBytes = 0; c.backupConteudo = null; c.backupErro = null; c.backupAvisado = false; c.backupDesdeMs = System.currentTimeMillis()
        Avisador.tirarBackup(ctx)
        return true
    }

    fun desligar(ctx: Context) {
        val c = Central.config
        c.backupDestino?.let { soltar(ctx, Uri.parse(it)) }
        c.backupDestino = null; c.backupErro = null
        Avisador.tirarBackup(ctx)
    }

    private fun soltar(ctx: Context, u: Uri) { try { ctx.contentResolver.releasePersistableUriPermission(u, ACESSO) } catch (_: SecurityException) { } }

    private val autoridade get() = Central.config.backupDestino?.let { Uri.parse(it).authority }.orEmpty()

    /** O arquivo está no próprio aparelho e se perderia junto com ele. */
    val noCelular get() = autoridade.startsWith("com.android.") || autoridade.startsWith("com.sec.")

    /** Para completar "guardado em". */
    fun lugar(ctx: Context): String = when {
        autoridade.startsWith("com.google.android.apps.docs") -> "Google Drive"
        noCelular -> "neste celular"
        else -> ctx.packageManager.resolveContentProvider(autoridade, 0)?.loadLabel(ctx.packageManager)?.toString() ?: "outro app"
    }

    // Fazer

    fun automatico(ctx: Context) {
        val c = Central.config
        if (!ligado) return
        if (c.backupFrequencia.naHora(c.backupMs, System.currentTimeMillis())) fazer(ctx, sempre = false)
        if (c.backupErro != null && !c.backupAvisado && c.backupFrequencia.parado(c.backupDesdeMs, System.currentTimeMillis())) {
            c.backupAvisado = true
            Avisador.backupParado(ctx, Textos.data(Instant.ofEpochMilli(c.backupDesdeMs).atZone(ZoneId.systemDefault()).toLocalDate()))
        }
    }

    /** Devolve nulo se deu certo ou o motivo da falha. Sem [sempre], não grava o que não mudou desde o último. */
    fun fazer(ctx: Context, sempre: Boolean): String? {
        val c = Central.config
        val destino = c.backupDestino?.let(Uri::parse) ?: return "Escolha antes onde guardar o backup."
        trabalhando = true; Central.avisarMudanca()
        val pasta = File(ctx.cacheDir, "backup").apply { deleteRecursively(); mkdirs() }
        val erro = try {
            val zip = File(pasta, NOME)
            val conteudo = gerar(ctx, zip, c.backupComNotas)
            if (sempre || conteudo != c.backupConteudo) {
                saida(ctx, destino).use { o -> zip.inputStream().use { it.copyTo(o) } }
                c.backupConteudo = conteudo; c.backupBytes = zip.length()
                Diario.anotar("Backup feito: ${zip.length() / 1024} KB")
            }
            c.backupMs = System.currentTimeMillis()
            null
        } catch (e: Exception) {
            Diario.falha("Falha no backup", e)
            if (e is FileNotFoundException || e is SecurityException) "O arquivo do backup não foi encontrado. Escolha o lugar de novo."
            else "Não consegui gravar o backup. Confira o espaço livre no celular e no Google Drive."
        } finally { pasta.deleteRecursively(); trabalhando = false }
        c.backupErro = erro
        if (erro == null) { c.backupDesdeMs = System.currentTimeMillis(); c.backupAvisado = false; Avisador.tirarBackup(ctx) }
        Central.avisarMudanca()
        return erro
    }

    /** "wt" apaga o que havia. Alguns apps só aceitam "w" e podem deixar sobras do antigo no fim, que a restauração ignora. */
    private fun saida(ctx: Context, destino: Uri): OutputStream {
        fun abrir(modo: String) = ctx.contentResolver.openOutputStream(destino, modo) ?: throw FileNotFoundException()
        return try { abrir("wt") } catch (_: IllegalArgumentException) { abrir("w") } catch (_: UnsupportedOperationException) { abrir("w") }
    }

    /** Monta o zip e devolve a impressão digital do conteúdo, sem a data. */
    private fun gerar(ctx: Context, zip: File, comNotas: Boolean): String {
        Central.gravar()
        val copia = File(ctx.cacheDir, "copia.db")
        try {
            Central.banco.copiarPara(copia)
            val notas = if (comNotas) Central.banco.manutencao.notasUsadas().sorted().mapNotNull { Notas.arquivo(ctx, it) } else emptyList()
            val ajustes = Central.config.exportar()
            val carro = Central.banco.carros().firstOrNull { it.id == Central.config.carroAtivo } ?: Central.carro
            val versao = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
            val r = ResumoBackup(System.currentTimeMillis(), Esquema.VERSAO, versao, Build.MODEL, carro.nome, Oficina(carro).hodometroKm, comNotas)
            zip.outputStream().use { PacoteBackup.escrever(it, r, ajustes, copia, notas) }
            val d = MessageDigest.getInstance("SHA-256")
            copia.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
            d.update("$ajustes ${notas.map { it.name }}".toByteArray())
            return d.digest().joinToString("") { "%02x".format(it) }
        } finally { copia.delete() }
    }

    // Restaurar

    /** Baixa, abre e confere o arquivo, sem tocar nos dados atuais. */
    fun abrir(ctx: Context, origem: Uri): BackupAberto {
        val i = try { ctx.contentResolver.openInputStream(origem) ?: throw FileNotFoundException() } catch (e: Exception) { throw BackupInvalido("Não consegui abrir o arquivo. Confira a internet e tente de novo.", e) }
        return conferir(ctx, i)
    }

    private fun conferir(ctx: Context, entrada: InputStream): BackupAberto = entrada.use { i ->
        val a = PacoteBackup.abrir(i, File(ctx.filesDir, PASTA).apply { deleteRecursively(); mkdirs() }, Esquema.VERSAO)
        try {
            SQLiteDatabase.openDatabase(a.banco.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                fun um(sql: String) = db.rawQuery(sql, null).use { if (it.moveToFirst()) it.getString(0) else null }
                if (um("PRAGMA quick_check") != "ok" || db.version != a.resumo.versaoBanco || um("SELECT count(*) FROM carro").let { it == null || it == "0" }) throw BackupInvalido(ESTRAGADO)
            }
        } catch (e: SQLiteException) { throw BackupInvalido(ESTRAGADO, e) }
        a
    }

    /** Troca os dados pelos do backup, guardando antes uma cópia dos atuais. Os próximos backups vão para [origem]. */
    fun restaurar(ctx: Context, a: BackupAberto, origem: Uri) {
        trocar(ctx, a)
        if (escolher(ctx, origem)) { Central.config.backupMs = a.resumo.criadoMs; Central.config.backupBytes = tamanho(ctx, origem) } else desligar(ctx)
        Diario.anotar("Backup restaurado, de ${Instant.ofEpochMilli(a.resumo.criadoMs)}")
    }

    /** Quando existe, o momento da última restauração. */
    fun voltaMs(ctx: Context): Long? = File(ctx.filesDir, VOLTA).takeIf { it.isFile }?.lastModified()

    /** Desfaz a última restauração. Desliga o automático, senão estes dados iriam por cima do arquivo restaurado. */
    fun voltar(ctx: Context) {
        trocar(ctx, conferir(ctx, File(ctx.filesDir, VOLTA).inputStream()))
        desligar(ctx)
        Diario.anotar("Restauração desfeita")
    }

    private fun trocar(ctx: Context, a: BackupAberto) {
        val copia = File(ctx.filesDir, "$VOLTA.novo")
        gerar(ctx, copia, comNotas = true)
        ColetaService.parar(ctx)
        // As notas entram antes: se algo falhar aqui, os dados atuais continuam inteiros.
        for (n in a.notas) File(Notas.pasta(ctx), n.name).let { if (it.length() != n.length()) n.copyTo(it, overwrite = true) }
        Central.trocarDados(ctx) {
            val pasta = a.banco.parentFile!!
            val marca = File(pasta, "$PRONTO.novo").apply { writeText(JSONObject(a.ajustes).toString()) }
            if (!marca.renameTo(File(pasta, PRONTO))) throw IOException("Não consegui começar a troca.")
            concluirTroca(ctx) // daqui em diante, uma queda termina a troca ao abrir o app
        }
        copia.renameTo(File(ctx.filesDir, VOLTA))
        ConsumoWidget.atualizar(ctx)
    }

    /** Põe os ajustes e o banco conferidos no lugar dos atuais. Pode ser repetido do começo se o app cair no meio. */
    fun concluirTroca(ctx: Context) {
        val pasta = File(ctx.filesDir, PASTA)
        val marca = File(pasta, PRONTO)
        if (marca.isFile) {
            val j = JSONObject(marca.readText())
            Config(ctx).importar(j.keys().asSequence().associateWith { j.getString(it) })
            val novo = File(pasta, "consumo.db"); val atual = ctx.getDatabasePath("consumo.db")
            if (novo.isFile) {
                atual.parentFile?.mkdirs()
                for (s in listOf("-wal", "-shm", "-journal")) File(atual.path + s).delete()
                if (!novo.renameTo(atual)) throw IOException("Não consegui trocar o banco.")
            }
        }
        pasta.deleteRecursively()
    }

    private fun tamanho(ctx: Context, u: Uri): Long = try {
        ctx.contentResolver.query(u, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0 } ?: 0
    } catch (_: Exception) { 0 }
}
