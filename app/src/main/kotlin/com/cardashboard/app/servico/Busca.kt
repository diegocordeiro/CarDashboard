package com.cardashboard.app.servico

import android.content.Context
import com.cardashboard.app.Central
import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.obd.EstadoBusca
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Guarda no celular o que o motor respondeu à busca da mistura (RF-15), um arquivo por carro, até o motorista enviar.
 * As regras ficam em BuscaMistura. Nada daqui entra no consumo.
 */
object Busca {
    private const val LIMITE = 2_000_000
    private val estados = HashMap<Long, EstadoBusca>()

    /** Muda quando a busca recomeça ou os dados são trocados: o que uma conexão antiga ainda mandar não vale mais. */
    @Volatile var vez = 0
        private set

    private fun pasta(ctx: Context) = File(ctx.filesDir, "mistura")
    private fun respostas(ctx: Context, carro: Long) = File(pasta(ctx), "$carro.csv")
    private fun situacao(ctx: Context, carro: Long) = File(pasta(ctx), "$carro.txt")

    fun temRespostas(ctx: Context, carro: Long) = respostas(ctx, carro).length() > 0

    @Synchronized fun estado(ctx: Context, carro: Long): EstadoBusca = estados.getOrPut(carro) {
        EstadoBusca.ler(try { situacao(ctx, carro).takeIf { it.isFile }?.readText() } catch (_: IOException) { null })
    }

    @Synchronized fun guardar(ctx: Context, carro: Long, daVez: Int, e: EstadoBusca, linha: String?) {
        if (daVez != vez) return
        val antes = estado(ctx, carro)
        estados[carro] = e
        if (e.rodadas != antes.rodadas || e.falhas != antes.falhas || e.fim != antes.fim) Diario.anotar("Busca da mistura: ${e.texto()}")
        try {
            pasta(ctx).mkdirs()
            if (linha != null) respostas(ctx, carro).let { f ->
                if (f.length() > LIMITE) f.writeText(f.readText().takeLast(LIMITE / 2).substringAfter('\n'))
                f.appendText("$linha\n")
            }
            situacao(ctx, carro).writeText(e.texto())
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

    /** Os dados do app foram trocados pelos de um backup, que pode ser de outros carros. */
    @Synchronized fun apagar(ctx: Context) { pasta(ctx).deleteRecursively(); estados.clear(); vez++ }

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
        append(synchronized(this@Busca) { try { respostas(ctx, c.id).readText() } catch (_: IOException) { "" } })
    }
}
