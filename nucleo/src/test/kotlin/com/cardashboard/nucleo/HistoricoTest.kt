package com.cardashboard.nucleo

import com.cardashboard.nucleo.contratos.Abastecimento
import com.cardashboard.nucleo.contratos.Combustivel
import com.cardashboard.nucleo.contratos.Combustivel.*
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.trips.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class HistoricoTest {
    private val zona = ZoneId.of("America/Sao_Paulo")
    private fun ms(dia: Int, h: Int, m: Int) = ZonedDateTime.of(2026, 12, dia, h, m, 0, 0, zona).toInstant().toEpochMilli()
    private fun viagem(id: Long, dia: Int, h: Int, m: Int, min: Int, km: Double, litros: Double, custo: Double) =
        ViagemSalva(id, ms(dia, h, m) + min * 60_000L, Trip(km, litros, custo, ms(dia, h, m)))

    @Test fun `RF19 agrupa por dia de saida, do mais novo ao mais antigo`() {
        val virada = viagem(3, 29, 23, 50, 40, 20.0, 2.0, 12.0) // termina no dia 30
        val dias = Historico.porDia(listOf(viagem(1, 30, 7, 48, 33, 17.2, 2.0, 12.26), virada, viagem(2, 30, 18, 10, 42, 28.6, 2.6, 15.94)), zona)
        assertEquals(listOf(LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 29)), dias.map { it.dia })
        assertEquals(listOf(2L, 1L), dias[0].viagens.map { it.id })
        assertEquals(28.20, dias[0].total.custo, 1e-9)
        assertEquals(listOf(3L), dias[1].viagens.map { it.id })
    }

    @Test fun `RF06 media do mes e km totais por litros totais`() {
        val t = Historico.total(listOf(Trip(90.0, 6.0, 36.0), Trip(10.0, 2.0, 12.0)))
        assertEquals(12.5, t.mediaKmL!!, 1e-9) // e não (15 + 5) / 2 = 10
        assertEquals(48.0, t.custo, 1e-9)
    }

    @Test fun `RF19 registro sem inicio usa o fim`() {
        val v = ViagemSalva(1, ms(30, 8, 0), Trip(5.0, 0.5, 3.0, 0))
        assertEquals(LocalDate.of(2026, 12, 30), Historico.porDia(listOf(v), zona).single().dia)
    }

    @Test fun `RF07 viagem fica em andamento ate 30 min e depois aparece como encerrada`() {
        val a = Trip(12.4, 1.2, 7.36, ms(31, 8, 52)); val ultimo = ms(31, 9, 20)
        assertTrue(Historico.emAndamento(a, ultimo, ms(31, 9, 49)))
        assertNull(Historico.encerradaSemGravar(a, ultimo, ms(31, 9, 49)))
        assertFalse(Historico.emAndamento(a, ultimo, ms(31, 9, 51)))
        val v = Historico.encerradaSemGravar(a, ultimo, ms(31, 9, 51))!!
        assertEquals(ultimo, v.fimMs); assertEquals(a, v.trip)
    }

    @Test fun `RF07 trip vazio ou zerado nao aparece`() {
        for (t in listOf(Trip(), Trip(0.05, 0.1, 0.0, ms(31, 8, 0)))) {
            assertFalse(Historico.emAndamento(t, ms(31, 8, 1), ms(31, 8, 2)))
            assertNull(Historico.encerradaSemGravar(t, ms(31, 8, 1), ms(31, 12, 0)))
        }
        assertFalse(Historico.emAndamento(Trip(5.0, 1.0), null, ms(31, 8, 2)))
    }

    @Test fun `RF19 compara com o tanque em que a viagem comecou`() {
        val etanol = ViagemSalva(1, ms(15, 12, 0), Trip(352.0, 47.5, 214.75, ms(6, 12, 0)))
        val primeiro = ViagemSalva(2, ms(6, 12, 0), Trip(300.0, 30.0, 0.0, 0)) // antes do primeiro tanque cheio
        val atual = Trip(214.0, 22.8, 139.76, ms(27, 12, 0))
        val todos = listOf(etanol, primeiro)
        assertEquals(etanol.trip, Historico.tanqueDe(ms(6, 12, 0), todos, atual))
        assertEquals(primeiro.trip, Historico.tanqueDe(ms(6, 11, 59), todos, atual))
        assertEquals(atual, Historico.tanqueDe(ms(30, 8, 0), todos, atual))
        assertNull(Historico.tanqueDe(ms(20, 8, 0), todos, atual)) // trip B zerado à mão no meio
    }

    @Test fun `RF19 avalia com margem de 5 por cento`() {
        val tanque = Trip(1000.0, 100.0)
        fun av(kmL: Double) = Historico.comparar(Trip(kmL, 1.0), tanque)!!
        assertEquals(Avaliacao.ECONOMICA, av(10.5).avaliacao); assertEquals(5, av(10.5).diferencaPct)
        for (x in listOf(10.46, 10.4, 9.6, 9.54)) assertEquals("$x", Avaliacao.NA_MEDIA, av(x).avaliacao) // menos de 5%, mesmo quando arredonda para 5
        assertEquals(Avaliacao.GASTOU_MAIS, av(9.5).avaliacao); assertEquals(-5, av(9.5).diferencaPct)
        assertEquals(10.0, av(9.5).mediaTanqueKmL, 1e-9)
    }

    @Test fun `RF19 nao avalia sem base de comparacao`() {
        val v = Trip(28.6, 2.6)
        assertNull(Historico.comparar(v, null))
        assertNull(Historico.comparar(v, Trip(30.0, 2.8))) // o tanque é quase só esta viagem
        assertNull(Historico.comparar(Trip(0.0, 0.5), Trip(1000.0, 100.0)))
    }

    private fun amostras(n: Int, f: (Int) -> Pair<Double, Double>) = (1..n).map { i -> f(i).let { (km, l) -> Amostra(i * 15_000L, if (l > 0) km / l else 0.0, km, l) } }

    @Test fun `RF06 cada barra do grafico e km por litros do trecho`() {
        // 42 min dão barras de 3 min. Metade do 1º trecho parado: gasta sem andar.
        val a = amostras(168) { i -> if (i <= 6) 0.0 to 0.005 else 0.2 to 0.02 }
        val f = Historico.faixas(a, 0, 42 * 60_000L)!!
        assertEquals(3, f.minutos); assertEquals(14, f.kmL.size)
        assertEquals(6 * 0.2 / (6 * 0.005 + 6 * 0.02), f.kmL[0]!!, 1e-9)
        assertEquals(10.0, f.kmL[13]!!, 1e-9)
    }

    @Test fun `RF02 trecho sem dados fica vazio no grafico`() {
        val a = amostras(40) { 0.2 to 0.02 }.filter { it.tMs !in 180_001..300_000 }
        val f = Historico.faixas(a, 0, 10 * 60_000L)!!
        assertEquals(1, f.minutos)
        assertEquals(listOf(3, 4), f.kmL.indices.filter { f.kmL[it] == null })
    }

    @Test fun `RF19 grafico limita a 30 e aguenta viagem longa`() {
        val corte = Historico.faixas(amostras(8) { i -> if (i <= 4) 0.3 to 0.0 else 0.3 to 0.02 }, 0, 120_000)!!
        assertEquals(listOf(30.0, 15.0), corte.kmL)
        for (min in 2L..1200L) {
            val f = Historico.faixas(listOf(Amostra(1, 10.0, 0.1, 0.01), Amostra(min * 60_000, 10.0, 0.1, 0.01)), 0, min * 60_000)!!
            assertTrue("$min", f.kmL.size in 2..20)
        }
    }

    @Test fun `RF19 viagem antiga, sem km e litros por amostra, nao vira barras`() {
        assertNull(Historico.faixas(listOf(Amostra(1, 9.0, null, null), Amostra(20_000, 9.0, 0.1, 0.01)), 0, 60_000))
        assertNull(Historico.faixas(emptyList(), 0, 60_000))
        assertNull(Historico.faixas(amostras(4) { 0.2 to 0.02 }, 60_000, 60_000))
    }

    @Test fun `RNF12 nomes de dia e mes em portugues`() {
        val hoje = LocalDate.of(2026, 12, 31)
        assertEquals("Hoje, 31 de dezembro", Historico.nomeDoDia(hoje, hoje))
        assertEquals("Ontem, 30 de dezembro", Historico.nomeDoDia(hoje.minusDays(1), hoje))
        assertEquals("Terça, 29 de dezembro", Historico.nomeDoDia(LocalDate.of(2026, 12, 29), hoje))
        assertEquals("Quarta, 30 de dezembro", Historico.nomeDoDia(LocalDate.of(2026, 12, 30), null))
        assertEquals("Domingo, 1º de novembro", Historico.nomeDoDia(LocalDate.of(2026, 11, 1), hoje))
        assertEquals("Dezembro", Historico.nomeDoMes(YearMonth.of(2026, 12), YearMonth.of(2026, 12)))
        assertEquals("Dezembro de 2025", Historico.nomeDoMes(YearMonth.of(2025, 12), YearMonth.of(2026, 1)))
    }

    // Tanques

    private fun posto(dia: Int, litros: Double, c: Combustivel, preco: Double, encheu: Boolean = true) = Abastecimento(ms(dia, 12, 0), litros, c, preco, encheu, if (c == ETANOL) 100.0 else 32.0)
    private val gas1 = ViagemSalva(1, ms(6, 12, 0), Trip(412.0, 43.4, 261.70, ms(1, 12, 0)))
    private val eta = ViagemSalva(2, ms(15, 12, 0), Trip(352.0, 47.5, 214.75, ms(6, 12, 0)))
    private val gas2 = ViagemSalva(3, ms(27, 12, 0), Trip(436.0, 46.4, 273.20, ms(15, 12, 0)))
    private val emUso = Trip(214.0, 22.8, 139.76, ms(27, 12, 0))
    private val postos = listOf(posto(27, 46.4, GASOLINA, 6.19), posto(15, 47.5, GASOLINA, 6.19), posto(6, 44.0, ETANOL, 3.99), posto(1, 40.0, GASOLINA, 6.09))

    @Test fun `RF14 cada abastecimento fica no tanque que ele abriu`() {
        val t = Historico.tanques(listOf(gas2, eta, gas1), emUso, postos, ms(31, 9, 0))
        assertEquals(listOf(true, false, false, false), t.map { it.emUso })
        assertEquals(listOf(GASOLINA, GASOLINA, ETANOL, GASOLINA), t.map { it.combustivel })
        assertEquals(postos, t.flatMap { it.abastecimentos })
        assertEquals(emUso, t[0].viagem.trip)
    }

    @Test fun `RF14 nenhum abastecimento some quando o trip B e zerado a mao`() {
        val zerado = emUso.copy(inicioMs = ms(29, 8, 0))
        val t = Historico.tanques(listOf(gas2), zerado, postos.take(1) + posto(30, 10.0, ETANOL, 3.99, false), ms(31, 9, 0))
        assertEquals(2, t[0].abastecimentos.size)
        assertNull(t[0].combustivel) // misturou no meio
        assertEquals("Gasolina e etanol", t[0].nome)
        assertEquals("Tanque", t[1].nome) // sem abastecimento registrado
    }

    @Test fun `RF17 compara o custo de 100 km por combustivel`() {
        val c = Historico.custos(Historico.tanques(listOf(gas2, eta, gas1), emUso, postos, ms(31, 9, 0)), 58.0)
        assertEquals(listOf(ETANOL, GASOLINA), c.map { it.combustivel })
        assertEquals(61.01, c[0].por100Km, 0.005)
        assertEquals(63.08, c[1].por100Km, 0.005) // só tanques encerrados; o atual ainda pode mudar
    }

    @Test fun `RF17 fica fora da comparacao o tanque que nao representa o combustivel`() {
        fun fuels(vararg p: Abastecimento, tanque: Trip = eta.trip, capacidade: Double? = 58.0) = Historico.custos(Historico.tanques(listOf(eta.copy(trip = tanque)), emUso, p.toList(), ms(31, 9, 0)), capacidade)
        assertEquals(1, fuels(posto(6, 44.0, ETANOL, 3.99)).size)
        assertEquals(0, fuels(posto(6, 12.0, ETANOL, 3.99)).size) // só completou: a maior parte é de outro tanque
        assertEquals(0, fuels(posto(6, 12.0, ETANOL, 3.99), posto(8, 20.0, ETANOL, 3.99, false)).size) // parciais não mudam o que havia no começo
        assertEquals(0, fuels(posto(6, 44.0, ETANOL, 3.99), capacidade = null).size) // sem capacidade não dá para saber
        assertEquals(0, fuels(posto(6, 44.0, ETANOL, 3.99), posto(8, 20.0, GASOLINA, 6.19, false)).size)
        assertEquals(0, fuels().size)
        assertEquals(0, fuels(posto(6, 44.0, ETANOL, 3.99), tanque = eta.trip.copy(custo = 0.0)).size) // sem preço
    }

    @Test fun `RF17 tanque que comecou sem preco nao entra na comparacao`() {
        // 300 km antes do primeiro abastecimento, sem preço, e 200 km depois de um parcial: o custo por km sairia menor que o real.
        val t = ViagemSalva(1, ms(15, 12, 0), Trip(500.0, 60.0, 80.0, 0))
        val x = Historico.tanques(listOf(t), emUso, listOf(posto(10, 30.0, ETANOL, 4.0, false)), ms(31, 9, 0))
        assertEquals(0, Historico.custos(x, 55.0).size)
        assertNull(Historico.compararTanque(x[1], x, 55.0))
    }

    @Test fun `RF19 compara o tanque com os outros do mesmo combustivel`() {
        val t = Historico.tanques(listOf(gas2, eta, gas1), emUso, postos, ms(31, 9, 0))
        val c = Historico.compararTanque(t[1], t, 58.0)!!
        assertEquals((412 + 436 + 214) / (43.4 + 46.4 + 22.8), c.mediaTanqueKmL, 1e-9)
        assertEquals(Avaliacao.NA_MEDIA, c.avaliacao)
        assertNull(Historico.compararTanque(t[2], t, 58.0)) // único de etanol
    }

    @Test fun `RF06 consumo por dia do tanque e km por litros do dia`() {
        val v = listOf(viagem(1, 15, 18, 0, 30, 10.0, 1.0, 0.0), viagem(2, 15, 20, 0, 30, 20.0, 4.0, 0.0), viagem(3, 18, 8, 0, 30, 9.0, 1.0, 0.0))
        val d = Historico.porData(v, ms(15, 12, 0), ms(18, 12, 0), zona)!!
        assertEquals(1, d.dias); assertEquals(LocalDate.of(2026, 12, 15), d.primeiro)
        assertEquals(listOf(6.0, null, null, 9.0), d.kmL)
        assertNull(Historico.porData(v.take(2), ms(15, 12, 0), ms(18, 12, 0), zona)) // um dia só não é gráfico
    }

    @Test fun `RF19 tanque longo vira grafico por semana`() {
        val fim = ms(31, 12, 0); val inicio = fim - 59L * 86_400_000
        val v = listOf(viagem(1, 1, 8, 0, 30, 10.0, 1.0, 0.0), viagem(2, 30, 8, 0, 30, 9.0, 1.0, 0.0))
        val d = Historico.porData(v, inicio, fim, zona)!!
        assertEquals(7, d.dias); assertEquals(9, d.kmL.size)
        // Sem o início registrado, começa na primeira viagem.
        assertEquals(LocalDate.of(2026, 12, 1), Historico.porData(v, 0, fim, zona)!!.primeiro)
    }

    @Test fun `RNF12 periodo do tanque`() {
        val hoje = LocalDate.of(2026, 12, 31)
        fun p(a: LocalDate?, b: LocalDate, curto: Boolean) = Historico.periodo(a, b, hoje, curto)
        val d = LocalDate.of(2026, 12, 15)
        assertEquals("15 a 27 dez.", p(d, d.plusDays(12), true)); assertEquals("15 a 27 de dezembro", p(d, d.plusDays(12), false))
        assertEquals("24 nov. a 6 dez.", p(LocalDate.of(2026, 11, 24), LocalDate.of(2026, 12, 6), true))
        assertEquals("24 de novembro a 6 de dezembro", p(LocalDate.of(2026, 11, 24), LocalDate.of(2026, 12, 6), false))
        assertEquals("15 dez.", p(d, d, true)); assertEquals("Até 15 dez.", p(null, d, true))
        assertEquals("20 dez. a 3 jan. de 2025", p(LocalDate.of(2024, 12, 20), LocalDate.of(2025, 1, 3), true))
    }
}
