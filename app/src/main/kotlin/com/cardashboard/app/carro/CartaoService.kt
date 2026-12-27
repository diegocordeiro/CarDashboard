package com.cardashboard.app.carro

import android.content.res.Configuration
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
import com.cardashboard.app.dados.EstiloCartao
import com.cardashboard.app.dados.ModoCartao
import com.cardashboard.app.painel.Desenho
import com.cardashboard.app.painel.Destaque
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.ColetaService
import com.cardashboard.nucleo.contratos.EstadoMotor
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
    private val recentes = ArrayDeque<Double?>()
    private var recenteMs = 0L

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
                override fun onSkipToNext() = trocar(Central.config.tripCartao.proximo())
                override fun onSkipToPrevious() = trocar(Central.config.tripCartao.anterior())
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
        guardarRecente()
        val texto = Central.config.estiloCartao == EstiloCartao.TEXTO
        // No estilo texto, a barra de progresso da música vira a barra de consumo, parada no nível atual.
        val duracao = if (texto) (d.maximo * 1000).toLong() else -1L
        val posicao = if (texto) (d.nivel * duracao).toLong() else PlaybackState.PLAYBACK_POSITION_UNKNOWN
        sessao.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)
                .setState(if (ativo) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    posicao, 0f, SystemClock.elapsedRealtime())
                .build()
        )
        if (ativo) {
            val claro = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
            val t = Central.config.tripCartao
            sessao.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, t.name)
                    .putString(MediaMetadata.METADATA_KEY_TITLE, if (!texto) "Consumo" else if (d.numero == "–") d.situacao else "${d.numero} ${d.unidade}")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, if (texto) resumo(t) else "${Central.carro.nome}, ${t.nome.lowercase()}")
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, duracao)
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,
                        if (texto) Desenho.recente(recentes, COLUNAS, painel.trip(t).mediaKmL, claro) else Desenho.painel(this, painel, t, claro))
                    .build()
            )
        }
        if (sessao.isActive != ativo) sessao.isActive = ativo
    }

    /** O mais importante vem primeiro, porque o cartão corta textos longos. */
    private fun resumo(t: TipoTrip): String {
        val x = Central.painel.trip(t)
        return "${t.sigla} méd. ${Formato.n(x.mediaKmL)} · ${Formato.curto(x.km)} km · ${Formato.curto(x.litros)} L"
    }

    /** Uma coluna a cada 10 s: o gráfico mostra os últimos 5 minutos. */
    private fun guardarRecente() {
        val agora = SystemClock.elapsedRealtime()
        if (agora - recenteMs < 10_000) return
        recenteMs = agora
        recentes.addLast(Central.painel.takeIf { it.estado == EstadoMotor.ANDANDO }?.kmL)
        while (recentes.size > COLUNAS) recentes.removeFirst()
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
        const val COLUNAS = 30
        const val RAIZ = "raiz"
        const val ANDROID_AUTO = "com.google.android.projection.gearhead"
    }
}
