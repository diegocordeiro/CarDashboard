package com.cardashboard.app.telas

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.cardashboard.app.Central
import com.cardashboard.app.Oficina
import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.contratos.PlanoRevisao
import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.manutencao.Manutencao
import com.cardashboard.nucleo.manutencao.Textos
import java.time.LocalDate

/** De quanto em quanto fazer algo: km, meses ou os dois. Usado na revisão e no aviso de cada peça. */
class Intervalo(t: MainActivity, rotuloKm: String, rotuloMeses: String, km: String, meses: String, mudou: (String, String) -> Unit = { _, _ -> }) {
    private val campoKm: Campo = Campo(t, rotuloKm, km, TipoCampo.KM) { mudou(it, campoMeses.valor) }
    private val campoMeses: Campo = Campo(t, rotuloMeses, meses, TipoCampo.MESES) { mudou(campoKm.valor, it) }
    val km get() = campoKm.km
    val meses get() = campoMeses.meses

    val view: View = t.linha(10) {
        gravity = Gravity.BOTTOM; isBaselineAligned = false
        peso(campoKm.view, 1.25f); addView(context.texto("ou", 18f, Tema.CLARO).apply { gravity = Gravity.CENTER; minHeight = context.dp(60) }); peso(campoMeses.view)
    }

    fun por(km: Double?, meses: Int?) { campoKm.valor = km?.let(Textos::numero) ?: ""; campoMeses.valor = meses?.toString() ?: "" }

    /** Falso, com o campo errado marcado, se houver um valor que não serve ou, com [exige], se os dois estiverem vazios. */
    fun conferir(exige: Boolean): Boolean {
        if (!campoKm.vazio && km == null) campoKm.marcar("Informe um valor maior que zero")
        else if (!campoMeses.vazio && meses == null) campoMeses.marcar("Entre 1 e 240 meses")
        else if (exige && km == null && meses == null) campoKm.marcar("Informe os km, os meses ou os dois")
        else return true
        return false
    }
}

/** Data e hodômetro da última revisão, os dois opcionais. */
private class UltimaRevisao(t: MainActivity, private val o: Oficina, semEla: String) {
    private val km = Campo(t, "Hodômetro", "", TipoCampo.KM)
    private val dia = CampoData(t, "Data", null) { d -> if (km.vazio) o.noTempo?.em(d)?.let { km.valor = Textos.numero(it) } }

    val view: View = t.coluna(10) {
        cheio(context.texto("Última revisão", 20f, forte = true).apply { isAccessibilityHeading = true })
        cheio(context.linha(12) { peso(dia.view); peso(km.view) })
        cheio(context.texto("Se não lembrar, deixe em branco. $semEla", 16f, Tema.suave))
    }

    /** Falso se só um dos dois foi informado ou se não combinam com o hodômetro de agora. */
    fun conferir(t: MainActivity, agoraKm: Double): Boolean {
        if (dia.dia == null && km.vazio) return true
        if (dia.dia == null) t.avisar("Falta a data", "Informe a data da última revisão ou apague o hodômetro dela.")
        else if (km.km == null) km.marcar("Informe os km dessa revisão")
        else if (km.km!! > agoraKm) km.marcar("É mais que o hodômetro de agora")
        else return true
        return false
    }

    fun servico(): Servico? = dia.dia?.let { d -> km.km?.let { Servico(0, d, it, revisao = true) } }
}

/** O que a aba Manutenção pergunta antes de fazer contas (RF-25 e RF-26). */
class PrimeiroUso(private val t: MainActivity, private val o: Oficina) {
    private val hodometro = Campo(t, "No painel do carro", o.hodometroKm?.let(Textos::numero) ?: "", TipoCampo.KM)
    private val cada = Intervalo(t, "Distância", "Tempo", o.plano?.cadaKm?.let(Textos::numero) ?: "", o.plano?.cadaMeses?.toString() ?: "")
    private val ultima = UltimaRevisao(t, o, "A contagem começa hoje.")

    fun montar(): View = t.run {
        coluna(26) {
            cheio(coluna(8) { addView(titulo("Manutenção")); addView(texto("Com estes números, o app já mostra a próxima revisão.", 18f, Tema.CLARO)) })
            cheio(coluna(10) {
                cheio(texto("Hodômetro agora", 20f, forte = true).apply { isAccessibilityHeading = true }); cheio(hodometro.view)
                cheio(texto("O app soma a ele os km que o leitor medir. Viagens sem o leitor não entram, então confira de vez em quando.", 16f, Tema.suave))
            })
            cheio(coluna(10) {
                cheio(texto("Revisão a cada", 20f, forte = true).apply { isAccessibilityHeading = true }); cheio(cada.view)
                cheio(texto("Vale o que vier primeiro. O intervalo certo está no manual do carro.", 16f, Tema.suave))
            })
            cheio(ultima.view)
        }
    }

    fun rodape(): View = t.botao("Salvar", true) { salvar() }

    private fun salvar() {
        val km = hodometro.km ?: return hodometro.marcar("Informe o hodômetro do carro")
        if (!cada.conferir(exige = true) || !ultima.conferir(t, km)) return
        val s = ultima.servico()
        Central.salvarPlano(o.carro.id, PlanoRevisao(cada.km, cada.meses, LocalDate.now(), km, contaDaqui = s == null), s, km.takeIf { it != o.hodometroKm })
        t.recarregar()
    }
}

/** Muda o intervalo da revisão e de onde ela conta (RF-26). */
class TelaPlano(t: MainActivity, private val carro: Carro) : Tela(t) {
    override val temCampos = true
    override val semAbas = true
    private val o = Oficina(carro)
    private val plano = o.plano!!
    private val cada = Intervalo(t, "Distância", "Tempo", plano.cadaKm?.let(Textos::numero) ?: "", plano.cadaMeses?.toString() ?: "")
    private val revisao = o.servicos.firstOrNull { it.revisao }
    private val ultima = if (revisao == null) UltimaRevisao(t, o, "A contagem continua a partir de ${Textos.data(plano.dia)}.") else null
    /** O cadastro só serve de começo enquanto não houver uma revisão feita depois dele. */
    private val podeDaqui = revisao == null || plano.contaDaqui && revisao.dia < plano.dia
    private var contaDaqui = podeDaqui
    private val origem = t.texto("", 16f, Tema.suave)
    private val inicio = Campo(t, "Hodômetro nesse dia", Textos.numero(plano.hodometroKm), TipoCampo.KM)
    private val contar = t.link("") { contaDaqui = !contaDaqui; pintar() }

    override fun montar(): View = tela.run {
        coluna(26) {
            cheio(cabecalho("Próxima revisão", "Cancelar"))
            cheio(coluna(10) {
                cheio(texto("Revisão a cada", 20f, forte = true).apply { isAccessibilityHeading = true }); cheio(cada.view)
                cheio(texto("Vale o que vier primeiro. O intervalo certo está no manual do carro.", 16f, Tema.suave))
            })
            cheio(coluna(8) { cheio(texto("De onde conta", 20f, forte = true).apply { isAccessibilityHeading = true }); cheio(origem); cheio(inicio.view); addView(contar) })
            if (ultima != null) cheio(ultima.view)
            pintar()
        }
    }

    override fun rodape(): View = tela.botao("Salvar", true) { salvar() }

    private fun pintar() {
        val daRevisao = revisao?.let { "Da revisão de ${Textos.data(it.dia)}, com ${Textos.km(it.hodometroKm)}." }
        origem.text = if (contaDaqui || daRevisao == null) "Do cadastro, em ${Textos.data(plano.dia)}." else if (podeDaqui) daRevisao else "$daRevisao Para mudar, corrija essa revisão em Serviços."
        inicio.view.visibility = if (contaDaqui) View.VISIBLE else View.GONE
        contar.text = if (contaDaqui) "Contar da revisão de ${revisao?.let { Textos.data(it.dia) }}" else "Contar do cadastro"
        contar.visibility = if (podeDaqui && revisao != null) View.VISIBLE else View.GONE
    }

    private fun salvar() {
        val agora = o.hodometroKm!!; val km = if (contaDaqui) inicio.km else plano.hodometroKm
        if (!cada.conferir(exige = true)) return
        if (km == null) return inicio.marcar("Informe o hodômetro desse dia")
        if (contaDaqui && km > agora) return inicio.marcar("É mais que o hodômetro de agora")
        if (ultima?.conferir(tela, agora) == false) return
        val s = ultima?.servico()
        // Sem uma revisão antiga para escolher, a tela não decide nada.
        val daqui = if (s != null) false else if (revisao != null && podeDaqui) contaDaqui else plano.contaDaqui
        Central.salvarPlano(carro.id, plano.copy(cadaKm = cada.km, cadaMeses = cada.meses, hodometroKm = km, contaDaqui = daqui), s)
        tela.voltar()
    }
}

/** Corrige o hodômetro calculado (RF-25). */
class TelaHodometro(t: MainActivity, private val carro: Carro) : Tela(t) {
    override val temCampos = true
    override val semAbas = true
    private val o = Oficina(carro)
    private val km = Campo(t, "No painel do carro", Textos.numero(o.hodometroKm!!), TipoCampo.KM)

    override fun montar(): View = tela.run {
        coluna(18) {
            cheio(cabecalho("Hodômetro", "Cancelar"))
            cheio(km.view)
            cheio(texto("O app soma os km que o leitor mede em cada viagem. Viagens sem o leitor não entram. Se o número estiver diferente do painel do carro, corrija aqui.", 17f, Tema.CLARO))
            o.ultimaLeitura?.let { cheio(texto("Último valor informado: ${Textos.km(it.hodometroKm)}, em ${Textos.data(o.dia(it.tMs))}.", 16f, Tema.suave)) }
        }
    }

    override fun rodape(): View = tela.botao("Salvar", true) {
        val v = km.km
        if (v == null) km.marcar("Informe o hodômetro do carro")
        else {
            val salvar = { if (v != o.hodometroKm) Central.informarHodometro(carro.id, v); tela.voltar() }
            val agora = Servico(0, LocalDate.now(), v, false)
            val motivo = Manutencao.conferir(agora, o.servicos, o.momento(agora).copy(antesKm = 0.0)) // ele está lendo o painel agora
            if (motivo == null) salvar() else tela.avisar("Confira o hodômetro", "Você informou ${Textos.km(v)}. $motivo", "Salvar assim", "Corrigir") { salvar() }
        }
    }
}
