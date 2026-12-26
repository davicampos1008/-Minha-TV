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
  X,
} from 'lucide-react';
import { Channel, CustomPlaylist } from '../types';
import { formatExtinfBlock, formatResolutionBadge } from '../utils/m3u';
import { analyzeUrlSecurity } from '../utils/security';

interface PlayerViewProps {
  channel: Channel | null;
  playlists: CustomPlaylist[];
  targetPlaylistId: string;
  onSelectTargetPlaylist: (id: string) => void;
  onConfirmWorkingAndAdd: () => void;
  onMarkNotWorkingAndNext: () => void;
  onSkip: () => void;
  onNext: () => void;
  onToggleFavorite: (channel: Channel) => void;
  onMarkStatus: (channelId: string, status: Channel['status'], reason: string) => void;
  onToast: (msg: string) => void;
}

const SHORTCUTS = [
  ['Espaço', 'Play / Pausa'],
  ['A', 'Funciona & Add'],
  ['X', 'Não funciona'],
  ['P', 'Pular'],
  ['N', 'Próximo'],
  ['F', 'Tela cheia'],
  ['L', 'Favoritar'],
  ['M', 'Mudo'],
] as const;

export const PlayerView: React.FC<PlayerViewProps> = ({
  channel,
  playlists,
  targetPlaylistId,
  onSelectTargetPlaylist,
  onConfirmWorkingAndAdd,
  onMarkNotWorkingAndNext,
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
    const onFsChange = () => setIsFullscreen(Boolean(document.fullscreenElement));
    document.addEventListener('fullscreenchange', onFsChange);
    return () => document.removeEventListener('fullscreenchange', onFsChange);
  }, []);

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

    const playUrl = channel.bestUrl || channel.url;
    const lower = playUrl.toLowerCase();
    const isHls = lower.includes('.m3u8') || !lower.match(/\.(mp4|webm|ogg|mkv)(\?|$)/);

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
      hls.loadSource(playUrl);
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
      video.src = playUrl;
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
    } else if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
    }
  };

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const tag = (e.target as HTMLElement)?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || !channel) return;
      if (e.code === 'Space') {
        e.preventDefault();
        togglePlay();
      } else if (e.key.toLowerCase() === 'm') {
        e.preventDefault();
        toggleMute();
      } else if (e.key.toLowerCase() === 'f') {
        e.preventDefault();
        toggleFullscreen();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [channel]);

  const resBadge = channel ? formatResolutionBadge(channel.resolution) : null;

  return (
    <div
      ref={containerRef}
      className="flex h-full flex-col justify-between gap-3 rounded-2xl border border-slate-800/90 bg-gradient-to-b from-[#131928] to-[#0D111C] p-4 shadow-2xl"
    >
      <div className="relative aspect-video w-full overflow-hidden rounded-xl border border-slate-800/80 bg-[#06080E] shadow-inner">
        {!channel ? (
          <div className="studio-ambient flex h-full flex-col items-center justify-center gap-4 p-6 text-center">
            <div className="relative">
              <div className="absolute -inset-3 rounded-3xl bg-cyan-400/20 blur-xl" />
              <img
                src="./app-icon.png"
                alt="Minha TV"
                className="relative h-16 w-16 rounded-2xl border border-cyan-400/30 shadow-lg"
              />
            </div>
            <div className="space-y-1">
              <p className="text-base font-bold tracking-tight text-white">
                Estúdio de Reprodução e Triagem
              </p>
              <p className="max-w-md text-xs text-slate-400">
                Selecione um canal ou VOD à esquerda para assistir ao vivo, checar qualidade e adicionar às suas playlists com divisões.
              </p>
            </div>
            <div className="flex flex-wrap items-center justify-center gap-2 pt-1">
              {SHORTCUTS.map(([key, label]) => (
                <div
                  key={key}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-slate-800 bg-[#0E1320]/90 px-2.5 py-1 text-[11px] text-slate-300"
                >
                  <kbd className="rounded bg-slate-800 px-1.5 py-0.5 font-mono text-[10px] font-bold text-cyan-300">
                    {key}
                  </kbd>
                  <span>{label}</span>
                </div>
              ))}
            </div>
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
              <div className="absolute inset-0 flex flex-col items-center justify-center gap-2 bg-[#0B0D14]/92 p-5 text-center backdrop-blur-sm">
                <p className="text-sm font-bold text-amber-400">{errorDiag.title}</p>
                <p className="max-w-md text-xs leading-relaxed text-slate-300">{errorDiag.detail}</p>
                <button
                  onClick={() => setReloadNonce((n) => n + 1)}
                  className="mt-2 inline-flex items-center gap-1.5 rounded-xl bg-cyan-400 px-4 py-2 text-xs font-bold text-slate-950 transition hover:bg-cyan-300"
                >
                  <RefreshCw className="h-3.5 w-3.5" /> Tentar novamente
                </button>
              </div>
            )}

            <div className="pointer-events-none absolute left-3 top-3 flex items-center gap-1.5">
              {isPlaying && (
                <span className="inline-flex items-center gap-1.5 rounded-full border border-emerald-400/30 bg-black/70 px-2.5 py-1 text-[10px] font-bold uppercase tracking-wider text-emerald-300 backdrop-blur">
                  <span className="h-1.5 w-1.5 animate-pulse rounded-full bg-emerald-400" />
                  Em execução
                </span>
              )}
              {resBadge && (
                <span className="rounded-full border border-cyan-400/30 bg-black/70 px-2 py-1 text-[10px] font-bold text-cyan-300 backdrop-blur">
                  {resBadge}
                </span>
              )}
            </div>

            <div className="absolute right-3 top-3 flex items-center gap-1.5">
              <button
                onClick={toggleFullscreen}
                aria-label="Tela cheia"
                className="rounded-xl border border-white/10 bg-black/70 p-2 text-white backdrop-blur transition hover:bg-black"
              >
                {isFullscreen ? <Minimize2 className="h-4 w-4" /> : <Maximize2 className="h-4 w-4" />}
              </button>
            </div>
          </>
        )}
      </div>

      {channel && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-800/80 bg-[#0D111C]/90 px-3.5 py-2.5">
            <div className="flex min-w-0 flex-1 items-center gap-3">
              {channel.logoUrl ? (
                <img
                  src={channel.logoUrl}
                  alt={channel.name}
                  className="h-11 w-11 shrink-0 rounded-xl border border-slate-800 bg-slate-900 object-contain p-1"
                />
              ) : (
                <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-cyan-500/20 bg-cyan-500/10 text-xs font-extrabold text-cyan-300">
                  {channel.name.slice(0, 2).toUpperCase()}
                </div>
              )}
              <div className="min-w-0 flex-1">
                <div className="flex items-center gap-2">
                  <h3 className="truncate text-base font-bold text-white">{channel.name}</h3>
                  {(() => {
                    const cur = channel.curationStatus || 'PENDING';
                    return (
                      <span
                        className={`shrink-0 rounded-full px-2 py-0.5 text-[10px] font-bold ${
                          cur === 'ADDED'
                            ? 'bg-emerald-500/20 text-emerald-300'
                            : cur === 'NOT_WORKING'
                              ? 'bg-rose-500/20 text-rose-300'
                              : 'bg-amber-500/20 text-amber-300'
                        }`}
                      >
                        {cur === 'ADDED' ? 'Adicionado' : cur === 'NOT_WORKING' ? 'Não funciona' : 'Pendente'}
                      </span>
                    );
                  })()}
                  {channel.score && channel.score > 0 ? (
                    <span className="shrink-0 rounded-md bg-emerald-500/15 px-1.5 py-0.5 text-[10px] font-bold text-emerald-300">
                      {Math.round(channel.score)} pts
                    </span>
                  ) : null}
                </div>
                <p className="mt-0.5 flex flex-wrap items-center gap-1.5 truncate text-xs text-slate-400">
                  <span className="rounded bg-slate-800 px-1.5 py-0.5 text-[11px] text-slate-200">
                    {channel.groupTitle}
                  </span>
                  {channel.latencyMs ? <span>{channel.latencyMs}ms</span> : null}
                  <span className="inline-flex items-center gap-1 text-cyan-400">
                    <Shield className="h-3 w-3" /> {channel.securitySummary || 'Verificado'}
                  </span>
                </p>
              </div>
            </div>

            <div className="flex items-center gap-1.5">
              <button
                onClick={togglePlay}
                className="rounded-xl bg-cyan-400/15 p-2.5 text-cyan-300 transition hover:bg-cyan-400/25"
                title="Play / Pausar (Espaço)"
              >
                {isPlaying ? <Pause className="h-4 w-4" /> : <Play className="h-4 w-4" />}
              </button>
              <button
                onClick={toggleMute}
                className="rounded-xl bg-slate-800/90 p-2.5 text-slate-200 transition hover:bg-slate-700"
                title="Mudo (M)"
              >
                {isMuted ? <VolumeX className="h-4 w-4" /> : <Volume2 className="h-4 w-4" />}
              </button>
              <button
                onClick={() => onToggleFavorite(channel)}
                className="rounded-xl bg-slate-800/90 p-2.5 transition hover:bg-slate-700"
                title="Favoritar (L)"
              >
                <Heart
                  className={`h-4 w-4 ${channel.isFavorite ? 'fill-rose-500 text-rose-500' : 'text-slate-300'}`}
                />
              </button>
              <button
                onClick={() => {
                  navigator.clipboard.writeText(channel.bestUrl || channel.url);
                  onToast('Link copiado!');
                }}
                className="rounded-xl bg-slate-800/90 px-3 py-2 text-xs font-medium text-slate-200 transition hover:bg-slate-700"
              >
                <Copy className="mr-1 inline h-3.5 w-3.5" /> Link
              </button>
              <button
                onClick={() => {
                  navigator.clipboard.writeText(formatExtinfBlock(channel));
                  onToast('Bloco #EXTINF copiado!');
                }}
                className="rounded-xl bg-slate-800/90 px-3 py-2 text-xs font-medium text-slate-200 transition hover:bg-slate-700"
              >
                #EXTINF
              </button>
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-300">
            <div className="flex items-center gap-2">
              <span className="text-slate-400">Salvando em:</span>
              <select
                value={targetPlaylistId}
                onChange={(e) => onSelectTargetPlaylist(e.target.value)}
                className="rounded-xl border border-slate-700/80 bg-[#0B0D14] px-3 py-1.5 text-xs font-medium text-cyan-300"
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

            <div className="hidden items-center gap-2 font-mono text-[10px] text-slate-500 xl:flex">
              <span>Espaço: Pausa</span>
              <span>•</span>
              <span>A: Add</span>
              <span>•</span>
              <span>X: Não func.</span>
              <span>•</span>
              <span>P: Pular</span>
              <span>•</span>
              <span>N: Próx</span>
              <span>•</span>
              <span>F: Full</span>
            </div>
          </div>

          <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-4">
            <button
              onClick={onConfirmWorkingAndAdd}
              className="flex items-center justify-center gap-1.5 rounded-xl bg-emerald-400 px-3 py-3 text-xs font-bold text-slate-950 shadow-lg shadow-emerald-500/15 transition hover:bg-emerald-300"
            >
              <Check className="h-4 w-4 shrink-0" /> Funciona, adicionar
            </button>
            <button
              onClick={onMarkNotWorkingAndNext}
              className="flex items-center justify-center gap-1.5 rounded-xl border border-rose-500/40 bg-rose-500/15 px-3 py-3 text-xs font-bold text-rose-300 transition hover:bg-rose-500/25"
            >
              <X className="h-4 w-4 shrink-0" /> Não funciona
            </button>
            <button
              onClick={onSkip}
              className="flex items-center justify-center gap-1.5 rounded-xl border border-slate-700 bg-slate-800/90 px-3 py-3 text-xs font-semibold text-slate-200 transition hover:bg-slate-700"
            >
              <FastForward className="h-4 w-4 shrink-0" /> Pular (Pendente)
            </button>
            <button
              onClick={onNext}
              className="flex items-center justify-center gap-1.5 rounded-xl border border-cyan-500/30 bg-cyan-500/15 px-3 py-3 text-xs font-semibold text-cyan-300 transition hover:bg-cyan-500/25"
            >
              <SkipForward className="h-4 w-4 shrink-0" /> Próximo
            </button>
          </div>
        </div>
      )}
    </div>
  );
};
