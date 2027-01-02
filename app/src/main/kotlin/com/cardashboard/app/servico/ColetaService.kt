package com.cardashboard.app.servico

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import com.cardashboard.app.Central
import com.cardashboard.app.Conexao
import com.cardashboard.app.R
import com.cardashboard.app.carro.ConsumoWidget
import com.cardashboard.app.painel.Destaque
import com.cardashboard.app.telas.MainActivity
import com.cardashboard.nucleo.contratos.EstadoMotor
import com.cardashboard.nucleo.contratos.Leitura
import com.cardashboard.nucleo.obd.AmbienteColeta
import com.cardashboard.nucleo.obd.BuscaMistura
import com.cardashboard.nucleo.obd.Canal
import com.cardashboard.nucleo.obd.CanalSimulado
import com.cardashboard.nucleo.obd.CicloColeta
import com.cardashboard.nucleo.obd.ClienteElm
import com.cardashboard.nucleo.obd.Fase
import com.cardashboard.nucleo.obd.TesteSensores
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/** Problema que o motorista resolve no celular; a mensagem aparece na tela. */
private class Pendencia(mensagem: String) : IOException(mensagem)

/**
 * Mantém a leitura em segundo plano. As decisões de quando ler, esperar e desistir ficam em [CicloColeta],
 * que tem testes; aqui ficam só o Android e o Bluetooth.
 */
class ColetaService : Service() {
    private val principal = Handler(Looper.getMainLooper())

    // Os dois só mudam na linha principal.
    private var sessao: Sessao? = null
    private var ultimoInicio = 0

    /** O carro ou o Android Auto se conectou ao celular: tenta ler já, sem esperar o próximo ciclo. */
    private val sinais = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            AndroidAuto.mudou()
            sessao?.acordar()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        rodando = true
        // Exportado porque o Bluetooth e o Android Auto são outros apps. Um aviso falso só antecipa uma tentativa.
        registerReceiver(sinais, IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED).apply { addAction(AndroidAuto.MUDANCA) }, RECEIVER_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ultimoInicio = startId
        try {
            startForeground(1, notificacao(Central.conexao.texto), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: RuntimeException) { // o Android pode recusar ao recriar o serviço sozinho
            Diario.anotar("O Android recusou o serviço: ${e.javaClass.simpleName}")
            stopSelf()
            return START_NOT_STICKY
        }
        sessao?.acordar() ?: abrirSessao()
        return START_STICKY
    }

    override fun onDestroy() {
        rodando = false
        unregisterReceiver(sinais)
        sessao?.encerrar()
        sessao = null
        Central.gravar()
        Central.testeProgresso = null
        Central.mudarConexao(Conexao.DESCONECTADO)
        Diario.anotar("Serviço encerrado")
        super.onDestroy()
    }

    private fun abrirSessao() { sessao = Sessao().also { it.iniciar() } }

    private fun terminou(s: Sessao) {
        if (sessao !== s) return
        sessao = null
        if (Central.simulando != s.simulando) abrirSessao()
        // Se outro início já estiver a caminho, o serviço continua e onStartCommand abre a próxima sessão.
        else stopSelfResult(ultimoInicio)
    }

    private inner class Sessao : AmbienteColeta {
        val simulando = Central.simulando
        private val espera = ReentrantLock()
        private val sinal = espera.newCondition()
        private var acordado = false
        @Volatile private var encerrada = false
        @Volatile private var aberto: Closeable? = null
        private var telaMs = 0L
        private var ultimaFase = ""
        /** Leu o motor ligado desde o último fim de viagem. */
        private var andou = false
        private var busca: BuscaMistura? = null
        /** De que carro e de que vez é a [busca]. */
        private var buscaDe = 0L to 0

        fun iniciar() = thread(name = "coleta") {
            UMA_POR_VEZ.withLock { // a sessão anterior precisa soltar o leitor, que atende um por vez
                var falhas = 0
                while (ativo && falhas < 5) {
                    try { CicloColeta(this).executar(); break } catch (e: Exception) {
                        falhas++
                        Diario.anotar("Falha na coleta: ${e.stackTraceToString().lines().take(12).joinToString("\n")}")
                        dormir(5_000)
                    }
                }
            }
            principal.post { terminou(this) }
        }

        fun encerrar() {
            encerrada = true
            acordar()
            val canal = aberto
            if (canal != null) thread { canal.close() } // pode demorar; não prende a tela
        }

        fun acordar() = espera.withLock { acordado = true; sinal.signalAll() }

        override val ativo get() = !encerrada && Central.simulando == simulando
        override fun agora() = SystemClock.elapsedRealtime()
        override fun relogio() = System.currentTimeMillis()
        override fun dormir(ms: Long) = espera.withLock {
            if (!acordado && ativo) sinal.await(ms, TimeUnit.MILLISECONDS)
            acordado = false
        }

        override fun centralLigada() = !simulando && AndroidAuto.conectado(this@ColetaService)
        override fun desdeMotorMs() = Central.ultimoMotorMs?.let { (relogio() - it).coerceAtLeast(0) }

        @SuppressLint("MissingPermission")
        override fun conectar(): Canal {
            if (simulando) return CanalSimulado({ System.currentTimeMillis() })
            val endereco = Central.config.leitor ?: throw Pendencia("Escolha o leitor em Ajustes.")
            val adaptador = getSystemService(BluetoothManager::class.java).adapter
            if (adaptador == null || !adaptador.isEnabled) throw Pendencia("Ligue o Bluetooth do celular.")
            return try {
                CanalBluetooth.conectar(adaptador.getRemoteDevice(endereco)) {
                    aberto = it
                    if (!ativo) throw IOException("Sessão encerrada")
                }
            } catch (e: RuntimeException) { throw IOException("Falha do Bluetooth: $e", e) }
        }

        override fun desconectar() {
            aberto?.close()
            aberto = null
            busca?.desconectou(porVontade = !ativo)
            busca = null
            Central.testeProgresso = null
            Central.testePedido = false // senão o teste começaria sozinho na próxima conexão, talvez com o carro andando
        }

        override fun mudou(fase: Fase, erro: IOException?) {
            if (!ativo) return
            val aviso = when (erro) {
                null -> null
                is Pendencia -> erro.message
                else -> "Não consegui falar com o leitor. Feche o Car Scanner, ligue a ignição e confira se o leitor está encaixado."
            }
            if (fase == Fase.ESPERA) Central.gravar()
            // Em carros que desligam o leitor junto com a ignição, o fim da viagem é ele sumir por um tempo, com a tela do carro desligada.
            val acabou = andou && !simulando && (fase == Fase.ESPERA || fase == Fase.PROCURANDO && (desdeMotorMs() ?: 0) > 10 * 60_000 && !centralLigada())
            Central.mudarConexao(when (fase) {
                Fase.PROCURANDO -> Conexao.PROCURANDO
                Fase.ESPERA -> Conexao.ESPERA
                Fase.LENDO -> if (simulando) Conexao.SIMULACAO else Conexao.CONECTADO
            }, aviso)
            atualizarFora()
            if (acabou) { andou = false; Rotina.fimDaViagem(this@ColetaService) }
            val resumo = fase.name + (erro?.let { ": ${it.message}" } ?: "")
            if (resumo != ultimaFase) { ultimaFase = resumo; Diario.anotar(resumo) }
        }

        override fun leitura(l: Leitura): Boolean {
            if (!ativo) return false
            busca?.leitura(l)
            Central.processar(l, simulando)
            if (agora() - telaMs > 3_000) { telaMs = agora(); atualizarFora() }
            if (simulando) Thread.sleep(250)
            return Central.painel.estado.let { it != EstadoMotor.DESLIGADO && it != EstadoMotor.SEM_DADOS }.also { if (it) andou = true }
        }

        override fun entreLeituras(cliente: ClienteElm, leitor: String) {
            val testar = Central.testePedido
            buscarMistura(cliente, leitor, podePerguntar = Central.config.buscaMistura && !testar)
            if (!testar) return
            if (busca?.livre == true) busca = null // o que acontecer no teste não tem a ver com a última pergunta
            Central.testePedido = false
            Central.testeProgresso = 0
            Central.avisarMudanca()
            Central.relatorio = TesteSensores(cliente) { agora() }
                .executar(leitor, 60_000, { ativo }) { Central.testeProgresso = it; Central.avisarMudanca() }
            Central.testeProgresso = null
            Central.avisarMudanca()
        }

        /** Nenhum erro daqui pode parar a leitura do carro. Só a queda do leitor segue adiante, porque quem reconecta é o ciclo. */
        private fun buscarMistura(cliente: ClienteElm, leitor: String, podePerguntar: Boolean) {
            val ctx = this@ColetaService
            val carro = Central.carro.id
            val vez = Busca.vez
            val outra = busca == null || buscaDe != carro to vez
            // Antes de dar lugar a outra, ela termina de conferir se a última pergunta fez mal ao leitor.
            if (outra && busca?.livre != false) {
                busca = BuscaMistura(Busca.estado(ctx, carro), ::relogio) { e, linha -> Busca.guardar(ctx, carro, vez, e, linha) }
                buscaDe = carro to vez
            }
            try { busca?.passo(cliente, podePerguntar && !outra) { Busca.contexto(leitor) } } catch (e: RuntimeException) { Diario.falha("Busca da mistura", e) }
        }
    }

    private fun atualizarFora() {
        val c = Central.conexao
        val d = Destaque(Central.painel, c.semDados)
        val lendo = c == Conexao.CONECTADO || c == Conexao.SIMULACAO
        getSystemService(NotificationManager::class.java).notify(1, notificacao(if (lendo) "${d.numero} ${d.unidade}, ${Central.carro.nome}" else c.texto))
        ConsumoWidget.atualizar(this)
    }

    private fun notificacao(texto: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("coleta", "Leitura do carro", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, "coleta")
            .setSmallIcon(R.drawable.ic_medidor).setContentTitle("CarDashboard").setContentText(texto)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    companion object {
        private val UMA_POR_VEZ = ReentrantLock()

        @Volatile var rodando = false
            private set

        fun temPermissao(c: Context) = c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        /** Devolve falso se o Android não permitir iniciar agora. O cartão da central e a abertura do app tentam de novo. */
        fun iniciar(c: Context, motivo: String): Boolean {
            if (!temPermissao(c) || (Central.config.leitor == null && !Central.simulando)) return false
            return try {
                c.startForegroundService(Intent(c, ColetaService::class.java))
                if (!rodando) Diario.anotar("Início pedido: $motivo")
                true
            } catch (e: RuntimeException) {
                Diario.anotar("Início bloqueado ($motivo): ${e.javaClass.simpleName}")
                false
            }
        }

        fun parar(c: Context) { c.stopService(Intent(c, ColetaService::class.java)) }
    }
}
