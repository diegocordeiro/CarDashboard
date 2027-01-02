package com.cardashboard.app.servico

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.SystemClock
import com.cardashboard.nucleo.obd.Canal
import com.cardashboard.nucleo.obd.ConversaElm
import java.io.Closeable
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Bluetooth clássico (SPP), usado pelos ELM327 comuns. */
class CanalBluetooth private constructor(private val socket: BluetoothSocket) : Canal, Closeable {
    private val conversa = ConversaElm(socket.inputStream, socket.outputStream, SystemClock::elapsedRealtime)

    override fun perguntar(comando: String): String = comPrazo(socket, 25_000) { conversa.perguntar(comando) }
    override fun perguntar(comando: String, limiteMs: Long): String? = comPrazo(socket, 25_000) { conversa.perguntar(comando, limiteMs) }

    override fun close() = fechar(socket)

    companion object {
        private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private val vigia = Executors.newSingleThreadScheduledExecutor { Thread(it, "vigia-bluetooth").apply { isDaemon = true } }

        /** Conectar e escrever podem ficar presos para sempre quando o leitor some. Fechar o socket os solta. */
        private fun <T> comPrazo(s: BluetoothSocket, ms: Long, f: () -> T): T {
            val alarme = vigia.schedule({ fechar(s) }, ms, TimeUnit.MILLISECONDS)
            try { return f() } finally { alarme.cancel(false) }
        }

        private fun fechar(s: BluetoothSocket) { try { s.close() } catch (_: IOException) { } }

        /**
         * Tenta a conexão segura e depois a simples, exigida por alguns leitores baratos.
         * [aoAbrir] recebe o que fechar para cancelar, inclusive no meio da conexão.
         */
        @SuppressLint("MissingPermission")
        fun conectar(d: BluetoothDevice, aoAbrir: (Closeable) -> Unit): CanalBluetooth {
            var erro: IOException? = null
            for (abrir in listOf<() -> BluetoothSocket>({ d.createRfcommSocketToServiceRecord(SPP) }, { d.createInsecureRfcommSocketToServiceRecord(SPP) })) {
                val s = abrir()
                aoAbrir(Closeable { fechar(s) })
                try { comPrazo(s, 15_000) { s.connect() }; return CanalBluetooth(s) } catch (e: IOException) { erro = e; fechar(s) }
            }
            throw erro!!
        }
    }
}
