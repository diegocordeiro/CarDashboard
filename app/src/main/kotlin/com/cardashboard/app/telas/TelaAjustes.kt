package com.cardashboard.app.telas

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.View
import com.cardashboard.app.Central
import com.cardashboard.app.dados.ModoCartao
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.Backup
import com.cardashboard.app.servico.Busca
import com.cardashboard.app.servico.ColetaService
import com.cardashboard.app.servico.Diario
import com.cardashboard.nucleo.contratos.Carro
import kotlin.concurrent.thread

@SuppressLint("MissingPermission")
fun MainActivity.pareados(): List<BluetoothDevice> {
    if (!ColetaService.temPermissao(this)) return emptyList()
    return getSystemService(BluetoothManager::class.java).adapter?.bondedDevices?.toList().orEmpty()
}

@SuppressLint("MissingPermission")
fun MainActivity.nomeBluetooth(endereco: String?): String = if (endereco == null) "Escolher" else pareados().firstOrNull { it.address == endereco }?.name ?: endereco

@SuppressLint("MissingPermission")
fun MainActivity.escolherBluetooth(titulo: String, acao: (String) -> Unit) {
    val l = pareados()
    if (l.isEmpty()) avisar("Nenhum dispositivo pareado", "Pareie primeiro nas configurações de Bluetooth do celular e permita o acesso a dispositivos próximos. O código do ELM327 costuma ser 1234 ou 0000.")
    else escolher(titulo, l.map { it.name ?: it.address }) { acao(l[it].address) }
}

class TelaAjustes(t: MainActivity) : Tela(t) {
    private val cfg = Central.config

    override fun montar(): View = tela.run {
        coluna(20) {
            cheio(titulo("Ajustes"))
            cheio(cartao(14) {
                cheio(texto("Etanol na gasolina", 20f, forte = true))
                cheio(passo("Comum e aditivada", { cfg.etanolComum }) { cfg.etanolComum = it })
                cheio(passo("Premium", { cfg.etanolPremium }) { cfg.etanolPremium = it })
                cheio(texto("Vale a partir do próximo abastecimento. O combustível no tanque e o histórico não mudam.", 16f, Tema.suave))
            })
            cheio(cartao(4) {
                cheio(texto("Carro", 20f, forte = true))
                cheio(opcao("Carro em uso", Central.carro.nome) { trocar() })
                cheio(opcao("Capacidade do tanque", Central.carro.tanqueL?.let { "${Formato.curto(it)} L" } ?: "Informar") { editar(Central.carro) })
                cheio(opcao("Editar carro", "") { editar(Central.carro) })
                cheio(opcao("Adicionar outro carro", "") { editar(Carro(nome = "")) })
            })
            cheio(cartao(4) {
                cheio(texto("Leitor", 20f, forte = true))
                cheio(opcao("Leitor OBD2", nomeBluetooth(cfg.leitor)) { escolherBluetooth("Escolha o leitor") { ColetaService.parar(tela); cfg.leitor = it; recarregar() } })
                cheio(chave("Conectar sozinho", cfg.conectarSozinho) { cfg.conectarSozinho = it })
                cheio(chave("Buscar a mistura no carro", cfg.buscaMistura) { cfg.buscaMistura = it; if (it) Busca.recomecar(tela, Central.carro.id) })
                cheio(texto("Com o carro parado, o app pergunta ao motor quanto etanol há no tanque. As respostas não entram no consumo.", 16f, Tema.suave))
                cheio(opcao("Sensores do carro", "") { abrir { TelaSensores(tela) } })
                cheio(opcao("Compartilhar diagnóstico", "") { diagnostico() })
                cheio(opcao("Corrigir etanol no tanque", "${Formato.n(Central.painel.etanolPct, 0)}%") { etanolNoTanque() })
                cheio(chave("Simular um carro", Central.simulando) { ColetaService.parar(tela); Central.simular(it); if (it) ColetaService.iniciar(tela, "simulação"); recarregar() })
            })
            cheio(cartao(4) {
                cheio(texto("Backup", 20f, forte = true))
                cheio(opcao(if (Backup.ligado) Backup.lugar(tela).replaceFirstChar { it.uppercase() } else "Backup no Google Drive", if (!Backup.ligado) "Ligar" else if (cfg.backupErro != null) "Com problema" else cfg.backupMs?.let(::quando) ?: "Ainda não feito") { abrir { TelaBackup(tela) } })
            })
            cheio(cartao(4) {
                cheio(texto("Cartão no Android Auto", 20f, forte = true))
                cheio(chave("Mostrar no carro", cfg.cartaoAtivo) { cfg.cartaoAtivo = it })
                cheio(opcao("Não aparece na central?", "") { ajudaAndroidAuto() })
                cheio(opcao("Modo", cfg.modoCartao.nome) { escolher("Modo do cartão", ModoCartao.entries.map { it.nome }) { cfg.modoCartao = ModoCartao.entries[it]; recarregar() } })
                val s = listOf(1, 2, 3, 5)
                cheio(opcao("Atualizar a cada", "${cfg.intervaloCartaoS} s") { escolher("Intervalo", s.map { "$it s" }) { cfg.intervaloCartaoS = s[it]; recarregar() } })
            })
        }
    }

    private fun MainActivity.passo(nome: String, ler: () -> Int, gravar: (Int) -> Unit) = linha(6) {
        val v = texto("${ler()}%", 26f, forte = true).apply { gravity = Gravity.CENTER; minWidth = dp(76) }
        fun mudar(d: Int) { gravar(ler() + d); v.text = "${ler()}%" }
        peso(texto(nome, 17f))
        addView(botao("−", altura = 48) { mudar(-1) }.apply { contentDescription = "Diminuir $nome" }, dp(52), dp(48)); addView(v)
        addView(botao("+", altura = 48) { mudar(1) }.apply { contentDescription = "Aumentar $nome" }, dp(52), dp(48))
    }

    private fun ajudaAndroidAuto() = tela.avisar(
        "Liberar no Android Auto",
        "1. Toque em Abrir e entre em Configurações adicionais no app.\n2. No fim da lista, toque 10 vezes em Versão e aceite.\n3. No menu de três pontos, abra Configurações do desenvolvedor e marque Fontes desconhecidas.\n4. Volte, abra Personalizar tela de início e marque CarDashboard.\n5. Desconecte e conecte o celular ao carro.",
        "Abrir", "Fechar",
    ) {
        try { tela.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.google.android.projection.gearhead"))) }
        catch (e: android.content.ActivityNotFoundException) { tela.avisar("Android Auto não encontrado", "Procure por Android Auto nas configurações do celular.") }
    }

    private fun diagnostico() {
        thread {
            val r = Diario.relatorio(tela)
            tela.runOnUiThread { if (!tela.isDestroyed) tela.compartilharArquivo("diagnostico-${System.currentTimeMillis()}.txt", "text/plain", r) }
        }
    }

    private fun trocar() {
        val l = Central.banco.carros().filter { it.nome != Central.CARRO_SIMULADO }
        if (Central.simulando) tela.avisar("Simulação ligada", "Desligue a simulação antes de trocar de carro.")
        else tela.escolher("Carro em uso", l.map { it.nome }) { Central.trocarCarro(l[it].id); tela.recarregar() }
    }

    private fun editar(c: Carro) = tela.abrir { TelaCarro(tela, c) }

    private fun etanolNoTanque() {
        val opcoes = (0..100 step 5).toList()
        tela.escolher("Etanol no tanque", opcoes.map { "$it%" }) { Central.ajustarEtanol(opcoes[it].toDouble()); tela.recarregar() }
    }
}

class TelaCarro(t: MainActivity, private var carro: Carro) : Tela(t) {
    override val temCampos = true
    private val nome = t.campo("Nome", carro.nome, numero = false)
    private val tanque = t.campo("Capacidade do tanque (litros)", carro.tanqueL?.let { Formato.curto(it) } ?: "")
    private val motor = t.campo("Motor (litros, ex.: 2,0)", if (carro.id == 0L) "" else Formato.n(carro.cilindradaL))
    private val ajuste = t.campo("Correção dos litros", Formato.n(carro.calibracao, 2))
    private val distancia = t.campo("Correção dos km", Formato.n(carro.fatorDistancia, 3))

    override fun montar(): View = tela.run {
        coluna(20) {
            cheio(cabecalho(if (carro.id == 0L) "Novo carro" else "Carro"))
            cheio(nome.first); cheio(linha(12) { peso(tanque.first); peso(motor.first) })
            cheio(texto("A capacidade está no manual. O motor só é usado quando o carro não informa o fluxo de ar.", 15f, Tema.suave))
            cheio(linha(12) { peso(ajuste.first); peso(distancia.first) })
            cheio(texto("Deixe 1 para não corrigir. Se o app marcar 98 km quando o hodômetro marcar 100, use 1,02 nos km.", 15f, Tema.suave))
            var rotulo = nomeBluetooth(carro.bluetoothCentral)
            cheio(opcao("Bluetooth da central", rotulo) {
                escolherBluetooth("Central deste carro") { carro = carro.copy(bluetoothCentral = it); rotulo = nomeBluetooth(it); avisar("Central escolhida", "$rotulo vai identificar este carro. Toque em Salvar.") }
            })
            cheio(texto("Quando o celular se conectar a essa central, o app troca para este carro e começa a gravar.", 15f, Tema.suave))
            cheio(botao("Salvar", true) { salvar() })
            if (carro.id != 0L && Central.banco.carros().count { it.nome != Central.CARRO_SIMULADO } > 1 && carro.nome != Central.CARRO_SIMULADO) cheio(botao("Excluir carro") {
                avisar("Excluir ${carro.nome}?", "Viagens, abastecimentos e serviços deste carro serão apagados. Não é possível desfazer.", "Excluir", "Cancelar") { if (Central.excluirCarro(carro.id)) Busca.esquecer(tela, carro.id); voltar() }
            })
        }
    }

    private fun salvar() {
        val n = nome.second.text.toString().trim()
        val cap = tanque.second.text.toString().trim().let { if (it.isEmpty()) null else tanque.second.numero() ?: -1.0 }
        val cil = motor.second.numero(); val k = ajuste.second.numero(); val f = distancia.second.numero()
        when {
            n.isEmpty() || (n == Central.CARRO_SIMULADO && carro.nome != n) -> nome.second.error = "Informe um nome"
            // Com outro nome, os dados falsos passariam por dados de um carro real.
            carro.nome == Central.CARRO_SIMULADO && n != carro.nome -> nome.second.error = "O carro da simulação não muda de nome"
            cap != null && cap !in 10.0..300.0 -> tanque.second.error = "Entre 10 e 300 litros"
            cil == null || cil !in 0.5..10.0 -> motor.second.error = "Entre 0,5 e 10 litros"
            k == null || k !in 0.5..2.0 -> ajuste.second.error = "Entre 0,5 e 2"
            f == null || f !in 0.8..1.2 -> distancia.second.error = "Entre 0,8 e 1,2"
            else -> {
                val novo = carro.id == 0L
                // Mantém as casas da calibração se o texto exibido não foi alterado.
                val kFinal = if (Formato.n(carro.calibracao, 2) == ajuste.second.text.toString()) carro.calibracao else k
                val id = Central.salvarCarro(carro.copy(nome = n, tanqueL = cap, cilindradaL = cil, calibracao = kFinal, fatorDistancia = f))
                if (novo && !Central.simulando) Central.trocarCarro(id)
                tela.voltar()
            }
        }
    }
}
