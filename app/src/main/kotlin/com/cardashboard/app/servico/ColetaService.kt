package com.cardashboard.app.servico

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import com.cardashboard.app.Central
import com.cardashboard.app.Conexao
import com.cardashboard.app.R
import com.cardashboard.app.carro.ConsumoWidget
import com.cardashboard.app.painel.Destaque
import com.cardashboard.app.telas.MainActivity
import com.cardashboard.nucleo.contratos.EstadoMotor
import com.cardashboard.nucleo.obd.Canal
import com.cardashboard.nucleo.obd.CanalSimulado
import com.cardashboard.nucleo.obd.ClienteElm
import com.cardashboard.nucleo.obd.Coletor
import com.cardashboard.nucleo.obd.Pid
import com.cardashboard.nucleo.obd.TesteSensores
import java.io.Closeable
import java.io.IOException

/** Mantém a conexão com o leitor e a gravação em segundo plano. */
class ColetaService : Service() {
    @Volatile private var ativo = false
    @Volatile private var canalAberto: Closeable? = null
    private var linha: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notificacao("Procurando o leitor"), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        if (!ativo) {
            ativo = true
            linha = Thread({ laco() }, "coleta").apply { start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        ativo = false
        try { canalAberto?.close() } catch (_: IOException) { }
        linha?.interrupt()
        Central.gravar()
        Central.testeProgresso = null
        Central.mudarConexao(Conexao.DESCONECTADO)
        super.onDestroy()
    }

    private fun laco() {
        var ultimoSucesso = SystemClock.elapsedRealtime()
        try {
            while (ativo) {
                Central.mudarConexao(Conexao.PROCURANDO, Central.aviso)
                try {
                    val canal = abrirCanal()
                    canalAberto = canal as? Closeable
                    val desligouDeVez = conversar(canal) { ultimoSucesso = SystemClock.elapsedRealtime() }
                    if (desligouDeVez) break
                } catch (e: IOException) {
                    Log.w("Coleta", "Conexão perdida", e)
                    Central.mudarConexao(Conexao.PROCURANDO, "Não consegui falar com o leitor. Feche o Car Scanner, ligue a ignição e confira se o leitor está encaixado.")
                } finally {
                    try { canalAberto?.close() } catch (_: IOException) { }
                    canalAberto = null
                    Central.testeProgresso = null
                }
                if (SystemClock.elapsedRealtime() - ultimoSucesso > DESISTIR_MS) break
                Thread.sleep(5_000)
            }
        } catch (_: InterruptedException) {
        } catch (e: Exception) {
            Log.e("Coleta", "Falha na coleta", e)
            Central.mudarConexao(Conexao.DESCONECTADO, e.message)
        }
        if (ativo) stopSelf()
    }

    @SuppressLint("MissingPermission")
    private fun abrirCanal(): Canal {
        if (Central.simulando) return CanalSimulado({ System.currentTimeMillis() })
        val endereco = Central.config.leitor ?: throw IOException("Nenhum leitor escolhido")
        val adaptador = getSystemService(BluetoothManager::class.java).adapter
        if (adaptador == null || !adaptador.isEnabled) throw IOException("Bluetooth desligado")
        return CanalBluetooth.conectar(adaptador.getRemoteDevice(endereco))
    }

    /** Devolve verdadeiro quando o carro foi desligado e o serviço pode parar. */
    private fun conversar(canal: Canal, sucesso: () -> Unit): Boolean {
        val cliente = ClienteElm(canal)
        val simulando = Central.simulando
        val leitor = cliente.iniciar()
        var coletor = novoColetor(cliente)
        sucesso()
        Central.mudarConexao(if (simulando) Conexao.SIMULACAO else Conexao.CONECTADO)
        var semMotorDesde: Long? = null
        var telaMs = 0L
        while (ativo && Central.simulando == simulando) {
            if (Central.testePedido) { testar(cliente, leitor); coletor = novoColetor(cliente) }
            val l = coletor.ler()
            Central.processar(l)
            sucesso()
            val agora = SystemClock.elapsedRealtime()
            val semMotor = Central.painel.estado.let { it == EstadoMotor.DESLIGADO || it == EstadoMotor.SEM_DADOS }
            semMotorDesde = if (semMotor) semMotorDesde ?: agora else null
            if (semMotorDesde != null && agora - semMotorDesde > 60_000) {
                if (!esperarMotor(cliente)) return true
                semMotorDesde = null
                coletor = novoColetor(cliente)
                Central.mudarConexao(Conexao.CONECTADO)
            }
            if (agora - telaMs > 3_000) { telaMs = agora; atualizarFora() }
            if (simulando) Thread.sleep(250)
        }
        return false
    }

    private fun novoColetor(cliente: ClienteElm): Coletor {
        val declarados = cliente.declarados()
        if (declarados.isEmpty()) throw IOException("O carro não respondeu")
        return Coletor(cliente, declarados) { System.currentTimeMillis() }.also {
            if (Pid.ETANOL.codigo !in declarados) it.etanolFabricante = cliente.etanolFabricante()
        }
    }

    /** Com o motor desligado pergunta só a tensão, que o leitor mede sozinho, sem acordar o carro (RNF-07). */
    private fun esperarMotor(cliente: ClienteElm): Boolean {
        Central.gravar()
        Central.mudarConexao(Conexao.ESPERA)
        atualizarFora()
        val repouso = cliente.tensao() ?: return false
        val fim = SystemClock.elapsedRealtime() + DESISTIR_MS
        while (ativo && SystemClock.elapsedRealtime() < fim) {
            Thread.sleep(15_000)
            val v = cliente.tensao() ?: continue
            if (v >= 13.2 || v - repouso >= 0.5) return true
        }
        return false
    }

    private fun testar(cliente: ClienteElm, leitor: String) {
        Central.testePedido = false
        Central.testeProgresso = 0
        Central.avisarMudanca()
        Central.relatorio = TesteSensores(cliente) { SystemClock.elapsedRealtime() }
            .executar(leitor, 60_000, { ativo }) { Central.testeProgresso = it; Central.avisarMudanca() }
        Central.testeProgresso = null
        Central.avisarMudanca()
    }

    private fun atualizarFora() {
        val d = Destaque(Central.painel)
        val texto = if (Central.conexao == Conexao.ESPERA) "Motor desligado" else "${d.numero} ${d.unidade}, ${Central.carro.nome}"
        getSystemService(NotificationManager::class.java).notify(1, notificacao(texto))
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
        private const val DESISTIR_MS = 10 * 60_000L

        fun temPermissao(c: Context) = c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        /** Falha em silêncio se o Android não permitir iniciar agora; o app tenta de novo ao ser aberto. */
        fun iniciar(c: Context): Boolean {
            if (!temPermissao(c) || (Central.config.leitor == null && !Central.simulando)) return false
            return try { c.startForegroundService(Intent(c, ColetaService::class.java)); true } catch (e: IllegalStateException) { Log.w("Coleta", "Início bloqueado", e); false }
        }

        fun parar(c: Context) { c.stopService(Intent(c, ColetaService::class.java)) }
    }
}
