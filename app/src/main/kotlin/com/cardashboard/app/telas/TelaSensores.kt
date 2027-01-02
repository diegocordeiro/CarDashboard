package com.cardashboard.app.telas

import android.view.View
import android.widget.LinearLayout
import com.cardashboard.app.Central
import com.cardashboard.app.Conexao
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.Busca
import com.cardashboard.nucleo.obd.Pid
import com.cardashboard.nucleo.obd.Relatorio
import com.cardashboard.nucleo.obd.Situacao
import kotlin.concurrent.thread

/** Parte B da etapa 0: descobre o que o carro informa (specs/prova/spec.md). */
class TelaSensores(t: MainActivity) : Tela(t) {
    private val estado = t.texto("", 17f, Tema.suave)
    private val testar = t.botao("Testar por 60 segundos", true) { Central.testePedido = true; atualizar() }
    private val busca = t.texto("", 17f, Tema.suave)
    private val enviar = t.botao("Enviar as respostas") { enviarRespostas() }
    private val lista = t.coluna(0) {}
    private var mostrado: Relatorio? = null

    override fun montar(): View = tela.run {
        coluna(20) {
            cheio(cabecalho("Sensores"))
            cheio(texto("Faça com o carro parado, em lugar ventilado, com o motor ligado. Durante o teste, acelere de leve duas ou três vezes.", 16f, Tema.suave))
            cheio(testar); cheio(estado)
            cheio(cartao(12) { cheio(texto("Busca da mistura", 20f, forte = true)); cheio(busca); cheio(enviar) })
            cheio(lista)
        }
    }

    override fun atualizar() {
        val prog = Central.testeProgresso
        val pronto = Central.conexao == Conexao.CONECTADO || Central.conexao == Conexao.SIMULACAO
        testar.isEnabled = pronto && prog == null && !Central.testePedido; testar.alpha = if (testar.isEnabled) 1f else 0.5f
        estado.text = when { prog != null -> "Testando: $prog%"; !pronto -> Central.conexao.texto + ". Conecte o leitor para testar."; else -> "" }
        estado.visibility = if (estado.text.isEmpty()) View.GONE else View.VISIBLE
        val carro = Central.carro.id
        busca.text = if (Central.config.buscaMistura) Busca.estado(tela, carro).resumo(System.currentTimeMillis()) else "Desligada em Ajustes."
        enviar.visibility = if (Busca.temRespostas(tela, carro)) View.VISIBLE else View.GONE
        val r = Central.relatorio
        if (r != null && r !== mostrado) { mostrado = r; preencher(r) }
    }

    private fun enviarRespostas() {
        val c = Central.carro
        thread {
            val r = Busca.relatorio(tela, c)
            tela.runOnUiThread { if (!tela.isDestroyed) tela.compartilharArquivo("mistura-${System.currentTimeMillis()}.csv", "text/csv", r) }
        }
    }

    private fun preencher(r: Relatorio) = tela.run {
        lista.removeAllViews()
        lista.cheio(cartao(6) {
            cheio(texto("Fórmula recomendada", 15f, Tema.suave)); cheio(texto(r.formula.nome, 24f, forte = true))
            cheio(texto("${Formato.n(r.leiturasPorSegundo)} leituras por segundo", 16f, Tema.suave))
            cheio(texto(etanol(r), 16f, Tema.suave)); cheio(texto(distancia(r), 16f, Tema.suave))
        })
        r.sensores.forEach { s ->
            lista.cheio(linha(12) {
                minimumHeight = dp(60)
                peso(coluna(3) {
                    addView(texto(s.pid.nome, 17f, forte = true))
                    addView(texto(s.situacao.nome, 15f, when (s.situacao) { Situacao.UTILIZAVEL -> Tema.verde; Situacao.AUSENTE -> Tema.suave; else -> Tema.laranja }))
                })
                addView(texto(s.ultimo?.let { "${Formato.n(it, if (s.pid == Pid.RPM || s.pid.unidade.isEmpty() || s.pid.unidade == "km") 0 else 1)} ${s.pid.unidade}" } ?: "", 19f, forte = true))
            })
        }
        lista.addView(botao("Compartilhar relatório") { compartilhar(r) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })
    }

    private fun etanol(r: Relatorio) =
        if (r.etanolPct == null) "O carro não informa a mistura. O app usa os abastecimentos."
        else "Etanol lido: ${Formato.n(r.etanolPct, 0)}% (consulta ${r.etanolConsulta}). A confirmar no próximo abastecimento."

    /** Se o carro informar o hodômetro, o app pode deixar de depender do motorista para corrigi-lo (RF-25). */
    private fun distancia(r: Relatorio): String {
        fun lido(p: Pid) = r.sensores.firstOrNull { it.pid == p && it.situacao == Situacao.UTILIZAVEL }?.ultimo
        return if (lido(Pid.HODOMETRO) != null) "Hodômetro lido: ${Formato.n(lido(Pid.HODOMETRO), 0)} km. Confira com o painel."
        else if (lido(Pid.DISTANCIA) != null) "O carro não informa o hodômetro, só a distância desde que as falhas foram apagadas."
        else "O carro não informa a distância. O app soma os km de cada viagem."
    }

    private fun compartilhar(r: Relatorio) {
        val cab = buildString {
            append("leitor;${r.leitor.replace(Regex("\\s+"), " ")}\ncarro;${Central.carro.nome}\nformula;${r.formula}\nleituras_por_segundo;${"%.2f".format(java.util.Locale.ROOT, r.leiturasPorSegundo)}\n")
            append("etanol;${r.etanolPct ?: ""};${r.etanolConsulta ?: "ausente"}\n")
            r.sensores.forEach { append("${it.pid.comando};${it.pid.nome};${it.situacao};${it.respostasPct}%;${it.ultimo ?: ""}\n") }
            append("\n")
        }
        tela.compartilharArquivo("sensores-${System.currentTimeMillis()}.csv", "text/csv", cab + r.csv)
    }
}
