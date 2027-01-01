package com.cardashboard.app

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.os.Handler
import android.os.Looper
import com.cardashboard.app.dados.AbastecimentoSalvo
import com.cardashboard.app.dados.Banco
import com.cardashboard.app.dados.BancoManutencao
import com.cardashboard.app.dados.Config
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
        // Antes de abrir o banco: uma restauração interrompida termina aqui. Se não der, o app abre com os dados que já tinha.
        try { Backup.concluirTroca(this) } catch (e: Exception) { Diario.falha("Troca de dados", e) }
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
        config = Config(ctx)
        banco = novoBanco(ctx)
        // Um banco com defeito sai de uso, mas fica guardado. O app abre com o que ainda dá para ler, e o motorista pode restaurar o backup.
        try {
            // Lê um pouco de cada tabela, para um defeito aparecer logo aqui e não no meio de uma tela.
            if (!config.bancoEstragado || banco.integro()) { preparar(); banco.vazio(); return }
        } catch (e: SQLiteDatabaseCorruptException) { estragou("${e.message}") }
        banco.close()
        val velho = Banco.separar(Banco.arquivo(ctx))
        banco = novoBanco(ctx)
        try { banco.recuperar(velho) } catch (e: Exception) { Diario.falha("Não consegui recuperar o banco", e) }
        preparar()
    }

    private fun novoBanco(ctx: Context) = Banco(ctx, ::estragou)
    private fun estragou(motivo: String) { if (!config.bancoEstragado) config.bancoEstragado = true; Diario.anotar("Defeito no banco: $motivo") }

    private fun preparar() {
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
        hodometro = banco.manutencao.leituras(c.id).lastOrNull()?.let { acertarContador(c.id, it) }
        if (!simulando) config.carroAtivo = c.id
    }

    /** O contador nunca volta. Se voltou, um defeito no banco levou o estado do carro, e as viagens gravadas dizem quanto ele andou desde a leitura. */
    private fun acertarContador(carro: Long, l: LeituraHodometro): LeituraHodometro {
        if (l.rodadoKm <= rodadoKm + 0.001) return l
        val andou = banco.viagens(carro, "A", Int.MAX_VALUE).filter { it.comecoMs >= l.tMs }.sumOf { it.trip.km }
        return leitura(carro, l.hodometroKm + andou).also { banco.manutencao.informar(carro, it) }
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
    private fun hodometroKm(carro: Long) = Manutencao.hodometro(banco.manutencao.leituras(carro).lastOrNull(), rodadoKm(carro))

    /**
     * Roda [f] e acerta o que depende dela: o hodômetro mostrado e o começo da contagem da revisão.
     * Depois do dia do cadastro, só o motorista lendo o painel ([painel]) muda esse começo. Um serviço pode ser corrigido ou excluído depois.
     */
    private fun mudarManutencao(carro: Long, painel: Boolean = false, f: (BancoManutencao) -> Unit) = synchronized(trava) {
        val b = banco.manutencao
        banco.deUmaVez {
            val plano = b.plano(carro); val antes = hodometroKm(carro)
            f(b)
            val agora = hodometroKm(carro)
            if (plano != null && plano == b.plano(carro) && antes != null && agora != null && agora != antes) {
                val o = Oficina(banco.carros().first { it.id == carro })
                if (painel || plano.dia == o.hoje) Manutencao.corrigirInicio(plano, antes, agora, o.rodouDesdeKm(plano.dia.plusDays(1)), o.hoje)?.let { b.salvarPlano(carro, it) }
            }
            if (carro == motor.carro.id) gravar() // o hodômetro só vale junto com o contador do mesmo instante
        }
        if (carro == motor.carro.id) hodometro = b.leituras(carro).lastOrNull()
        avisarMudanca()
    }

    private fun leitura(carro: Long, km: Double) = LeituraHodometro(System.currentTimeMillis(), km, rodadoKm(carro))

    fun informarHodometro(carro: Long, km: Double) = mudarManutencao(carro, painel = true) { it.informar(carro, leitura(carro, km)) }

    /**
     * Guarda o intervalo da revisão. [ultima] é a última revisão, que entra na lista de serviços para ser completada depois,
     * e [hodometroKm] é o de agora, informado no primeiro uso.
     */
    fun salvarPlano(carro: Long, p: PlanoRevisao, ultima: Servico? = null, hodometroKm: Double? = null) = mudarManutencao(carro) {
        if (hodometroKm != null) it.informar(carro, leitura(carro, hodometroKm))
        if (ultima != null) it.salvarServico(carro, ultima)
        it.salvarPlano(carro, p)
    }

    fun salvarServico(carro: Carro, s: Servico) = mudarManutencao(carro.id) {
        val o = Oficina(carro); val antes = o.servicos.firstOrNull { x -> x.id == s.id }
        val id = it.salvarServico(carro.id, s)
        // Corrigir só peças ou valores não mexe no hodômetro.
        if (antes == null || antes.dia != s.dia || antes.hodometroKm != s.hodometroKm) {
            it.esquecerLeitura(id)
            Manutencao.leituraDe(s.copy(id = id), o.momento(s))?.let { l -> it.informar(carro.id, l) }
        }
    }

    fun excluirServico(carro: Long, id: Long) = mudarManutencao(carro) { it.excluirServico(id) }

    /** Troca o banco e os ajustes por outros já conferidos (RF-30). Nenhuma leitura do carro entra no meio. Só na linha principal. */
    fun trocarDados(ctx: Context, troca: () -> Unit) = synchronized(trava) {
        simulando = false
        banco.close()
        try { troca() } finally { iniciar(ctx) }
        avisarMudanca()
    }

    fun ajustarEtanol(pct: Double) = synchronized(trava) { motor.ajustarEtanol(pct); gravar(); avisarMudanca() }

    const val CARRO_SIMULADO = "Simulação"
}
