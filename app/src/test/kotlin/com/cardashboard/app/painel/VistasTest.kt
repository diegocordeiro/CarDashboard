package com.cardashboard.app.painel

import com.cardashboard.app.dados.Vista
import com.cardashboard.nucleo.contratos.ArExterno
import com.cardashboard.nucleo.contratos.EstadoMotor
import com.cardashboard.nucleo.contratos.OrigemMistura
import com.cardashboard.nucleo.contratos.Painel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VistasTest {
    private fun conteudo(ar: ArExterno) = Conteudo(Painel(EstadoMotor.ANDANDO, kmL = 10.0, ar = ar), 58.0, "Sem dados do carro")

    @Test fun `RF23 cartao blocos e widget mostram a temperatura externa`() {
        val c = conteudo(ArExterno(30.4, 27.0, 33.0, 28.6))
        assertEquals("Externa", Vista.AR.nome)
        assertEquals("30 °C lá fora", c.titulo(Vista.AR))
        assertEquals("máx. 33 °C na viagem", c.texto(Vista.AR))
        assertEquals(listOf("agora 30", "mínima 27", "máxima 33", "média 29"), c.blocos(Vista.AR).map { "${it.rotulo} ${it.numero}" })
        assertEquals("fora do carro", c.blocos(Vista.AR)[0].legenda)
        assertEquals("30° temperatura externa", c.resumo(Vista.AR).run { "$numero $unidade" })
        assertEquals(listOf("27° mínima", "33° máxima"), c.resumo(Vista.AR).valores.map { "${it.first} ${it.second}" })
        // A escala vai de 0 a 50 °C. Calor ou frio além dela não sai do desenho.
        for ((graus, nivel) in listOf(30.0 to 0.6f, 55.0 to 1f, -3.0 to 0f)) conteudo(ArExterno(graus)).run {
            assertEquals(nivel, medidorCartao(Vista.AR).nivel, 1e-6f); assertEquals(nivel, blocos(Vista.AR)[0].medidor!!.nivel, 1e-6f)
        }
    }

    @Test fun `RF11 RF15 a legenda da media do tanque diz quanto etanol ha nele`() {
        fun legenda(pct: Double, o: OrigemMistura) = Conteudo(Painel(EstadoMotor.ANDANDO, kmL = 10.0, etanolPct = pct, origemMistura = o), 58.0, "").blocos(Vista.TANQUE).single { it.rotulo == "média" }.legenda
        assertEquals("~34% de etanol", legenda(33.6, OrigemMistura.ESTIMATIVA)) // o til diz que é estimativa
        assertEquals("34% de etanol", legenda(33.6, OrigemMistura.CARRO))
        assertEquals("~100% de etanol", legenda(100.0, OrigemMistura.ESTIMATIVA))
        // Os outros blocos do tanque e as outras abas não mudam.
        val c = Conteudo(Painel(EstadoMotor.ANDANDO, kmL = 10.0, etanolPct = 34.0), 58.0, "")
        assertEquals(listOf("resta", "média", "rodou", "gastou"), c.blocos(Vista.TANQUE).map { it.rotulo })
        for (v in Vista.entries - Vista.TANQUE) c.blocos(v).forEach { assertFalse("$v", "etanol" in it.legenda) }
    }

    @Test fun `RF23 sem leitura mostra traco`() {
        val c = conteudo(ArExterno())
        assertEquals("Externa sem leitura", c.titulo(Vista.AR)); assertEquals("temperatura externa", c.texto(Vista.AR))
        assertEquals(listOf("–", "–", "–", "–"), c.blocos(Vista.AR).map { it.numero })
        assertEquals("–", c.resumo(Vista.AR).numero); assertEquals(listOf("–", "–"), c.resumo(Vista.AR).valores.map { it.first })
    }

    @Test fun `RF23 nenhum texto do carro fala do ar de admissao`() {
        for (ar in listOf(ArExterno(), ArExterno(30.0, 27.0, 33.0, 29.0))) for (v in Vista.entries) conteudo(ar).run {
            val textos = blocos(v).flatMap { listOf(it.rotulo, it.legenda) } + resumo(v).unidade + titulo(v) + texto(v) + v.nome
            textos.forEach { assertFalse("$v: $it", "admiss" in it) }
        }
    }
}
