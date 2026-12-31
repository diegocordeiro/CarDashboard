package com.cardashboard.app

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.cardashboard.app.dados.AbastecimentoSalvo
import com.cardashboard.app.dados.Banco
import com.cardashboard.app.dados.Config
import com.cardashboard.app.dados.Notas
import com.cardashboard.app.servico.Backup
import com.cardashboard.app.servico.Diario
import com.cardashboard.app.servico.Rotina
import com.cardashboard.nucleo.contratos.Abastecimento
import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.contratos.Leitura
import com.cardashboard.nucleo.contratos.LeituraHodometro
import com.cardashboard.nucleo.contratos.Painel
import com.cardashboard.nucleo.contratos.PlanoRevisao
import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.contratos.TipoTrip
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.manutencao.Manutencao
import com.cardashboard.nucleo.obd.Relatorio
import com.cardashboard.nucleo.trips.AbastecimentoProcessado
import com.cardashboard.nucleo.trips.EstadoCarro
import com.cardashboard.nucleo.trips.MotorConsumo
import java.util.concurrent.CopyOnWriteArraySet

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Diario.iniciar(this)
        Backup.concluirTroca(this) // antes de abrir o banco: uma restauração interrompida termina aqui
        Central.iniciar(this)
        Rotina.agendar(this)
    }
}

enum class Conexao(val texto: String) {
    DESCONECTADO("Leitor desconectado"), PROCURANDO("Procurando o leitor"), CONECTADO("Leitor conectado"),
    ESPERA("Motor desligado"), SIMULACAO("Simulação");

    /** O que dizer no lugar do consumo: o motivo, quando se sabe qual é. */
    val semDados get() = if (this == CONECTADO || this == SIMULACAO) "Sem dados do carro" else texto
}

/** Ponto único entre a coleta, as telas e o carro. Tudo que muda o motor de cálculo passa pela [trava]. */
object Central {
    private val trava = Any()
    private val principal = Handler(Looper.getMainLooper())
    private val ouvintes = CopyOnWriteArraySet<() -> Unit>()

    @Volatile lateinit var banco: Banco; private set
    @Volatile lateinit var config: Config; private set
    @Volatile private lateinit var motor: MotorConsumo

    @Volatile var conexao = Conexao.DESCONECTADO; private set
    @Volatile var aviso: String? = null; private set
    @Volatile var simulando = false; private set

    // Teste de sensores, executado pelo serviço, que é o dono da conexão.
    @Volatile var testePedido = false
    @Volatile var testeProgresso: Int? = null
    @Volatile var relatorio: Relatorio? = null

    private var salvoMs = 0L
    private var amostraMs = 0L
    private var amostraBase = Trip()
    /** O último hodômetro informado para o carro em uso. */
    @Volatile private var hodometro: LeituraHodometro? = null

    val painel: Painel get() = motor.painel
    val carro: Carro get() = motor.carro
    val tanque get() = motor.estado.tanque
    val ultimoMotorMs: Long? get() = motor.estado.ultimoMotorMs
    /** Km medidos desde a instalação. Nenhum botão zera. */
    val rodadoKm: Double get() = motor.estado.rodado.km
    /** Km no painel do carro, ou nulo até o motorista informar (RF-25). */
    val hodometroKm: Double? get() = Manutencao.hodometro(hodometro, rodadoKm)

    fun iniciar(ctx: Context) {
        banco = Banco(ctx.applicationContext)
        config = Config(ctx.applicationContext)
        if (banco.carros().isEmpty()) config.carroAtivo = banco.salvarCarro(Carro(nome = "ix35", cilindradaL = 2.0))
        val carros = banco.carros()
        abrir(carros.firstOrNull { it.id == config.carroAtivo } ?: carros.firstOrNull { it.nome != CARRO_SIMULADO } ?: carros.first())
    }

    fun ouvir(f: () -> Unit) { ouvintes += f }
    fun pararDeOuvir(f: () -> Unit) { ouvintes -= f }
    fun avisarMudanca() { principal.post { ouvintes.forEach { it() } } }

    fun mudarConexao(c: Conexao, texto: String? = null) {
        conexao = c; aviso = texto
        if (c == Conexao.DESCONECTADO || c == Conexao.PROCURANDO || c == Conexao.ESPERA) synchronized(trava) { motor.atualizarPainel(semDados = true) }
        avisarMudanca()
    }

    // Carros (RF-21)

    private fun abrir(c: Carro) {
        val inicial = EstadoCarro().let { it.copy(tanque = it.tanque.copy(etanolFracao = config.etanolComum / 100.0)) }
        motor = MotorConsumo(c, banco.estado(c.id) ?: inicial).also { it.atualizarPainel(semDados = true) }
        amostraBase = motor.estado.geral
        hodometro = banco.manutencao.leituras(c.id).lastOrNull()
        if (!simulando) config.carroAtivo = c.id
    }

    fun trocarCarro(id: Long) = synchronized(trava) {
        if (id == motor.carro.id) return
        val novo = banco.carros().firstOrNull { it.id == id } ?: return
        gravar(); abrir(novo); avisarMudanca()
    }

    fun salvarCarro(c: Carro): Long = synchronized(trava) {
        val id = banco.salvarCarro(c)
        if (id == motor.carro.id) { motor.carro = c.copy(id = id); motor.atualizarPainel() }
        avisarMudanca()
        id
    }

    fun excluirCarro(id: Long): Boolean = synchronized(trava) {
        // Nunca o carro da simulação: ele receberia dados reais.
        val outro = banco.carros().firstOrNull { it.id != id && it.nome != CARRO_SIMULADO } ?: return false
        if (id == motor.carro.id) abrir(outro)
        banco.excluirCarro(id); avisarMudanca()
        true
    }

    /** A simulação usa um carro próprio, para nunca misturar dados falsos com os reais. */
    fun simular(ligar: Boolean) = synchronized(trava) {
        if (ligar == simulando) return
        gravar()
        if (ligar) {
            simulando = true
            val c = banco.carros().firstOrNull { it.nome == CARRO_SIMULADO }
                ?: Carro(nome = CARRO_SIMULADO, tanqueL = 55.0).let { it.copy(id = banco.salvarCarro(it)) }
            abrir(c)
        } else {
            val carros = banco.carros()
            val volta = carros.firstOrNull { it.id == config.carroAtivo && it.nome != CARRO_SIMULADO } ?: carros.first { it.nome != CARRO_SIMULADO }
            simulando = false
            abrir(volta)
        }
        avisarMudanca()
    }

    // Dados do carro

    /** [simulada] evita que uma leitura falsa atrasada entre no carro real ao desligar a simulação, e o contrário. */
    fun processar(l: Leitura, simulada: Boolean) = synchronized(trava) {
        if (simulada != simulando) return
        val r = motor.processar(l)
        val id = motor.carro.id
        r.viagem?.let {
            banco.salvarViagem(id, "A", it.trip, it.fimMs)
            amostraMs = l.tMs; amostraBase = motor.estado.geral // o fim da viagem anterior não entra no gráfico desta
        }
        if (l.tMs - amostraMs >= 15_000) {
            val d = motor.estado.geral - amostraBase
            if (d.litros > 0 || d.km > 0) banco.salvarAmostra(id, l.tMs, d)
            amostraMs = l.tMs; amostraBase = motor.estado.geral
        }
        if (r.viagem != null || l.tMs - salvoMs >= 10_000) { gravar(); salvoMs = l.tMs }
        avisarMudanca()
    }

    fun gravar() = synchronized(trava) { banco.salvarEstado(motor.carro.id, motor.estado) }

    fun zerar(t: TipoTrip): () -> Unit = synchronized(trava) {
        val referencia = motor.estado.temReferencia
        val era = motor.zerar(t, System.currentTimeMillis())
        amostraBase = motor.estado.geral
        gravar(); avisarMudanca()
        val dono = motor.carro.id
        return {
            synchronized(trava) {
                if (motor.carro.id == dono) { motor.desfazerZerar(t, era, referencia); amostraBase = motor.estado.geral; gravar(); avisarMudanca() }
            }
        }
    }

    fun abastecer(a: Abastecimento): AbastecimentoProcessado = synchronized(trava) {
        val antes = motor.estado
        val r = motor.abastecer(a)
        banco.deUmaVez {
            banco.salvarAbastecimento(motor.carro.id, a, antes)
            guardarTanque(r, a)
            gravar()
        }
        avisarMudanca()
        r
    }

    /** Corrige ou exclui (novo nulo) o último abastecimento e refaz os litros e o custo do que rodou depois dele (RF-14). */
    fun corrigirAbastecimento(s: AbastecimentoSalvo, novo: Abastecimento?): AbastecimentoProcessado? = synchronized(trava) {
        val antes = s.antes ?: return null
        val id = motor.carro.id
        val c = motor.corrigirAbastecimento(antes, novo, s.dados.tMs, banco.viagensDepois(id, s.dados.tMs))
        amostraBase = motor.estado.geral
        banco.deUmaVez {
            c.viagens.forEach(banco::atualizarViagem)
            if (c.fatorLitros != 1.0) banco.corrigirAmostras(id, s.dados.tMs, c.fatorLitros)
            banco.excluirTanque(id, s.dados.tMs)
            if (novo == null) banco.excluirAbastecimento(s.id)
            else { banco.atualizarAbastecimento(s.id, novo); c.processado?.let { guardarTanque(it, novo) } }
            gravar()
        }
        avisarMudanca()
        c.processado
    }

    private fun guardarTanque(r: AbastecimentoProcessado, a: Abastecimento) {
        r.tanqueEncerrado?.takeIf { it.km >= 0.1 }?.let { banco.salvarViagem(motor.carro.id, "B", it, a.tMs) }
    }

    // Manutenção (RF-24 a RF-26). Serve também para um carro que não está em uso.

    private fun rodadoKm(carro: Long) = if (carro == motor.carro.id) rodadoKm else banco.estado(carro)?.rodado?.km ?: 0.0

    private fun mudarManutencao(carro: Long, f: () -> Unit) = synchronized(trava) {
        banco.deUmaVez { f(); if (carro == motor.carro.id) gravar() } // o hodômetro só vale junto com o contador do mesmo instante
        if (carro == motor.carro.id) hodometro = banco.manutencao.leituras(carro).lastOrNull()
        avisarMudanca()
    }

    fun informarHodometro(carro: Long, km: Double) = mudarManutencao(carro) { banco.manutencao.informar(carro, LeituraHodometro(System.currentTimeMillis(), km, rodadoKm(carro))) }

    /** Guarda o intervalo da revisão. [ultima] é a última revisão, que entra na lista de serviços para ser completada depois. */
    fun salvarPlano(carro: Long, p: PlanoRevisao, ultima: Servico? = null) = mudarManutencao(carro) {
        banco.manutencao.salvarPlano(carro, p)
        if (ultima != null) banco.manutencao.salvarServico(carro, ultima, null)
    }

    fun salvarServico(o: Oficina, s: Servico) = mudarManutencao(o.carro.id) {
        banco.manutencao.salvarServico(o.carro.id, s, Manutencao.leituraDe(s, o.hoje, System.currentTimeMillis(), rodadoKm(o.carro.id), o.hodometroKm, o.rodouHojeKm))
    }

    fun excluirServico(carro: Long, id: Long) = mudarManutencao(carro) { banco.manutencao.excluirServico(id) }

    /** Troca o banco e os ajustes por outros já conferidos (RF-30). Nenhuma leitura do carro entra no meio. */
    fun trocarDados(ctx: Context, troca: () -> Unit) = synchronized(trava) {
        simulando = false
        banco.close()
        try { troca() } finally { iniciar(ctx) }
        avisarMudanca()
    }

    fun ajustarEtanol(pct: Double) = synchronized(trava) { motor.ajustarEtanol(pct); gravar(); avisarMudanca() }

    const val CARRO_SIMULADO = "Simulação"
}
