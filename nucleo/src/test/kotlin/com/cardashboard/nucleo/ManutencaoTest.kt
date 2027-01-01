package com.cardashboard.nucleo

import com.cardashboard.nucleo.contratos.LeituraHodometro
import com.cardashboard.nucleo.contratos.Peca
import com.cardashboard.nucleo.contratos.PlanoRevisao
import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.manutencao.*
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

/** Os exemplos são os dos mockups aprovados: em 17/07/2027, com 68.960 km. */
class ManutencaoTest {
    private val zona = ZoneId.of("America/Sao_Paulo")
    private fun d(s: String) = LocalDate.parse(s)
    private fun ms(s: String) = d(s).atTime(12, 0).atZone(zona).toInstant().toEpochMilli()
    private val hoje = d("2027-07-17")
    private val agora = 68_960.0
    private var ids = 0L

    private fun peca(nome: String, preco: Double = 10.0, qtd: Int = 1, km: Double? = null, meses: Int? = null, acompanhar: Boolean = true, nota: String? = null) = Peca(nome, qtd, preco, nota, acompanhar, km, meses)
    private fun servico(dia: String, km: Double, vararg p: Peca, revisao: Boolean = false, obra: Double = 0.0) = Servico(++ids, d(dia), km, revisao, obra, p.toList())
    private val oleo = peca("Óleo do motor", 52.90, 4, 10_000.0, 12)
    private val servicos = listOf(
        servico("2025-01-10", 39_830.0, oleo, revisao = true, obra = 386.40),
        servico("2025-08-09", 47_200.0, peca("Pneus", 590.0, 4, 45_000.0)),
        servico("2025-12-02", 50_210.0, oleo, revisao = true, obra = 400.40),
        servico("2026-11-14", 59_950.0, oleo, peca("Fluido de freio", 31.0, 2, meses = 24), revisao = true, obra = 383.40),
        servico("2027-01-17", 62_150.0, peca("Palhetas", 98.0, acompanhar = false)),
        servico("2027-03-06", 63_840.0, peca("Pastilhas dianteiras", 318.0, km = 30_000.0), obra = 160.0),
        servico("2027-05-22", 66_725.0, peca("Bateria", 689.0)),
    )
    private val plano = PlanoRevisao(10_000.0, 12, d("2026-12-26"), 61_320.0, false)

    /** Uma viagem por dia, com os km de cada mês dos mockups. */
    private val rodadas = listOf("2026-12" to 180.0, "2027-01" to 1180.0, "2027-02" to 960.0, "2027-03" to 1240.0, "2027-04" to 1050.0, "2027-05" to 1120.0, "2027-06" to 980.0, "2027-07" to 930.0).flatMap { (m, km) ->
        val de = if (m == "2026-12") 26 else 1; val ate = if (m == "2027-07") 17 else d("$m-01").lengthOfMonth()
        (de..ate).map { Rodada(d("$m-01").withDayOfMonth(it), (km / (ate - de + 1)).let { x -> Trip(x, x / 9.6, x * 0.64) }) }
    }

    // Hodômetro

    @Test fun `RF25 hodometro soma o que o app mediu desde o ultimo valor`() {
        val l = LeituraHodometro(ms("2026-12-26"), 61_320.0, 40.0)
        assertEquals(61_320.0, Manutencao.hodometro(l, 40.0)!!, 0.0)
        assertEquals(61_420.0, Manutencao.hodometro(l, 140.7)!!, 0.0) // km inteiros, como no painel
        assertEquals("um contador menor nunca faz o hodômetro voltar", 61_320.0, Manutencao.hodometro(l, 10.0)!!, 0.0)
        assertNull(Manutencao.hodometro(null, 140.0))
    }

    // O app mediu 40 km hoje, 50 ontem e 60 anteontem, que somam 7.640 desde o começo.
    private val agoraMs = ms("2027-07-17") + 6 * 3_600_000L
    private fun novo(dia: String, km: Double) = Servico(0, d(dia), km, false)
    private fun desde(dia: LocalDate) = listOf(hoje to 40.0, hoje.minusDays(1) to 50.0, hoje.minusDays(2) to 60.0, hoje.minusDays(60) to 7_490.0).filter { it.first >= dia }.sumOf { it.second }
    private fun momento(s: Servico, vararg l: LeituraHodometro) = Manutencao.momento(s, servicos + lancados, l.toList(), 7_640.0, agoraMs, zona, ::desde)
    private var lancados = emptyList<Servico>()
    /** Um hodômetro que hoje dá 68.960 km. */
    private val informado = LeituraHodometro(ms("2027-07-01"), 68_460.0, 7_140.0)

    @Test fun `RF25 so um servico de hoje que nao cabe nas viagens corrige o hodometro`() {
        val s = novo("2027-07-17", 69_010.0)
        fun leitura(km: Double) = s.copy(hodometroKm = km).let { Manutencao.leituraDe(it, momento(it, informado)) }
        assertEquals(LeituraHodometro(agoraMs, 69_010.0, 7_640.0, 0), leitura(69_010.0))
        assertNull(leitura(68_960.0))
        // A oficina anotou 68.930 km de manhã, e o carro já rodou 40 km hoje: o painel não está errado.
        assertNull(leitura(68_930.0))
        assertNotNull(leitura(68_900.0))
        assertNotNull("sem valor anterior, qualquer um serve", Manutencao.leituraDe(s, momento(s)))
        assertNull("mas não o de outro dia", s.copy(dia = hoje.minusDays(1)).let { Manutencao.leituraDe(it, momento(it)) })
    }

    @Test fun `RF25 um servico lancado depois mostra que o app esta atrasado`() {
        // Viagens sem o leitor: anteontem, a nota já marcava 69.400, e o app calcula 68.870 para aquele dia. Depois dele, mediu 90 km.
        val s = novo("2027-07-15", 69_400.0)
        assertEquals(LeituraHodometro(agoraMs, 69_490.0, 7_640.0, 0), Manutencao.leituraDe(s, momento(s, informado)))
        assertEquals("É mais que os 68.870 km que o app calcula para esse dia. Se estiver certo, o hodômetro do app também será corrigido.", Manutencao.conferir(s, servicos, momento(s, informado)))
        // Vale mesmo que hoje o app já marque mais que ele.
        val menor = s.copy(hodometroKm = 68_940.0); assertEquals(69_030.0, Manutencao.leituraDe(menor, momento(menor, informado))!!.hodometroKm, 0.0); assertNotNull(Manutencao.conferir(menor, servicos, momento(menor, informado)))
        for (km in listOf(68_895.0, 68_870.0, 68_780.0)) s.copy(hodometroKm = km).let { assertNull("$km", Manutencao.leituraDe(it, momento(it, informado))); assertNull(Manutencao.conferir(it, emptyList(), momento(it, informado))) }
        val falta = s.copy(hodometroKm = 6_880.0)
        assertNull("para menos, pode ser engano de quem digitou", Manutencao.leituraDe(falta, momento(falta, informado))); assertEquals("O app calcula 68.870 km para esse dia.", Manutencao.conferir(falta, emptyList(), momento(falta, informado)))
    }

    @Test fun `RF25 varios servicos lancados depois, em qualquer ordem, dao o mesmo hodometro`() {
        // Viagens sem o leitor antes dos dois. O mais novo é o que mais diz sobre hoje.
        val a = novo("2027-07-13", 69_000.0).copy(id = 101); val b = novo("2027-07-15", 69_400.0).copy(id = 102)
        for (ordem in listOf(listOf(a, b), listOf(b, a))) {
            val l = mutableListOf(informado); lancados = emptyList()
            for (s in ordem) { Manutencao.leituraDe(s, momento(s, *l.toTypedArray()))?.let { l += it }; lancados = lancados + s }
            assertEquals("${ordem.map { it.id }}", 69_490.0, Manutencao.hodometro(l.last(), 7_640.0)!!, 0.0)
        }
        lancados = listOf(a); val deA = LeituraHodometro(agoraMs, 69_150.0, 7_640.0, 101)
        assertEquals("É mais que os 69.060 km que o app calcula para esse dia. Se estiver certo, o hodômetro do app também será corrigido.", Manutencao.conferir(b, emptyList(), momento(b, informado, deA)))
    }

    @Test fun `RF25 o hodometro informado depois do servico vale mais que ele`() {
        val s = novo("2027-06-20", 68_700.0)
        assertNull("a conta desde o serviço não é melhor que o painel lido depois", Manutencao.leituraDe(s, momento(s, informado))); assertNull(Manutencao.conferir(s, emptyList(), momento(s, informado)))
        val impossivel = s.copy(hodometroKm = 69_100.0)
        assertEquals("É mais que os 68.960 km que o app calcula hoje. Se estiver certo, o hodômetro do app também será corrigido.", Manutencao.conferir(impossivel, emptyList(), momento(impossivel, informado)))
        assertEquals(69_250.0, Manutencao.leituraDe(impossivel, momento(impossivel, informado))!!.hodometroKm, 0.0)
    }

    @Test fun `RF25 corrigir um servico corrige so o que ele informou`() {
        // Anteontem ao meio-dia, com 7.530 km medidos, o serviço 7 informou 69.400. Hoje o app marca 69.510.
        val s = novo("2027-07-15", 69_400.0).copy(id = 7); val sua = LeituraHodometro(ms("2027-07-15"), 69_400.0, 7_530.0, 7)
        fun depois(x: Servico, vararg l: LeituraHodometro) = Manutencao.leituraDe(x, momento(x, *l)).let { n -> Manutencao.hodometro(n ?: l.lastOrNull { it.servico != x.id }, 7_640.0) }
        assertEquals("a leitura continua sendo a daquela hora", sua.copy(hodometroKm = 69_410.0), s.copy(hodometroKm = 69_410.0).let { Manutencao.leituraDe(it, momento(it, informado, sua)) })
        assertEquals(69_520.0, depois(s.copy(hodometroKm = 69_410.0), informado, sua)!!, 0.0)
        assertEquals("um valor que cabe nas viagens daquele dia não corrige nada", 68_960.0, depois(s.copy(hodometroKm = 68_840.0), informado, sua)!!, 0.0)
        assertEquals("mudar a data também não derruba o hodômetro", 69_550.0, depois(s.copy(dia = d("2027-07-14")), informado, sua)!!, 0.0)
        val corrigido = LeituraHodometro(agoraMs - 5, 69_600.0, 7_640.0)
        assertEquals("o motorista já corrigiu depois dele", 69_600.0, depois(s.copy(hodometroKm = 69_410.0), informado, sua, corrigido)!!, 0.0)
    }

    @Test fun `RF26 corrigir o hodometro do cadastro corrige o inicio da contagem`() {
        val p = PlanoRevisao(10_000.0, 12, hoje, 68_960.0, true)
        fun inicio(p: PlanoRevisao, antes: Double, novo: Double, rodou: Double = 0.0, dia: LocalDate = hoje) = Manutencao.corrigirInicio(p, antes, novo, rodou, dia)?.hodometroKm
        assertEquals("faltou um dígito, e o carro já rodou 10 km", 68_960.0, inicio(p.copy(hodometroKm = 6_896.0), 6_906.0, 68_970.0)!!, 0.0)
        // Dias depois, só um valor que não cabe nos km medidos desde o cadastro prova que ele estava errado.
        val depois = hoje.plusDays(9)
        assertEquals(68_960.0, inicio(p.copy(hodometroKm = 69_860.0), 70_300.0, 69_400.0, 440.0, depois)!!, 0.0)
        assertEquals("km inteiros, como no painel", 68_959.0, inicio(p.copy(hodometroKm = 69_860.0), 70_300.0, 69_400.0, 440.6, depois)!!, 0.0)
        assertNull("um maior pode ser de viagens sem o leitor", inicio(p, 69_000.0, 69_400.0, 40.0, depois))
        assertNull("um engano no meio do caminho, já corrigido, não mexe no começo", inicio(p, 700_000.0, 69_000.0, 40.0, depois))
        assertNull("o app mede um pouco a mais ou a menos que o painel", inicio(p, 78_960.0, 78_800.0, 10_000.0, depois))
        assertNull(inicio(p, 69_360.0, 69_330.0, 400.0, depois))
        assertNull(inicio(p, 6_906.0, 6_906.0))
    }

    @Test fun `RF24 sugere o hodometro de um dia passado`() {
        val h = HodometroNoTempo(listOf(LeituraHodometro(ms("2027-01-01"), 61_500.0, 180.0)), servicos, rodadas, agora, hoje, zona)
        assertEquals(agora, h.em(hoje)!!, 0.0); assertEquals(agora, h.em(hoje.plusDays(3))!!, 0.0)
        // Depois do último valor informado, desconta o que rodou desde então.
        val depois = rodadas.filter { it.dia > d("2027-07-10") }.sumOf { it.trip.km }
        assertEquals(agora - depois, h.em(d("2027-07-10"))!!, 1.0)
        // Antes dele, em linha reta entre os serviços conhecidos.
        val meio = h.em(d("2026-05-24"))!!
        assertTrue("$meio", meio in 54_900.0..55_300.0)
        assertEquals(59_950.0, h.em(d("2026-11-14"))!!, 1.0)
        assertNull("nada se sabe antes do primeiro serviço", h.em(d("2024-12-31")))
    }

    @Test fun `RF24 um hodometro digitado errado e corrigido nao entra na estimativa`() {
        fun l(dia: String, min: Int, km: Double) = LeituraHodometro(ms(dia) + min * 60_000L, km, 0.0)
        val certo = HodometroNoTempo(listOf(l("2027-07-01", 5, 68_020.0)), servicos, rodadas, agora, hoje, zona)
        // Alto ou baixo demais, corrigido no mesmo dia ou depois.
        for (erro in listOf(l("2027-07-01", 0, 86_020.0), l("2027-06-20", 0, 86_020.0), l("2027-07-01", 0, 6_802.0), l("2027-06-20", 0, 6_802.0), l("2027-06-30", 0, 680_200.0))) {
            val h = HodometroNoTempo(listOf(erro, l("2027-07-01", 5, 68_020.0)), servicos, rodadas, agora, hoje, zona)
            for (dia in listOf("2027-06-25", "2027-07-01", "2027-07-10", "2027-07-16")) assertEquals(dia, certo.em(d(dia))!!, h.em(d(dia))!!, 0.0)
        }
        assertTrue(certo.em(d("2027-07-10"))!! in 68_500.0..68_700.0)
        // Sem nenhum serviço que ajude a decidir, vale o que cabe em um dia de estrada.
        val so = HodometroNoTempo(listOf(l("2027-06-30", 0, 6_802.0), l("2027-07-01", 0, 68_020.0)), emptyList(), rodadas, agora, hoje, zona)
        assertTrue("${so.em(d("2027-06-30"))}", so.em(d("2027-06-30"))!! in 67_900.0..68_100.0)
    }

    @Test fun `RF24 hodometro sugerido nunca volta no tempo`() {
        val r = Random(7)
        repeat(200) {
            val ha = r.nextLong(0, 200)
            val s = List(r.nextInt(0, 6)) { Servico(it + 1L, hoje.minusDays(r.nextLong(ha + 1, 900)), 0.0, false) }.sortedBy { it.dia }.mapIndexed { i, x -> x.copy(hodometroKm = 30_000.0 + i * 5_000) }
            val informado = LeituraHodometro(hoje.minusDays(ha).atTime(9, 0).atZone(zona).toInstant().toEpochMilli(), 64_000.0, 0.0)
            val h = HodometroNoTempo(listOf(informado), s, rodadas, agora, hoje, zona)
            val valores = (0L..1000L).mapNotNull { h.em(hoje.minusDays(1000 - it)) }
            assertTrue("caso $it", valores.zipWithNext().all { (a, b) -> a <= b + 1 })
        }
    }

    @Test fun `RF24 pede para conferir hodometro fora de ordem`() {
        fun Manutencao.conferir(novo: Servico, outros: List<Servico>) = conferir(novo, outros, momento(novo, informado))
        val s = servico("2026-12-20", 59_000.0)
        assertEquals("É menos que os 59.950 km do serviço de 14/11/2026, que é anterior.", Manutencao.conferir(s, servicos))
        assertEquals("É mais que os 62.150 km do serviço de 17/01/2027, que é posterior.", Manutencao.conferir(s.copy(hodometroKm = 62_500.0), servicos))
        assertNull(Manutencao.conferir(s.copy(hodometroKm = 61_200.0), servicos))
        assertEquals("O app calcula 68.960 km hoje.", Manutencao.conferir(servico("2027-07-17", 86_960.0), servicos))
        assertNull(Manutencao.conferir(servico("2027-07-17", 69_500.0), servicos))
        assertNull("corrigir um serviço não o compara com ele mesmo", Manutencao.conferir(servicos[3].copy(hodometroKm = 60_100.0), servicos))
        // Um número a menos. O leitor pode medir um pouco a mais, e a oficina pode ter anotado antes das viagens de hoje.
        assertEquals("O app calcula 68.960 km hoje.", Manutencao.conferir(servico("2027-07-17", 6_896.0), emptyList())); assertNotNull(Manutencao.conferir(servico("2027-07-17", 68_690.0), emptyList()))
        assertNull(Manutencao.conferir(servico("2027-07-17", 68_880.0), emptyList()))
    }

    @Test fun `RF24 mostra quanto rodou a peca que esta saindo`() {
        val novo = Servico(0, hoje, 68_960.0, true)
        assertEquals(Substituida(9_010.0, atual = true), Manutencao.substitui("oleo do motor", novo, servicos))
        assertNull(Manutencao.substitui("Velas", novo, servicos))
        assertEquals("um serviço antigo tirou a peça que estava no carro na época", Substituida(790.0, atual = false), Manutencao.substitui("Óleo do motor", novo.copy(dia = d("2026-01-01"), hodometroKm = 51_000.0), servicos))
        assertEquals("ao corrigir, compara com a troca anterior", Substituida(9_740.0, atual = false), Manutencao.substitui("Óleo do motor", servicos[3], servicos))
    }

    // Revisão

    @Test fun `RF26 revisao vence no que vier primeiro`() {
        val ritmo = Manutencao.ritmoKmDia(rodadas, hoje)
        val p = Manutencao.proximaRevisao(plano, servicos, agora, hoje, ritmo)
        assertEquals(9_010.0, p.rodouKm, 0.0); assertEquals(990.0, p.faltamKm!!, 0.0); assertEquals(8, p.meses); assertEquals(d("2027-11-14"), p.vence)
        assertTrue(p.porKm); assertEquals(Etapa.PERTO, p.etapa); assertEquals("Faltam 990 km", Textos.falta(p))
        assertEquals("cada barra tem a cor do seu limite", listOf(Etapa.PERTO, Etapa.EM_DIA), listOf(p.etapaKm, p.etapaTempo))
        assertTrue("${p.provavel}", p.provavel!! in d("2027-08-05")..d("2027-08-14"))
        assertEquals("Aos 69.950 km ou em 14/11/2027", Textos.vencimento(p))
        // Quem roda pouco chega antes no prazo.
        val pouco = Manutencao.proximaRevisao(plano, servicos, 62_000.0, hoje, 8.0)
        assertFalse(pouco.porKm); assertEquals(d("2027-11-14"), pouco.provavel); assertEquals("Faltam 3 meses", Textos.falta(pouco)); assertEquals(Etapa.EM_DIA, pouco.etapa)
    }

    @Test fun `RF26 so km ou so tempo`() {
        val km = Manutencao.proximaRevisao(plano.copy(cadaMeses = null), servicos, 64_000.0, hoje, null)
        assertTrue(km.porKm); assertNull(km.provavel); assertEquals("Faltam 5.950 km", Textos.falta(km)); assertEquals("Aos 69.950 km", Textos.vencimento(km))
        val tempo = Manutencao.proximaRevisao(plano.copy(cadaKm = null), servicos, 99_999.0, d("2027-10-20"), 50.0)
        assertFalse(tempo.porKm); assertEquals(Etapa.PERTO, tempo.etapa); assertEquals("Faltam 25 dias", Textos.falta(tempo)); assertEquals("Em 14/11/2027", Textos.vencimento(tempo))
    }

    @Test fun `RF26 a data e a do limite que chega primeiro`() {
        // Faltam 900 km, mas a 3 km por dia o prazo termina antes. O destaque é o do limite que já está perto.
        val p = Manutencao.proximaRevisao(plano, servicos, 69_050.0, d("2027-04-20"), 3.0)
        assertEquals(Etapa.PERTO, p.etapa); assertTrue(p.porKm); assertEquals("Faltam 900 km", Textos.falta(p)); assertEquals(d("2027-11-14"), p.provavel); assertFalse(p.provavelPorKm); assertEquals("O prazo de 12 meses termina antes, em 14/11/2027", Textos.detalhe(p))
        assertEquals("Revisão em 900 km", Textos.tituloAviso(ItemAviso("revisao:x", "Revisão", p)))
        // Ao contrário: o prazo está perto e os km ainda não.
        val t = Manutencao.proximaRevisao(plano, servicos, 68_000.0, d("2027-10-20"), 100.0)
        assertFalse(t.porKm); assertEquals("Faltam 25 dias", Textos.falta(t)); assertEquals(d("2027-11-09"), t.provavel); assertTrue(t.provavelPorKm); assertEquals("No seu ritmo, os km chegam antes, por volta de 9 de novembro", Textos.detalhe(t))
        assertEquals("sem ritmo, não há como dizer o que vem antes", "O prazo de 12 meses termina em 14/11/2027", Textos.detalhe(Manutencao.proximaRevisao(plano, servicos, 69_050.0, d("2027-04-20"), null)))
    }

    @Test fun `RF26 contagem parte do hodometro da revisao mesmo se o app estiver atrasado`() {
        val p = Manutencao.proximaRevisao(plano, servicos + servico("2027-07-16", 69_400.0, revisao = true), agora, hoje, null)
        assertEquals(0.0, p.rodouKm, 0.0); assertEquals("Aos 79.400 km ou em 16/07/2028", Textos.vencimento(p))
    }

    @Test fun `RF26 contagem comeca no cadastro quando a ultima revisao nao foi informada`() {
        val p = plano.copy(contaDaqui = true)
        fun desde(vararg s: Servico) = Manutencao.proximaRevisao(p, s.toList(), agora, hoje, null).desde
        assertEquals(p.dia, desde())
        assertEquals("uma revisão antiga registrada depois não muda a contagem", p.dia, desde(servicos[2]))
        assertEquals(d("2027-06-01"), desde(servicos[2], servico("2027-06-01", 67_800.0, revisao = true)))
        // Com a última informada, vale a mais recente registrada, mesmo antes do cadastro.
        assertEquals(d("2026-11-14"), Manutencao.proximaRevisao(plano, servicos, agora, hoje, null).desde)
        assertEquals("sem nenhuma revisão registrada, sobra o cadastro", plano.dia, Manutencao.proximaRevisao(plano, emptyList(), agora, hoje, null).desde)
    }

    @Test fun `RF26 ritmo precisa de sete dias e de uso`() {
        assertEquals(1120.0 / 31 * 12 / 60 + (980 + 930) / 60.0, Manutencao.ritmoKmDia(rodadas, hoje)!!, 0.7)
        assertNull(Manutencao.ritmoKmDia(emptyList(), hoje))
        assertNull(Manutencao.ritmoKmDia(listOf(Rodada(hoje.minusDays(5), Trip(300.0))), hoje))
        assertEquals(300.0 / 7, Manutencao.ritmoKmDia(listOf(Rodada(hoje.minusDays(6), Trip(300.0))), hoje)!!, 1e-9)
        assertNull("carro parado", Manutencao.ritmoKmDia(listOf(Rodada(hoje.minusDays(50), Trip(20.0))), hoje))
    }

    @Test fun `RF26 textos na virada do limite`() {
        fun km(rodou: Double) = Prazo(d("2027-01-01"), 0.0, hoje, rodou, 10_000.0, null)
        assertEquals(listOf("Faltam 2 km", "Falta 1 km", "Chegou a hora", "Passou 120 km"), listOf(9_998.0, 9_999.0, 10_000.0, 10_120.0).map { Textos.falta(km(it)) })
        assertEquals(listOf(Etapa.EM_DIA, Etapa.PERTO, Etapa.PASSOU), listOf(8_999.0, 9_000.0, 10_000.0).map { km(it).etapa })
        fun tempo(dia: String) = Prazo(d("2026-07-17"), 0.0, d(dia), 0.0, null, 12)
        assertEquals(listOf("Faltam 2 dias", "Falta 1 dia", "Vence hoje", "Venceu há 1 dia", "Venceu há 3 dias"), listOf("2027-07-15", "2027-07-16", "2027-07-17", "2027-07-18", "2027-07-20").map { Textos.falta(tempo(it)) })
        assertEquals(listOf(Etapa.EM_DIA, Etapa.PERTO, Etapa.PERTO, Etapa.PASSOU), listOf("2027-06-16", "2027-06-17", "2027-07-17", "2027-07-18").map { tempo(it).etapa })
        assertEquals(listOf("Faltam 2 meses", "Faltam 60 dias"), listOf("2027-05-17", "2027-05-18").map { Textos.falta(tempo(it)) })
        assertEquals("dois meses de 31 dias seguidos não viram \"1 meses\"", "Faltam 61 dias", Textos.falta(Prazo(d("2026-08-31"), 0.0, d("2027-07-01"), 0.0, null, 12)))
    }

    // Desgaste

    @Test fun `RF27 pecas acompanhadas da mais perto do limite para a mais longe`() {
        val l = Manutencao.desgaste(servicos, agora, hoje)
        assertEquals(listOf("Óleo do motor", "Pneus", "Fluido de freio", "Pastilhas dianteiras", "Bateria"), l.map { it.peca.nome })
        assertEquals(listOf(9_010.0, 21_760.0, 9_010.0, 5_120.0, 2_235.0), l.map { it.prazo.rodouKm })
        assertEquals(listOf("Faltam 990 km", "Faltam 23.240 km", "Vale até nov. de 2028", "Faltam 24.880 km", "Só acompanhando"), l.map { Textos.situacao(it.prazo) })
    }

    @Test fun `RF27 a mesma peca com outra grafia encerra a anterior`() {
        val nova = servico("2027-07-17", 68_960.0, peca("oleo  do MOTOR ", km = 8_000.0))
        val l = Manutencao.desgaste(servicos + nova, agora, hoje)
        assertEquals(1, l.count { Manutencao.chave(it.peca.nome) == "oleo do motor" }); assertEquals(0.0, l.first { it.servico == nova }.prazo.rodouKm, 0.0)
        // Sem acompanhar na última troca, sai da lista.
        assertFalse(Manutencao.desgaste(servicos + servico("2027-07-17", 68_960.0, peca("Óleo do motor", acompanhar = false)), agora, hoje).any { it.peca.nome.startsWith("Óleo") })
    }

    @Test fun `RF27 mostra quanto durou cada troca`() {
        val t = Manutencao.trocas("óleo do motor", servicos.shuffled(Random(3)), agora, hoje)
        assertEquals(listOf(9_010.0, 9_740.0, 10_380.0), t.map { it.km }); assertEquals(listOf(8, 11, 10), t.map { it.meses }); assertEquals(listOf(true, false, false), t.map { it.emUso })
    }

    @Test fun `RF24 sugestoes comecam pelo que ja foi usado e trazem o ultimo preco sem a nota`() {
        val s = servicos + servico("2027-07-01", 68_400.0, peca("Óleo do motor", 54.90, 4, 10_000.0, 12, nota = "a.jpg"))
        assertEquals(listOf("Óleo do motor", "Bateria", "Pastilhas dianteiras"), Manutencao.sugestoes(s, "").take(3))
        assertEquals(listOf("Óleo do motor", "Filtro de óleo"), Manutencao.sugestoes(s, "OLEO"))
        assertEquals(peca("Óleo do motor", 54.90, 4, 10_000.0, 12), Manutencao.ultimaPeca("oleo do motor", s)); assertNull(Manutencao.ultimaPeca("Vela", s))
    }

    @Test fun `RF24 titulo do servico`() {
        assertEquals("Revisão", Manutencao.titulo(servicos[3])); assertEquals("Bateria", Manutencao.titulo(servicos[6]))
        assertEquals("Mão de obra", Manutencao.titulo(servico("2027-01-01", 1.0, obra = 50.0))); assertEquals("Pneus (4)", Manutencao.titulo(servicos[1]))
        assertEquals("Pastilhas e fluido de freio", Manutencao.titulo(servico("2027-01-01", 1.0, peca("Pastilhas"), peca("Fluido de freio"))))
        assertEquals("Pastilhas e mais 2", Manutencao.titulo(servico("2027-01-01", 1.0, peca("Pastilhas"), peca("B"), peca("C"))))
    }

    // Avisos

    private fun itens(km: Double, dia: LocalDate = hoje, s: List<Servico> = servicos, ritmo: Double? = 37.0) = Avisos.itens(plano, s, km, dia, ritmo)

    @Test fun `RF28 avisa mil km antes, uma vez, e de novo ao passar`() {
        assertNull(Avisos.novo(itens(68_949.0), emptyMap()))
        val a = Avisos.novo(itens(68_960.0), Avisos.etapas(itens(68_949.0)))!!
        assertEquals("Revisão em 990 km", a.titulo); assertEquals("Óleo do motor também está na hora. No seu ritmo, por volta de 13 de agosto.", a.texto)
        val avisadas = Avisos.etapas(itens(68_960.0))
        assertNull(Avisos.novo(itens(69_400.0), avisadas))
        val b = Avisos.novo(itens(70_070.0), avisadas)!!
        assertEquals("Revisão: 120 km além do limite", b.titulo); assertEquals("Rodou 10.120 de 10.000 km. Óleo do motor também está na hora.", b.texto)
        assertNull(Avisos.novo(itens(75_000.0), Avisos.etapas(itens(70_070.0))))
    }

    @Test fun `RF28 avisa trinta dias antes do prazo`() {
        val s = listOf(servicos[3], servico("2028-10-01", 85_000.0, oleo, revisao = true))
        assertNull(Avisos.novo(itens(86_000.0, d("2028-10-14"), s), emptyMap()))
        val a = Avisos.novo(itens(86_000.0, d("2028-10-15"), s), emptyMap())!!
        assertEquals("Fluido de freio vence em 30 dias", a.titulo); assertEquals("O prazo de 24 meses termina em 14/11/2028.", a.texto)
        val b = Avisos.novo(itens(86_000.0, d("2028-11-17"), s), mapOf("fluido de freio:2026-11-14:59950" to Etapa.PERTO))!!
        assertEquals("Fluido de freio: prazo vencido há 3 dias", b.titulo); assertEquals("O prazo de 24 meses terminou em 14/11/2028.", b.texto)
    }

    @Test fun `RF28 frases como nos desenhos aprovados`() {
        fun titulo(chave: String, nome: String, p: Prazo) = Textos.tituloAviso(ItemAviso(chave, nome, p))
        assertEquals("Óleo do motor: 120 km além da troca", titulo("oleo do motor:x", "Óleo do motor", Prazo(hoje, 0.0, hoje, 10_120.0, 10_000.0, null)))
        assertEquals("Óleo do motor vence hoje", titulo("oleo do motor:x", "Óleo do motor", Prazo(d("2026-07-17"), 0.0, hoje, 0.0, null, 12)))
        val varios = listOf("Revisão", "Óleo do motor", "Pneus").map { ItemAviso(it, it, Prazo(hoje, 0.0, hoje, 9_500.0, 10_000.0, null)) }
        assertEquals("Óleo do motor e pneus também estão na hora.", Avisos.novo(varios, emptyMap())!!.texto)
    }

    @Test fun `RF28 trocar a peca recomeca os avisos`() {
        val avisadas = Avisos.etapas(itens(70_070.0))
        val novo = servicos + servico("2027-08-20", 70_100.0, oleo, revisao = true)
        assertNull(Avisos.novo(itens(70_200.0, d("2027-08-21"), novo), avisadas))
        assertEquals("Revisão em 900 km", Avisos.novo(itens(79_200.0, d("2028-04-20"), novo), avisadas)!!.titulo)
    }

    @Test fun `RF28 limite curto nao avisa logo depois da troca`() {
        fun etapa(rodou: Double) = Prazo(d("2027-07-01"), 0.0, hoje, rodou, 1_500.0, null).etapa
        assertEquals(Etapa.EM_DIA, etapa(500.0)); assertEquals(Etapa.EM_DIA, etapa(749.0)); assertEquals(Etapa.PERTO, etapa(750.0))
        assertEquals(Etapa.EM_DIA, Prazo(hoje, 0.0, hoje, 0.0, null, 1).etapa)
    }

    @Test fun `RF28 aumentar o limite permite avisar de novo`() {
        val perto = Avisos.etapas(itens(68_960.0))
        fun comPlano(km: Double, agora: Double) = Avisos.itens(plano.copy(cadaKm = km), servicos.filter { it.pecas.none { p -> p.nome.startsWith("Óleo") } || it.revisao }.map { it.copy(pecas = emptyList()) }, agora, hoje, null)
        val depois = Avisos.etapas(comPlano(15_000.0, 69_000.0))
        assertEquals(Etapa.EM_DIA, depois.getValue("revisao:2026-11-14")); assertEquals(Etapa.PERTO, perto.getValue("revisao:2026-11-14"))
        assertEquals("Revisão em 950 km", Avisos.novo(comPlano(15_000.0, 74_000.0), depois)!!.titulo)
    }

    // Custos

    @Test fun `RF29 mes, ano e faixa de km somam o mesmo`() {
        val c = Custos(rodadas, servicos)
        val h = HodometroNoTempo(listOf(LeituraHodometro(ms("2027-01-01"), 61_500.0, 180.0)), servicos, rodadas, agora, hoje, zona)
        val meses = c.anos.flatMap { c.meses(it) }; val anos = c.porAno(); val faixas = c.porFaixa(h::em)
        for (l in listOf(meses, anos, faixas)) {
            assertEquals(7_640.0, l.sumOf { it.rodado.km }, 1e-6); assertEquals(7_640 * 0.64, l.sumOf { it.combustivel }, 1e-6); assertEquals(servicos.sumOf { it.custo }, l.sumOf { it.manutencao }, 1e-6)
        }
        assertEquals(listOf("Julho", "Junho", "Maio", "Abril", "Março", "Fevereiro", "Janeiro"), c.meses(2027).map { it.nome })
        assertEquals(listOf("2027", "2026", "2025"), anos.map { it.nome }); assertEquals(listOf("60–70 mil", "50–60 mil", "40–50 mil", "30–40 mil"), faixas.map { it.nome })
    }

    @Test fun `RF29 custo por km junta combustivel e manutencao`() {
        val c = Custos(rodadas, servicos)
        val maio = c.meses(2027).first { it.nome == "Maio" }
        assertEquals((1120 * 0.64 + 689) / 1120, maio.porKm!!, 1e-9); assertEquals(listOf("Bateria"), maio.servicos.map { Manutencao.titulo(it) })
        val m = c.medido()
        assertEquals("Desde 26/12/2026", m.nome); assertEquals(1_265.0, m.manutencao, 1e-9); assertEquals(0.64 + 1_265 / 7_640.0, m.porKm!!, 1e-9)
        assertEquals("a soma dos anos só difere pelo que veio antes do app", servicos.sumOf { it.custo } - m.manutencao, servicos.filter { it.dia < d("2026-12-26") }.sumOf { it.custo }, 1e-9)
    }

    @Test fun `RF29 sem R$ por km quando ele ficaria errado`() {
        val c = Custos(rodadas, servicos)
        val (a27, a26, a25) = c.porAno()
        assertNotNull(a27.porKm); assertNull(a26.porKm); assertNull(a25.porKm)
        assertEquals("combustível desde 26/12", a26.semPorKm); assertEquals("só manutenção", a25.semPorKm)
        val semPreco = Custos(listOf(Rodada(hoje, Trip(100.0, 10.0, 0.0, 0, 100.0))), listOf(servico("2027-07-17", 1.0, obra = 90.0))).meses(2027).single()
        assertEquals("sem preço do combustível", semPreco.semPorKm); assertNull(semPreco.porKm)
        // Os km de antes do primeiro preço não baixam o custo do combustível.
        val parte = Custos(listOf(Rodada(hoje, Trip(400.0, 40.0, 60.0, 0, 300.0))), listOf(servico("2027-07-17", 1.0, obra = 40.0))).meses(2027).single()
        assertEquals(0.6 + 0.1, parte.porKm!!, 1e-9)
    }

    @Test fun `RF29 sem dados nao quebra`() {
        val c = Custos(emptyList(), emptyList())
        assertTrue(c.anos.isEmpty()); assertTrue(c.porAno().isEmpty()); assertNull(c.primeiroDia); assertEquals(0.0, c.medido().total, 0.0)
        val so = Custos(emptyList(), servicos); assertEquals(3, so.porAno().size); assertTrue(so.porAno().all { it.semPorKm == "só manutenção" })
    }

    // Digitação

    @Test fun `RF24 entende o que o motorista digita`() {
        for (s in listOf("68.960", "68960", "68 960 km")) assertEquals(68_960.0, Entrada.km(s)!!, 0.0)
        assertNull(Entrada.km("")); assertNull(Entrada.km("km")); assertNull(Entrada.km("123456789"))
        for ((s, v) in mapOf("54,90" to 54.9, "54.90" to 54.9, "54" to 54.0, "1.234,56" to 1234.56, "1234,5" to 1234.5, "2.360" to 2360.0, "R$ 12,00" to 12.0, "0" to 0.0, "1.234.567,89" to 1_234_567.89)) assertEquals(s, v, Entrada.reais(s)!!, 1e-9)
        for (s in listOf("", "abc", "1,2,3", "-5", "12,345", ",5")) assertNull(s, Entrada.reais(s))
    }
}
