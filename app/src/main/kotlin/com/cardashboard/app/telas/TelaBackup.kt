package com.cardashboard.app.telas

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.LinearLayout
import com.cardashboard.app.Central
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.Backup
import com.cardashboard.app.servico.ColetaService
import com.cardashboard.app.servico.Diario
import com.cardashboard.app.servico.Rotina
import com.cardashboard.nucleo.backup.BackupAberto
import com.cardashboard.nucleo.backup.BackupInvalido
import com.cardashboard.nucleo.backup.Frequencia
import com.cardashboard.nucleo.backup.ResumoBackup
import com.cardashboard.nucleo.manutencao.Textos
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** "hoje às 18:42", "ontem às 9:10" ou "26/12/2026". */
fun quando(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate(); val hoje = LocalDate.now()
    return when (d) { hoje -> "hoje às ${hora(ms)}"; hoje.minusDays(1) -> "ontem às ${hora(ms)}"; else -> Textos.data(d) }
}

private fun tamanho(b: Long) = if (b >= 1_000_000) "${Formato.n(b / 1e6)} MB" else "${maxOf(1, b / 1_000)} KB"

/** Backup no Google Drive e restauração (RF-30). */
class TelaBackup(t: MainActivity) : Tela(t) {
    override val marca = MARCA
    private val cfg get() = Central.config
    private val corpo = t.coluna(18) {}
    private var montado: List<Any?>? = null

    override fun montar(): View = tela.run { coluna(18) { cheio(cabecalho("Backup")); cheio(corpo) } }

    override fun atualizar() { val s = listOf(ocupado, Backup.trabalhando, cfg.backupDestino, cfg.backupMs, cfg.backupErro, cfg.backupFrequencia, cfg.backupComNotas); if (s != montado) { montado = s; pintar() } }

    private fun pintar() = tela.run {
        corpo.removeAllViews()
        val espera = ocupado ?: if (Backup.trabalhando) "Fazendo o backup…" else null
        if (!Backup.ligado) desligado(corpo, espera) else ligado(corpo, espera)
        corpo.cheio(cartao(10) {
            cheio(texto("Restaurar", 20f, forte = true).apply { isAccessibilityHeading = true })
            cheio(texto("Traz de volta carros, viagens, abastecimentos, manutenção e ajustes. Use ao trocar de celular ou reinstalar o app.", 16f, Tema.suave))
            cheio(botao("Restaurar um backup") { procurar() }.apply { liberar(espera == null) })
            Backup.voltaMs(tela)?.let { ms ->
                cheio(texto("Os dados de antes da restauração, feita ${quando(ms).let { if (it[0].isDigit()) "em $it" else it }}, continuam guardados neste celular.", 16f, Tema.suave))
                addView(link("Voltar aos dados de antes") { voltarDados() }.apply { liberar(espera == null) })
            }
        })
    }

    private fun desligado(l: LinearLayout, espera: String?) = tela.run {
        l.cheio(texto("Uma cópia de tudo no seu Google Drive, atualizada sozinha. Se o celular quebrar ou for trocado, você restaura e continua de onde parou.", 18f, Tema.CLARO))
        espera?.let { l.cheio(andamento(it)) }
        l.cheio(botao("Escolher o Google Drive", true) { escolher() }.apply { liberar(espera == null) })
        l.cheio(texto("Na próxima tela, abra o menu no alto à esquerda, toque em Google Drive e depois em Salvar. É só esta vez.", 16f, Tema.suave))
    }

    private fun ligado(l: LinearLayout, espera: String?) = tela.run {
        val erro = cfg.backupErro
        l.cheio(cartao(12) {
            cheio(texto(if (Backup.noCelular) "Guardado neste celular" else "Guardado no ${Backup.lugar(tela)}", 20f, forte = true).apply { isAccessibilityHeading = true })
            cheio(texto(cfg.backupMs?.let { "Último backup: ${quando(it)}" + if (cfg.backupBytes > 0) " · ${tamanho(cfg.backupBytes)}" else "" } ?: "Nenhum backup ainda", 17f, Tema.CLARO))
            if (espera != null) cheio(andamento(espera)) else if (erro != null) cheio(texto(erro, 17f, Tema.CORAL, true))
            if (Backup.noCelular) cheio(texto("Este lugar se perde junto com o celular. Prefira o Google Drive.", 17f, Tema.laranja, true))
            cheio(botao("Fazer backup agora", erro == null) { Rotina.naFila { Backup.fazer(tela.applicationContext, sempre = true) } }.apply { liberar(espera == null) })
            if (erro != null || Backup.noCelular) cheio(botao("Escolher o Google Drive", true) { escolher() }.apply { liberar(espera == null) })
        })
        l.cheio(cartao(4) {
            cheio(opcao("Frequência", cfg.backupFrequencia.nome) { escolher("Backup automático", Frequencia.entries.map { it.nome }) { cfg.backupFrequencia = Frequencia.entries[it]; atualizar() } })
            cheio(chave("Incluir notas fiscais", cfg.backupComNotas) { cfg.backupComNotas = it })
            cheio(opcao("Guardar em outro lugar", "") { escolher() })
            cheio(opcao("Desligar o backup", "") { avisar("Desligar o backup?", "O arquivo que já está guardado continua lá, mas não será mais atualizado.", "Desligar", "Cancelar") { Backup.desligar(tela); atualizar() } })
        })
        l.cheio(texto("O arquivo leva tudo que está no app e não tem senha: quem entra na sua conta do Google consegue abrir. Quem envia é o app do Google Drive, quando houver internet.", 16f, Tema.suave))
    }

    private fun andamento(s: String) = tela.texto(s, 17f, Tema.azul, true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    private fun View.liberar(sim: Boolean) { isEnabled = sim; alpha = if (sim) 1f else 0.5f }

    // Pedidos ao seletor de arquivos do Android

    private fun escolher() = tela.pedir(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, Backup.NOME), DESTINO, SEM_SELETOR)

    private fun procurar() {
        if (Rotina.dirigindo) return tela.avisar("Desligue o motor antes", "A viagem em andamento ficaria pela metade.")
        // Cada app de nuvem dá um tipo diferente ao mesmo zip.
        tela.pedir(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-zip", "application/x-zip-compressed", "application/octet-stream")), ORIGEM, SEM_SELETOR)
    }

    override fun recebeu(pedido: Int, dados: Intent?) {
        val u = dados?.data ?: return
        if (pedido == DESTINO) fazer("Conferindo o lugar…", { Backup.existente(tela, u) }) { antigo -> if (antigo == null) usar(u) else jaExiste(u, antigo) } else abrir(u)
    }

    /** Gravar os dados de um app novo por cima do backup antigo apagaria justamente o que se quer salvar. */
    private fun jaExiste(u: Uri, r: ResumoBackup) {
        AlertDialog.Builder(tela).setTitle("Este arquivo já tem um backup").setMessage("${resumo(r)}\n\nQuer trazer esses dados para o app ou gravar os dados deste celular por cima?")
            .setPositiveButton("Restaurar") { _, _ -> abrir(u) }.setNeutralButton("Gravar por cima") { _, _ -> usar(u) }.setNegativeButton("Cancelar", null).show()
    }

    private fun usar(u: Uri) {
        if (!Backup.escolher(tela, u)) return tela.avisar("Este lugar não serve", "O app não recebeu permissão para atualizar o arquivo depois. Escolha o Google Drive.")
        Rotina.naFila { Backup.fazer(tela.applicationContext, sempre = true) }
        atualizar()
    }

    // Restaurar

    private fun resumo(r: ResumoBackup) = "${r.carro}${r.hodometroKm?.let { ", ${Textos.km(it)}" } ?: ""}\nBackup de ${quando(r.criadoMs)}\nFeito em ${r.aparelho}"

    private fun abrir(u: Uri) = fazer("Abrindo e conferindo o backup…", { Backup.abrir(tela, u) }) { a: BackupAberto ->
        tela.avisar(
            "Restaurar este backup?",
            "${resumo(a.resumo)}\n\nOs dados que estão neste celular serão trocados pelos do backup. Uma cópia deles fica guardada, caso queira voltar." + if (a.resumo.comNotas) "" else "\n\nEste backup não tem as notas fiscais.",
            "Restaurar", "Cancelar",
        ) {
            fazer("Restaurando…", { Backup.restaurar(tela.applicationContext, a, u) }) {
                val c = Central.config
                val falta = c.leitor?.takeIf { l -> ColetaService.temPermissao(tela) && tela.pareados().none { it.address == l } }
                terminar("Backup restaurado", listOfNotNull(
                    if (Backup.ligado) "Os próximos backups vão para o mesmo arquivo." else "Escolha em Ajustes onde guardar os próximos backups.",
                    if (falta != null) "Para ler o carro, pareie o leitor com este celular nas configurações de Bluetooth." else null,
                ).joinToString("\n\n"))
            }
        }
    }

    private fun voltarDados() = tela.avisar("Voltar aos dados de antes?", "Os dados restaurados saem do app e os de antes voltam. O backup automático fica desligado, para o arquivo restaurado não ser apagado.", "Voltar", "Cancelar") {
        fazer("Voltando…", { Backup.voltar(tela.applicationContext) }) { terminar("Dados de antes recuperados", "O backup automático está desligado. Ligue de novo em Ajustes, de preferência em outro arquivo.") }
    }

    private fun terminar(titulo: String, texto: String) {
        tela.irParaAba(0)
        if (Central.config.conectarSozinho) ColetaService.iniciar(tela, "dados trocados")
        tela.avisar(titulo, texto)
    }

    /** Roda [f] fora da linha principal, mostrando [oque], e entrega o resultado para a tela. */
    private fun <T> fazer(oque: String, f: () -> T, depois: (T) -> Unit) {
        ocupado = oque; atualizar()
        Rotina.naFila {
            val r = try { Result.success(f()) } catch (e: Exception) { Diario.anotar("$oque ${e.stackTraceToString().take(1_500)}"); Result.failure(e) }
            tela.runOnUiThread {
                ocupado = null
                if (tela.isDestroyed) return@runOnUiThread
                atualizar()
                r.onSuccess(depois).onFailure { e -> tela.avisar("Não deu certo", if (e is BackupInvalido || e is IOException) e.message ?: FALHA else FALHA) }
            }
        }
    }

    companion object {
        const val MARCA = "backup"
        private const val DESTINO = 1
        private const val ORIGEM = 2
        private const val SEM_SELETOR = "Não achei o seletor de arquivos do Android."
        private const val FALHA = "Nada foi mudado. Confira o espaço livre no celular e tente de novo."
        /** O que está em andamento. Continua valendo se a tela for remontada. */
        private var ocupado: String? = null
    }
}
