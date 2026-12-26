import React, { useEffect, useRef, useState } from 'react';
import Hls from 'hls.js';
import {
  Check,
  Copy,
  FastForward,
  Heart,
  Maximize2,
  Minimize2,
  Pause,
  Play,
  RefreshCw,
  Shield,
  SkipForward,
  Volume2,
  VolumeX,
} from 'lucide-react';
import { Channel, CustomPlaylist } from '../types';
import { formatExtinfBlock } from '../utils/m3u';
import { analyzeUrlSecurity } from '../utils/security';

interface PlayerViewProps {
  channel: Channel | null;
  playlists: CustomPlaylist[];
  targetPlaylistId: string;
  onSelectTargetPlaylist: (id: string) => void;
  onConfirmWorkingAndAdd: () => void;
  onSkip: () => void;
  onNext: () => void;
  onToggleFavorite: (channel: Channel) => void;
  onMarkStatus: (channelId: string, status: Channel['status'], reason: string) => void;
  onToast: (msg: string) => void;
}

export const PlayerView: React.FC<PlayerViewProps> = ({
  channel,
  playlists,
  targetPlaylistId,
  onSelectTargetPlaylist,
  onConfirmWorkingAndAdd,
  onSkip,
  onNext,
  onToggleFavorite,
  onMarkStatus,
  onToast,
}) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const containerRef = useRef<HTMLDivElement | null>(null);
  const hlsRef = useRef<Hls | null>(null);

  const [isPlaying, setIsPlaying] = useState(false);
  const [isMuted, setIsMuted] = useState(false);
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [errorDiag, setErrorDiag] = useState<{ title: string; detail: string } | null>(null);
  const [reloadNonce, setReloadNonce] = useState(0);

  useEffect(() => {
    const video = videoRef.current;
    if (hlsRef.current) {
      hlsRef.current.destroy();
      hlsRef.current = null;
    }
    setErrorDiag(null);
    setIsPlaying(false);

    if (!channel || !video) return;

    const sec = analyzeUrlSecurity(channel.url);
    if (sec.level === 'DANGEROUS') {
      setErrorDiag({
        title: 'Link bloqueado pela verificação de segurança',
        detail: sec.reasons.join(' '),
      });
      return;
    }

    if (window.location.protocol === 'https:' && channel.url.toLowerCase().startsWith('http://')) {
      setErrorDiag({
        title: 'Link HTTP bloqueado em página HTTPS',
        detail:
          'Navegadores bloqueiam links http:// dentro de páginas https:// por conteúdo misto. O canal não foi marcado como offline — use a versão Windows (.exe) ou Android (.apk).',
      });
      onMarkStatus(channel.id, 'UNVERIFIABLE', 'Link HTTP em página HTTPS');
      return;
    }

    const lower = channel.url.toLowerCase();
    const isHls = lower.includes('.m3u8') || !lower.match(/\.(mp4|webm|ogg)(\?|$)/);

    if (isHls && Hls.isSupported()) {
      const hls = new Hls({
        enableWorker: true,
        lowLatencyMode: true,
        xhrSetup: (xhr) => {
          if (channel.userAgent) xhr.setRequestHeader('X-MinhaTV-UA', channel.userAgent);
          if (channel.referrer) xhr.setRequestHeader('X-MinhaTV-Referer', channel.referrer);
        },
      });
      hlsRef.current = hls;
      hls.loadSource(channel.url);
      hls.attachMedia(video);
      hls.on(Hls.Events.MANIFEST_PARSED, () => {
        video.play().catch(() => {});
        onMarkStatus(channel.id, 'ONLINE', 'Reproduzido no player');
      });
      hls.on(Hls.Events.ERROR, (_ev, data) => {
        if (!data.fatal) return;
        const code = data.response?.code;
        if (data.type === Hls.ErrorTypes.NETWORK_ERROR) {
          if (!code || code === 0) {
            setErrorDiag({
              title: 'Bloqueio de CORS ou servidor inacessível',
              detail:
                'No navegador, servidores IPTV sem cabeçalho Access-Control-Allow-Origin são bloqueados por CORS. O canal não foi marcado como offline — tente no app Windows ou Android.',
            });
            onMarkStatus(channel.id, 'UNVERIFIABLE', 'Possível bloqueio de CORS no navegador');
          } else if (code === 401 || code === 403 || code === 429) {
            setErrorDiag({
              title: `Acesso recusado (HTTP ${code})`,
              detail: 'O servidor exige token, User-Agent ou Referer específico. Não foi marcado como offline.',
            });
            onMarkStatus(channel.id, 'UNVERIFIABLE', `HTTP ${code}`);
          } else {
            setErrorDiag({
              title: `Erro HTTP ${code} ao abrir fluxo`,
              detail: 'O servidor retornou erro ou canal indisponível.',
            });
            onMarkStatus(channel.id, 'OFFLINE', `HTTP ${code}`);
          }
        } else if (data.type === Hls.ErrorTypes.MEDIA_ERROR) {
          setErrorDiag({
            title: 'Formato ou codec não suportado neste navegador',
            detail:
              'O servidor respondeu, mas o codec de vídeo/áudio (ex.: HEVC/AC3 ou TS puro) não é suportado pelo navegador. Não foi marcado como offline.',
          });
          onMarkStatus(channel.id, 'UNVERIFIABLE', 'Formato não suportado no navegador');
        } else {
          setErrorDiag({
            title: 'Erro ao reproduzir fluxo',
            detail: 'Não foi possível decodificar este link no navegador.',
          });
        }
      });
    } else if (video.canPlayType('application/vnd.apple.mpegurl') || !isHls) {
      video.src = channel.url;
      video.play().catch(() => {});
    } else {
      setErrorDiag({
        title: 'Formato não suportado pelo navegador',
        detail: 'Use a versão Android (.apk) ou Windows (.exe) para fluxos nativos.',
      });
    }

    return () => {
      if (hlsRef.current) {
        hlsRef.current.destroy();
        hlsRef.current = null;
      }
    };
  }, [channel?.id, reloadNonce]);

  const togglePlay = () => {
    const v = videoRef.current;
    if (!v) return;
    if (v.paused) {
      v.play().catch(() => {});
    } else {
      v.pause();
    }
  };

  const toggleMute = () => {
    const v = videoRef.current;
    if (!v) return;
    v.muted = !v.muted;
    setIsMuted(v.muted);
  };

  const toggleFullscreen = () => {
    if (!document.fullscreenElement && containerRef.current) {
      containerRef.current.requestFullscreen().catch(() => {});
      setIsFullscreen(true);
    } else if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
      setIsFullscreen(false);
    }
  };

  return (
    <div
      ref={containerRef}
      className="flex h-full flex-col gap-3 rounded-2xl border border-slate-800 bg-[#121622] p-4"
    >
      <div className="relative aspect-video w-full overflow-hidden rounded-xl bg-black">
        {!channel ? (
          <div className="flex h-full flex-col items-center justify-center gap-2 p-6 text-center">
            <p className="text-base font-semibold text-slate-100">
              Selecione um canal para assistir e testar
            </p>
            <p className="text-xs text-slate-400">
              Use os botões grandes abaixo do vídeo ou atalhos do teclado (A, P, N, Espaço).
            </p>
          </div>
        ) : (
          <>
            <video
              ref={videoRef}
              className="h-full w-full object-contain"
              playsInline
              onPlay={() => setIsPlaying(true)}
              onPause={() => setIsPlaying(false)}
              onError={() => {
                if (!errorDiag) {
                  setErrorDiag({
                    title: 'Falha ao carregar fluxo de mídia',
                    detail:
                      'Verifique se há bloqueio de CORS, link HTTP em página HTTPS ou codec incompatível com o navegador.',
                  });
                }
              }}
            />

            {errorDiag && (
              <div className="absolute inset-0 flex flex-col items-center justify-center gap-2 bg-[#0B0D14]/90 p-5 text-center">
                <p className="text-sm font-bold text-amber-400">{errorDiag.title}</p>
                <p className="max-w-md text-xs text-slate-300">{errorDiag.detail}</p>
                <button
                  onClick={() => setReloadNonce((n) => n + 1)}
                  className="mt-2 inline-flex items-center gap-1.5 rounded-lg bg-cyan-400 px-3 py-1.5 text-xs font-semibold text-slate-950 hover:bg-cyan-300"
                >
                  <RefreshCw className="h-3.5 w-3.5" /> Tentar novamente
                </button>
              </div>
            )}

            <div className="absolute right-2 top-2 flex items-center gap-1.5">
              <button
                onClick={toggleFullscreen}
                aria-label="Tela cheia"
                className="rounded-lg bg-black/70 p-2 text-white hover:bg-black"
              >
                {isFullscreen ? <Minimize2 className="h-4 w-4" /> : <Maximize2 className="h-4 w-4" />}
              </button>
            </div>
          </>
        )}
      </div>

      {channel && (
        <>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="min-w-0 flex-1">
              <h3 className="truncate text-base font-bold text-white">{channel.name}</h3>
              <p className="truncate text-xs text-slate-400">
                {channel.groupTitle} •{' '}
                <span className="inline-flex items-center gap-1 text-cyan-400">
                  <Shield className="h-3 w-3" /> {channel.securitySummary || 'Verificado'}
                </span>
              </p>
            </div>
            <div className="flex items-center gap-1.5">
              <button
                onClick={togglePlay}
                className="rounded-lg bg-slate-800 p-2.5 text-cyan-400 hover:bg-slate-700"
                title="Play / Pausar (Espaço)"
              >
                {isPlaying ? <Pause className="h-4 w-4" /> : <Play className="h-4 w-4" />}
              </button>
              <button
                onClick={toggleMute}
                className="rounded-lg bg-slate-800 p-2.5 text-slate-200 hover:bg-slate-700"
                title="Mudo (M)"
              >
                {isMuted ? <VolumeX className="h-4 w-4" /> : <Volume2 className="h-4 w-4" />}
              </button>
              <button
                onClick={() => onToggleFavorite(channel)}
                className="rounded-lg bg-slate-800 p-2.5 hover:bg-slate-700"
                title="Favoritar (L)"
              >
                <Heart
                  className={`h-4 w-4 ${channel.isFavorite ? 'fill-rose-500 text-rose-500' : 'text-slate-300'}`}
                />
              </button>
              <button
                onClick={() => {
                  navigator.clipboard.writeText(channel.url);
                  onToast('Link copiado!');
                }}
                className="rounded-lg bg-slate-800 px-2.5 py-2 text-xs text-slate-200 hover:bg-slate-700"
              >
                <Copy className="inline h-3.5 w-3.5 mr-1" /> Link
              </button>
              <button
                onClick={() => {
                  navigator.clipboard.writeText(formatExtinfBlock(channel));
                  onToast('Bloco #EXTINF copiado!');
                }}
                className="rounded-lg bg-slate-800 px-2.5 py-2 text-xs text-slate-200 hover:bg-slate-700"
              >
                #EXTINF
              </button>
            </div>
          </div>

          <div className="flex items-center gap-2 text-xs text-slate-300">
            <span>Salvando em:</span>
            <select
              value={targetPlaylistId}
              onChange={(e) => onSelectTargetPlaylist(e.target.value)}
              className="rounded-lg border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-cyan-300"
            >
              {playlists.length === 0 ? (
                <option value="">Canais Funcionando (auto)</option>
              ) : (
                playlists.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}
                  </option>
                ))
              )}
            </select>
          </div>

          <div className="grid grid-cols-3 gap-2.5">
            <button
              onClick={onConfirmWorkingAndAdd}
              className="col-span-1 flex items-center justify-center gap-1.5 rounded-xl bg-emerald-500 px-3 py-3 text-sm font-bold text-slate-950 hover:bg-emerald-400"
            >
              <Check className="h-4 w-4" /> Funciona, adicionar
            </button>
            <button
              onClick={onSkip}
              className="flex items-center justify-center gap-1.5 rounded-xl border border-slate-700 bg-slate-800 px-3 py-3 text-sm font-semibold text-slate-200 hover:bg-slate-700"
            >
              <FastForward className="h-4 w-4" /> Pular
            </button>
            <button
              onClick={onNext}
              className="flex items-center justify-center gap-1.5 rounded-xl bg-cyan-500/20 px-3 py-3 text-sm font-semibold text-cyan-300 hover:bg-cyan-500/30"
            >
              <SkipForward className="h-4 w-4" /> Próximo
            </button>
          </div>

          <div className="rounded-lg bg-slate-900/90 px-3 py-2 font-mono text-[11px] text-slate-400">
            Atalhos PC: Espaço Pausa • A Funciona/Add • P Pular • N Próximo • F Tela cheia • L Favorito • M Mudo
          </div>
        </>
      )}
    </div>
  );
};
