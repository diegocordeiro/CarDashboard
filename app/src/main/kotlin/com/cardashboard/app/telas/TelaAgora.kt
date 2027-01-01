package com.cardashboard.app.telas

import android.view.View
import android.widget.LinearLayout
import com.cardashboard.app.Central
import com.cardashboard.app.Conexao
import com.cardashboard.app.R
import com.cardashboard.app.painel.Conteudo
import com.cardashboard.app.painel.Destaque
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.ColetaService
import com.cardashboard.nucleo.contratos.EstadoMotor
import com.cardashboard.nucleo.contratos.TipoTrip
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.trips.Historico
import com.cardashboard.nucleo.trips.MotorConsumo

/** Consumo agora e, juntos na mesma tela, viagem, tanque, total e temperatura externa. */
class TelaAgora(t: MainActivity) : Tela(t) {
    private val nome = t.titulo("")
    private val conexao = t.texto("", 16f, forte = true)
    private val aviso = t.texto("", 16f, Tema.laranja)
    private val valor = t.texto("", 88f, forte = true)
    private val unidade = t.texto("", 22f, Tema.suave)
    private val barra = BarraView(t)
    private val viagem = Bloco("Viagem", R.drawable.ic_viagem, Tema.azul, TipoTrip.A)
    private val tanque = Bloco("Tanque", R.drawable.ic_tanque, Tema.azul, TipoTrip.B)
    private val total = Bloco("Total", R.drawable.ic_total, Tema.azul, TipoTrip.GERAL)
    private val ar = Bloco("Temperatura externa", R.drawable.ic_ar, Tema.CORAL, null)
    private val nivel = NivelTanque(t)
    private val mistura = t.texto("", 16f, Tema.suave)
    private val calor = ProporcaoView(t, Tema.quente, Tema.BOTAO).apply { background = forma(context, Tema.BOTAO, 5); clipToOutline = true }
    private val conectar = t.botao("Conectar") { conectar() }

    override fun montar(): View = tela.run {
        coluna(10) {
            cheio(linha(12) { peso(nome); addView(conexao) })
            cheio(aviso)
            if (Central.config.bancoEstragado) cheio(cartao(4) {
                setPadding(dp(16), dp(14), dp(16), dp(4))
                cheio(texto("O Android achou um defeito nos dados do app. Se faltar alguma coisa, restaure o último backup.", 17f, Tema.laranja, true))
                cheio(linha(12) { peso(link("Restaurar backup") { abrir { TelaBackup(tela) } }); addView(link("Continuar assim") { continuar() }) })
            })
            else if (Central.banco.vazio() && !Central.simulando) cheio(linha(12) {
                peso(texto("Já usava o app em outro celular?", 16f, Tema.CLARO)); addView(link("Restaurar backup") { abrir { TelaBackup(tela) } })
            })
            cheio(coluna(8) { addView(linha(10) { addView(valor); addView(unidade) }); cheio(barra, dp(40)) })
            cheio(viagem.montar())
            cheio(tanque.montar(nivel.view, mistura))
            cheio(total.montar())
            cheio(ar.montar(altura = dp(16), meio = arrayOf(calor)))
            cheio(botao("Registrar abastecimento", true) { abrir { TelaAbastecer(tela, null) } })
            cheio(conectar)
        }
    }

    override fun atualizar() {
        val p = Central.painel; val c = Central.conexao; val d = Destaque(p, c.semDados)
        nome.text = Central.carro.nome
        conexao.text = c.texto
        conexao.setTextColor(when (c) { Conexao.CONECTADO -> Tema.verde; Conexao.SIMULACAO -> Tema.laranja; else -> Tema.suave })
        aviso.text = Central.aviso ?: if (Central.config.leitor == null && !Central.simulando) "Escolha o leitor em Ajustes para começar." else ""
        aviso.visibility = if (aviso.text.isEmpty()) View.GONE else View.VISIBLE
        valor.text = d.numero; unidade.text = "${d.unidade} agora" + (d.situacao?.let { "\n$it" } ?: "")
        barra.mostrar(p, p.a.mediaKmL)

        val agora = System.currentTimeMillis(); val ultimo = Central.ultimoMotorMs
        // Vale desde a partida, mesmo antes de o carro andar.
        val andamento = p.a.inicioMs > 0 && ultimo != null && agora - ultimo <= MotorConsumo.PAUSA_VIAGEM_MS
        viagem.mostrar(p.a, when {
            p.a.inicioMs == 0L -> "Começa quando o motor ligar"
            andamento || ultimo == null -> "Desde ${hora(p.a.inicioMs)} · ${duracao(agora - p.a.inicioMs)}"
            else -> "Última: ${hora(p.a.inicioMs)} às ${hora(ultimo)}"
        })
        // Só compara com o tanque em que a viagem começou.
        viagem.avaliar(Historico.comparar(p.a, p.b.takeIf { p.a.inicioMs >= it.inicioMs })?.avaliacao)
        tanque.mostrar(p.b, if (p.b.inicioMs > 0) "Desde ${diaMes(p.b.inicioMs)}" else "Desde o início")
        nivel.atualizar()
        mistura.text = "Etanol no tanque: ${Formato.n(p.etanolPct, 0)}% (${p.origemMistura.nome})" +
            if (p.misturaDivergente) "\nO carro informa ${Formato.n(p.etanolLidoPct, 0)}%, diferente da estimativa." else ""
        total.mostrar(p.geral, if (p.geral.inicioMs > 0) "Desde ${diaMes(p.geral.inicioMs)}" else "Desde o início")

        ar.valor(Formato.n(p.ar.agoraC, 0), "°C")
        val ligado = p.estado == EstadoMotor.ANDANDO || p.estado == EstadoMotor.PARADO || p.estado == EstadoMotor.CORTE
        ar.sub(when {
            p.ar.minC != null -> "${if (andamento) "Nesta" else "Na última"} viagem: ${Formato.n(p.ar.minC, 0)} a ${Formato.n(p.ar.maxC, 0)} °C"
            p.ar.agoraC != null -> "Mínima e máxima com o motor ligado"
            else -> if (ligado) "O carro não informa" else "Aparece com o motor ligado"
        })
        calor.fracao = (p.ar.agoraC ?: 0.0) / Conteudo.AR_MAXIMO
        conectar.visibility = if (c == Conexao.DESCONECTADO && Central.config.leitor != null) View.VISIBLE else View.GONE
    }

    /** Um cartão da tela: ícone, nome e o número que importa. Com [tipo], mostra os totais e o botão de zerar. */
    private inner class Bloco(private val titulo: String, private val icone: Int, private val cor: Int, private val tipo: TipoTrip?) {
        private val sub = tela.texto("", 16f, Tema.suave)
        private val numero = tela.texto("", 30f, forte = true)
        private val nota = tela.texto("", 16f, forte = true).apply { visibility = View.GONE }
        private val soma = tela.texto("", 17f, Tema.CLARO)

        fun montar(vararg meio: View, altura: Int = LinearLayout.LayoutParams.WRAP_CONTENT): View = tela.run {
            cartao(6) {
                setPadding(dp(16), dp(12), dp(16), if (tipo == null) dp(14) else 0)
                cheio(linha(12) {
                    addView(icone(icone, cor)); peso(coluna(2) { addView(texto(titulo, 19f, forte = true).apply { isAccessibilityHeading = true }); addView(sub) })
                    addView(coluna(2) { listOf(numero, nota).forEach { it.gravity = android.view.Gravity.END; addView(it) } })
                })
                meio.forEach { cheio(it, altura) }
                if (tipo != null) cheio(linha(12) { peso(soma); addView(link("Zerar") { zerar(tipo) }.apply { contentDescription = "Zerar $titulo" }) })
            }
        }

        fun mostrar(t: Trip, desde: String) {
            valor(Formato.n(t.mediaKmL), "km/L"); sub(desde)
            soma.text = listOfNotNull("${Formato.curto(t.km)} km", "${Formato.curto(t.litros)} L", if (t.custo > 0) Formato.reais(t.custo) else null).joinToString(" · ")
        }
        fun valor(n: String, unidade: String) { numero.text = comUnidade(n, unidade, tam = 0.55f) }
        fun sub(s: String) { sub.text = s }
        fun avaliar(a: com.cardashboard.nucleo.trips.Avaliacao?) {
            nota.visibility = if (a == null) View.GONE else View.VISIBLE
            if (a != null) { nota.text = a.sinal + a.texto; nota.setTextColor(a.cor) }
        }
    }

    private fun continuar() = tela.avisar("Continuar com os dados de agora?", "O aviso sai desta tela. Se o backup automático estiver ligado, ele grava estes dados por cima do último.", "Continuar", "Cancelar") {
        Central.config.bancoEstragado = false; tela.recarregar()
    }

    private fun conectar() { if (!ColetaService.iniciar(tela, "botão Conectar")) tela.avisar("Não foi possível conectar", "Permita o acesso a dispositivos próximos nas configurações do Android e escolha o leitor em Ajustes.") }

    private fun zerar(tipo: TipoTrip) {
        val fazer = {
            val desfazer = Central.zerar(tipo)
            tela.avisar(when (tipo) { TipoTrip.A -> "Viagem zerada"; TipoTrip.B -> "Tanque zerado"; TipoTrip.GERAL -> "Total zerado" }, "Os números de ${tipo.nome} começaram do zero.", "Desfazer", "OK") { desfazer() }
        }
        if (tipo == TipoTrip.GERAL) tela.avisar("Zerar o total?", "O total acumulado de ${Central.carro.nome} volta a zero. O histórico de viagens continua.", "Zerar", "Cancelar") { fazer() } else fazer()
    }
}
