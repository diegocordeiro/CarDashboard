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
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.service.media.MediaBrowserService
import com.cardashboard.app.Central
import com.cardashboard.app.Conexao
import com.cardashboard.app.dados.ModoCartao
import com.cardashboard.app.painel.Desenho
import com.cardashboard.app.painel.Destaque
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.ColetaService
import com.cardashboard.nucleo.contratos.TipoTrip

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

    private val ciclo = object : Runnable {
        override fun run() {
            publicar()
            relogio.postDelayed(this, Central.config.intervaloCartaoS * 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        sessao = MediaSession(this, "consumo").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { Central.config.cartaoAtivo = true; publicar() }
                override fun onPause() { Central.config.cartaoAtivo = false; publicar() }
                override fun onStop() = onPause()
                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                    Central.config.cartaoAtivo = true
                    trocar(TipoTrip.entries.firstOrNull { it.name == mediaId } ?: TipoTrip.A)
                }
            })
        }
        sessionToken = sessao.sessionToken
        relogio.post(ciclo)
    }

    override fun onDestroy() {
        relogio.removeCallbacks(ciclo)
        aplicarModo(null)
        sessao.release()
        super.onDestroy()
    }

    private fun trocar(t: TipoTrip) { Central.config.tripCartao = t; publicar() }

    private fun publicar() {
        val ativo = Central.config.cartaoAtivo
        aplicarModo(if (ativo) Central.config.modoCartao else null)
        val painel = Central.painel
        val d = Destaque(painel)
        sessao.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)
                .setState(if (ativo) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f, SystemClock.elapsedRealtime())
                .build()
        )
        if (ativo) {
            val t = Central.config.tripCartao
            sessao.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, t.name)
                    .putString(MediaMetadata.METADATA_KEY_TITLE, if (d.numero == "–") d.situacao else "${d.numero} ${d.unidade}")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, if (d.numero == "–") orientacao(t) else resumo(t))
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, Desenho.cartao(this, painel, t))
                    .build()
            )
        }
        if (sessao.isActive != ativo) sessao.isActive = ativo
    }

    /** O mais importante vem primeiro, porque o cartão corta textos longos. */
    private fun resumo(t: TipoTrip): String {
        val x = Central.painel.trip(t)
        return "${t.sigla} · ${Formato.curto(x.km)} km · ${Formato.curto(x.litros)} L"
    }

    /** Sem número para mostrar, diz o que falta em vez de deixar traços. */
    private fun orientacao(t: TipoTrip): String = when {
        Central.config.leitor == null && !Central.simulando -> "Escolha o leitor no celular"
        Central.conexao == Conexao.DESCONECTADO || Central.conexao == Conexao.PROCURANDO -> Central.conexao.texto
        else -> resumo(t)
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
            .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS) { Central.config.cartaoAtivo = false; publicar() } }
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
        if (pacote == ANDROID_AUTO && Central.config.conectarSozinho) ColetaService.iniciar(this)
        return BrowserRoot(RAIZ, null)
    }

    override fun onLoadChildren(id: String, resultado: Result<MutableList<MediaItem>>) {
        resultado.sendResult(if (id != RAIZ) mutableListOf() else TipoTrip.entries.map {
            MediaItem(MediaDescription.Builder().setMediaId(it.name).setTitle(if (it == TipoTrip.GERAL) "Geral" else "Trip ${it.sigla}").setSubtitle(it.nome).build(), MediaItem.FLAG_PLAYABLE)
        }.toMutableList())
    }

    private companion object {
        const val RAIZ = "raiz"
        const val ANDROID_AUTO = "com.google.android.projection.gearhead"
    }
}
