package com.cardashboard.app.carro

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.service.media.MediaBrowserService
import com.cardashboard.app.Central
import com.cardashboard.app.Conexao
import com.cardashboard.app.R
import com.cardashboard.app.dados.ModoCartao
import com.cardashboard.app.dados.Vista
import com.cardashboard.app.painel.Bloco
import com.cardashboard.app.painel.Conteudo
import com.cardashboard.app.painel.Desenho
import com.cardashboard.app.painel.icone
import com.cardashboard.app.servico.AndroidAuto
import com.cardashboard.app.servico.ColetaService
import com.cardashboard.app.servico.Diario
import com.cardashboard.nucleo.contratos.EstadoMotor
import java.util.concurrent.Executors

/**
 * Mostra o painel no cartão de mídia do Android Auto, no lugar da capa do álbum.
 * Uso fora da finalidade da categoria de mídia: serve só para instalação pessoal.
 */
class CartaoService : MediaBrowserService() {
    private val relogio = Handler(Looper.getMainLooper())
    private lateinit var sessao: MediaSession
    private var faixa: AudioTrack? = null
    private var foco: AudioFocusRequest? = null
    private var modoAplicado: ModoCartao? = null
    /** Pausa feita na central ou pelo Android. Vale só até a próxima partida; desligar de vez é em Ajustes (RF-12). */
    private var pausado = false
    private var semMotorMs = 0L
    private var vigiaMs = 0L
    private val consultas = Executors.newSingleThreadExecutor()
    private var blocosMs = 0L
    private var blocosVistos = emptyMap<Vista, List<Bloco>>()

    private val ciclo = object : Runnable {
        override fun run() {
            retomar()
            publicar()
            atualizarBlocos()
            vigiarColeta()
            relogio.postDelayed(this, Central.config.intervaloCartaoS * 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        sessao = MediaSession(this, "consumo").apply {
            setCallback(object : MediaSession.Callback() {
                /** Só desfaz a pausa. O Android Auto toca sozinho ao conectar, e isso não pode religar o que foi desligado em Ajustes (RF-12). */
                override fun onPlay() { pausado = false; publicar() }
                override fun onPause() { pausar("comando de pausa") }
                override fun onStop() = onPause()
                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                    pausado = false
                    Central.config.cartaoAtivo = true
                    mostrar(Vista.entries.firstOrNull { it.name == mediaId?.substringBefore('/') } ?: Vista.VIAGEM)
                }
                /** Os dois botões ao lado do pausar: um troca de trip e o outro mostra a temperatura. */
                override fun onCustomAction(acao: String, extras: Bundle?) {
                    val c = Central.config
                    when (acao) {
                        TROCAR -> mostrar(if (c.vista == Vista.AR) Vista.de(c.tripCartao) else Vista.de(c.tripCartao.proximo()))
                        AR -> mostrar(if (c.vista == Vista.AR) Vista.de(c.tripCartao) else Vista.AR)
                    }
                }
            })
        }
        sessionToken = sessao.sessionToken
        relogio.post(ciclo)
    }

    override fun onDestroy() {
        relogio.removeCallbacks(ciclo)
        consultas.shutdown()
        aplicarModo(null)
        sessao.release()
        super.onDestroy()
    }

    private fun mostrar(v: Vista) { Central.config.vista = v; publicar(); ConsumoWidget.atualizar(this) }

    private fun conteudo() = Conteudo(Central.painel, Central.carro.tanqueL, Central.conexao.semDados)

    private fun pausar(motivo: String) {
        if (!pausado) Diario.anotar("Cartão pausado: $motivo")
        pausado = true
        publicar()
    }

    /** O Android Auto pode pausar o cartão ao desligar o carro. Sem isto, ele continuaria parado na partida seguinte. */
    private fun retomar() {
        val agora = SystemClock.elapsedRealtime()
        val estado = Central.painel.estado
        if (estado == EstadoMotor.DESLIGADO || estado == EstadoMotor.SEM_DADOS) {
            if (semMotorMs == 0L) semMotorMs = agora
            return
        }
        if (pausado && semMotorMs != 0L && agora - semMotorMs > 30_000) { pausado = false; Diario.anotar("Cartão retomado na partida") }
        semMotorMs = 0
    }

    /** Última garantia: com o Android Auto na tela, a leitura precisa estar rodando (RF-01). */
    private fun vigiarColeta() {
        val agora = SystemClock.elapsedRealtime()
        if (ColetaService.rodando || !Central.config.conectarSozinho || agora - vigiaMs < 20_000) return
        vigiaMs = agora
        consultas.execute { if (AndroidAuto.conectado(this)) relogio.post { ColetaService.iniciar(this, "vigia do cartão") } }
    }

    private fun publicar() {
        val ligado = Central.config.cartaoAtivo
        val ativo = ligado && !pausado
        aplicarModo(if (ativo) Central.config.modoCartao else null)
        val v = Central.config.vista
        val trip = Vista.de(Central.config.tripCartao)
        sessao.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)
                .setState(if (ativo) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f, SystemClock.elapsedRealtime())
                .addCustomAction(PlaybackState.CustomAction.Builder(TROCAR, if (v == Vista.AR) "Voltar para ${trip.nome}" else "${trip.nome}. Trocar", trip.icone).build())
                .addCustomAction(PlaybackState.CustomAction.Builder(AR, "Temperatura externa", if (v == Vista.AR) R.drawable.ic_ar_ativo else R.drawable.ic_ar).build())
                .build()
        )
        if (ligado) { // mesmo pausado, para nunca mostrar um número velho
            val c = conteudo()
            sessao.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, v.name)
                    .putString(MediaMetadata.METADATA_KEY_TITLE, c.titulo(v))
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, if (c.semConsumo && Central.config.leitor == null && !Central.simulando) "Escolha o leitor no celular" else c.texto(v))
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, Desenho.cartao(this, c.medidorCartao(v), v.nome))
                    .build()
            )
        }
        if (sessao.isActive != ativo) sessao.isActive = ativo
    }

    /** M1 não toca nada, M2 toca silêncio sem pedir foco, M3 pede foco e pode pausar a música. */
    private fun aplicarModo(m: ModoCartao?) {
        if (m == modoAplicado) return
        modoAplicado = m
        val audio = getSystemService(AudioManager::class.java)
        faixa?.release(); faixa = null
        foco?.let { audio.abandonAudioFocusRequest(it) }; foco = null
        if (m == null || m == ModoCartao.M1) return
        val atributos = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        if (m == ModoCartao.M3) foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(atributos)
            .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS) pausar("outro app assumiu o áudio") }
            .build().also { audio.requestAudioFocus(it) }
        val amostras = 8000
        faixa = AudioTrack.Builder().setAudioAttributes(atributos)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(8000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(amostras * 2).build().apply {
                write(ShortArray(amostras), 0, amostras); setLoopPoints(0, amostras, -1); play()
            }
    }

    override fun onGetRoot(pacote: String, uid: Int, dicas: Bundle?): BrowserRoot? {
        val permitido = uid == Process.myUid() || uid == Process.SYSTEM_UID || pacote == ANDROID_AUTO
        if (!permitido) return null
        // O Android Auto acabou de abrir: é a segunda chance de iniciar a gravação sozinho.
        if (pacote == ANDROID_AUTO) {
            pausado = false
            if (Central.config.conectarSozinho) ColetaService.iniciar(this, "Android Auto aberto")
        }
        return BrowserRoot(RAIZ, Bundle().apply {
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1) // lista
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 2) // grade de blocos
        })
    }

    /** Quatro abas e, dentro de cada uma, quatro blocos em uma linha, que o Android Auto mostra sem escurecer. */
    override fun onLoadChildren(id: String, resultado: Result<MutableList<MediaItem>>) {
        val v = Vista.entries.firstOrNull { ABA + it.name == id }
        resultado.sendResult(when {
            id == RAIZ -> Vista.entries.map {
                val icone = Uri.parse("android.resource://$packageName/drawable/${resources.getResourceEntryName(it.icone)}")
                MediaItem(MediaDescription.Builder().setMediaId(ABA + it.name).setTitle(it.nome).setIconUri(icone).build(), MediaItem.FLAG_BROWSABLE)
            }
            v != null -> conteudo().blocos(v).mapIndexed { i, b ->
                MediaItem(MediaDescription.Builder().setMediaId("${v.name}/$i").setTitle(b.legenda).setIconBitmap(Desenho.bloco(this, b)).build(), MediaItem.FLAG_PLAYABLE)
            }
            else -> emptyList()
        }.toMutableList())
    }

    /** Redesenha os blocos só quando algum número mudou e no máximo a cada 5 s, para a tela não piscar. */
    private fun atualizarBlocos() {
        val agora = SystemClock.elapsedRealtime()
        if (agora - blocosMs < 5_000) return
        val c = conteudo()
        val atual = Vista.entries.associateWith { c.blocos(it) }
        atual.filter { (v, b) -> blocosVistos[v] != b }.keys.forEach { notifyChildrenChanged(ABA + it.name) }
        blocosVistos = atual; blocosMs = agora
    }

    private companion object {
        const val RAIZ = "raiz"
        const val ABA = "aba/"
        const val TROCAR = "trocar"
        const val AR = "ar"
        const val ANDROID_AUTO = "com.google.android.projection.gearhead"
    }
}
