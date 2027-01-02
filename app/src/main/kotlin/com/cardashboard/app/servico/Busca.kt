package com.cardashboard.app.servico

import android.content.Context
import com.cardashboard.app.Central
import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.obd.EstadoBusca
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * O que o motor respondeu à busca da mistura (RF-15), guardado neste celular até o motorista enviar.
 * As regras ficam em BuscaMistura. Nada daqui entra no consumo.
 */
object Busca {
    private class DoCarro(val arquivo: ArquivoBusca) { var estado = arquivo.ler() }

    private val carros = HashMap<Long, DoCarro>()

    /** Muda quando a busca recomeça ou os dados são trocados: o que uma conexão antiga ainda mandar não vale mais. */
    @Volatile var vez = 0
        private set

    private fun pasta(ctx: Context) = File(ctx.filesDir, "mistura")
    private fun de(ctx: Context, carro: Long) = carros.getOrPut(carro) { DoCarro(ArquivoBusca(pasta(ctx), carro)) }

    @Synchronized fun estado(ctx: Context, carro: Long): EstadoBusca = de(ctx, carro).estado
    @Synchronized fun temRespostas(ctx: Context, carro: Long) = de(ctx, carro).arquivo.temRespostas
    fun temAlguma(ctx: Context) = Central.banco.carros().any { temRespostas(ctx, it.id) }

    /** Uma falha ao gravar não pode parar a leitura do carro: a busca segue com o que está na memória. */
    @Synchronized fun guardar(ctx: Context, carro: Long, daVez: Int, e: EstadoBusca, linha: String?) {
        if (daVez != vez) return
        val c = de(ctx, carro)
        val antes = c.estado
        c.estado = e
        if (e.rodadas != antes.rodadas || e.falhas != antes.falhas || e.fim != antes.fim) Diario.anotar("Busca da mistura: ${e.texto()}")
        try {
            if (linha != null) c.arquivo.anotar(linha)
            if (e.texto() != antes.texto()) c.arquivo.guardar(e)
        } catch (x: IOException) { Diario.falha("Não consegui guardar a busca da mistura", x) }
    }

    /** O motorista desligou e ligou a busca: se ela tinha parado, tenta de novo. O que já foi guardado continua lá. */
    @Synchronized fun recomecar(ctx: Context, carro: Long) {
        val antes = estado(ctx, carro)
        val novo = antes.recomecado()
        if (novo == antes) return
        guardar(ctx, carro, vez, novo, null)
        vez++
    }

    /** O carro foi excluído. */
    @Synchronized fun esquecer(ctx: Context, carro: Long) { de(ctx, carro).arquivo.apagar(); carros.remove(carro); vez++ }

    /** Os dados do app foram trocados pelos de um backup, que pode ser de outros carros. */
    @Synchronized fun apagar(ctx: Context) { pasta(ctx).deleteRecursively(); carros.clear(); vez++ }

    /** O que o app sabe do tanque no começo de cada rodada, para comparar com as respostas. */
    fun contexto(leitor: String): String {
        val p = Central.painel
        fun n(v: Double?) = v?.let { String.format(Locale.ROOT, "%.1f", it) } ?: ""
        return "etanol=${n(p.etanolPct)} litros=${n(p.litrosTanque)} km_total=${n(Central.rodadoKm)} km_tanque=${n(p.b.km)} leitor=$leitor"
    }

    /** O arquivo que o motorista envia: a situação da busca, os abastecimentos sem preço e as respostas. */
    fun relatorio(ctx: Context, c: Carro): String = buildString {
        append("versao;${ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName}\ncarro;${c.nome}\nbusca;${estado(ctx, c.id).texto()}\n\n")
        append("abastecimento_ms;litros;combustivel;etanol_pct;encheu\n")
        for (s in Central.banco.abastecimentos(c.id)) s.dados.let { append("${it.tMs};${it.litros};${it.combustivel};${it.etanolPct};${it.encheu}\n") }
        append("\nt_ms;rodada;pergunta;rpm;pressao_kpa;ar_c;resposta\n")
        append(synchronized(this@Busca) { de(ctx, c.id).arquivo.respostas() })
    }
}
