package com.cardashboard.app.servico

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cardashboard.app.Central

/** O Bluetooth da central identifica o carro e inicia a gravação sem abrir o app (RF-01, RF-21). */
class CarroConectadoReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED || !Central.config.conectarSozinho || Central.simulando) return
        val d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        val carro = Central.banco.carros().firstOrNull { it.bluetoothCentral == d.address } ?: return
        Central.trocarCarro(carro.id)
        ColetaService.iniciar(ctx, "central conectada por Bluetooth")
    }
}
