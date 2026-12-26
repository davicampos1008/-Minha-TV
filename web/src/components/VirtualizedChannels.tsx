import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Check, Copy, Heart, Pause, Play, Plus, Search, Shield, Square, X, Zap } from 'lucide-react';
import {
  BatchTestProgress,
  Channel,
  ChannelStatus,
  CurationStatus,
  CustomPlaylist,
  PlaylistSource,
} from '../types';
import { formatExtinfBlock, formatResolutionBadge } from '../utils/m3u';

interface VirtualizedChannelsProps {
  channels: Channel[];
  sources: PlaylistSource[];
  selectedSourceId: string;
  onSelectSourceId: (id: string) => void;
  activeChannelId: string | null;
  playlists: CustomPlaylist[];
  batchProgress: BatchTestProgress;
  onPlayChannel: (ch: Channel) => void;
  onToggleFavorite: (ch: Channel) => void;
  onSetChannelCuration: (channelId: string, curation: CurationStatus) => void;
  onAddToPlaylist: (playlistId: string, ch: Channel, targetDivision?: string) => void;
  onCreatePlaylistAndAdd: (playlistName: string, ch: Channel, targetDivision?: string) => void;
  onStartBatchTest: (concurrency: number, timeoutSec: number, onlyUnchecked: boolean) => void;
  onToggleBatchPause: () => void;
  onCancelBatchTest: () => void;
  onGoImport: () => void;
  onToast: (msg: string) => void;
}

const ROW_HEIGHT = 86;

export const VirtualizedChannels: React.FC<VirtualizedChannelsProps> = ({
  channels,
  sources,
  selectedSourceId,
  onSelectSourceId,
  activeChannelId,
  playlists,
  batchProgress,
  onPlayChannel,
  onToggleFavorite,
  onSetChannelCuration,
  onAddToPlaylist,
  onCreatePlaylistAndAdd,
  onStartBatchTest,
  onToggleBatchPause,
  onCancelBatchTest,
  onGoImport,
  onToast,
}) => {
  const [query, setQuery] = useState('');
  const [groupFilter, setGroupFilter] = useState<string>('ALL');
  const [statusFilter, setStatusFilter] = useState<ChannelStatus | 'ALL'>('ALL');
  const [curationFilter, setCurationFilter] = useState<CurationStatus | 'ALL'>('ALL');
  const [onlyFav, setOnlyFav] = useState(false);
  const [sortByScore, setSortByScore] = useState(false);
  const [scrollTop, setScrollTop] = useState(0);
  const [showBatchModal, setShowBatchModal] = useState(false);
  const [concurrency, setConcurrency] = useState(6);
  const [timeoutSec, setTimeoutSec] = useState(6);
  const [onlyUnchecked, setOnlyUnchecked] = useState(false);
  const [pickerChannel, setPickerChannel] = useState<Channel | null>(null);
  const [pickerNewName, setPickerNewName] = useState('');
  const [pickerDivision, setPickerDivision] = useState('');

  const knownDivisions = useMemo(() => {
    const set = new Set<string>();
    for (const p of playlists) {
      for (const d of p.divisions || []) set.add(d);
    }
    return Array.from(set);
  }, [playlists]);

  const listContainerRef = useRef<HTMLDivElement | null>(null);
  const [viewportHeight, setViewportHeight] = useState(640);

  useEffect(() => {
    const el = listContainerRef.current;
    if (!el) return;
    const update = () => {
      if (el.clientHeight > 0) setViewportHeight(el.clientHeight);
    };
    update();
    if (typeof ResizeObserver !== 'undefined') {
      const obs = new ResizeObserver(update);
      obs.observe(el);
      return () => obs.disconnect();
    }
    window.addEventListener('resize', update);
    return () => window.removeEventListener('resize', update);
  }, []);

  const scopedBySource = useMemo(() => {
    if (selectedSourceId === 'ALL') return channels;
    return channels.filter((c) => c.sourceId === selectedSourceId);
  }, [channels, selectedSourceId]);

  const curationCounts = useMemo(() => {
    let pending = 0;
    let added = 0;
    let notWorking = 0;
    for (const c of scopedBySource) {
      const cur = c.curationStatus || 'PENDING';
      if (cur === 'ADDED') added++;
      else if (cur === 'NOT_WORKING') notWorking++;
      else pending++;
    }
    return {
      total: scopedBySource.length,
      pending,
      added,
      notWorking,
    };
  }, [scopedBySource]);

  const groups = useMemo(() => {
    const set = new Set<string>();
    for (const c of scopedBySource) set.add(c.groupTitle);
    return Array.from(set).sort();
  }, [scopedBySource]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const list = scopedBySource.filter((c) => {
      if (groupFilter !== 'ALL' && c.groupTitle !== groupFilter) return false;
      if (statusFilter !== 'ALL' && c.status !== statusFilter) return false;
      const cur = c.curationStatus || 'PENDING';
      if (curationFilter !== 'ALL' && cur !== curationFilter) return false;
      if (onlyFav && !c.isFavorite) return false;
      if (q) {
        return (
          c.name.toLowerCase().includes(q) ||
          c.groupTitle.toLowerCase().includes(q) ||
          c.tvgId.toLowerCase().includes(q)
        );
      }
      return true;
    });
    if (!sortByScore) return list;
    return [...list].sort((a, b) => {
      const ao = a.status === 'ONLINE' ? 1 : 0;
      const bo = b.status === 'ONLINE' ? 1 : 0;
      if (bo !== ao) return bo - ao;
      const diff = (b.score || 0) - (a.score || 0);
      if (diff !== 0) return diff;
      return (a.latencyMs ?? 999999) - (b.latencyMs ?? 999999);
    });
  }, [scopedBySource, query, groupFilter, statusFilter, curationFilter, onlyFav, sortByScore]);

  const startIndex = Math.max(0, Math.floor(scrollTop / ROW_HEIGHT) - 5);
  const endIndex = Math.min(filtered.length, Math.ceil((scrollTop + viewportHeight) / ROW_HEIGHT) + 8);
  const visibleRows = filtered.slice(startIndex, endIndex);

  if (channels.length === 0) {
    return (
      <div className="flex h-full flex-col items-center justify-center gap-3 p-8 text-center">
        <h2 className="text-xl font-bold text-white">Nenhum canal importado ainda</h2>
        <p className="max-w-sm text-sm text-slate-400">
          O Minha TV começa vazio. Importe sua lista pessoal por link, arquivo .m3u/.m3u8 ou texto colado.
        </p>
        <button
          onClick={onGoImport}
          className="rounded-xl bg-cyan-400 px-5 py-2.5 text-sm font-bold text-slate-950 hover:bg-cyan-300"
        >
          Importar primeira playlist
        </button>
      </div>
    );
  }

  return (
    <div className="flex h-full flex-col gap-3 p-3">
      <div className="flex gap-2">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
          <input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Buscar canal, grupo ou tvg-id..."
            className="w-full rounded-xl border border-slate-700 bg-[#121622] py-2 pl-9 pr-3 text-sm text-white placeholder-slate-500"
          />
        </div>
        <button
          onClick={() => setShowBatchModal(true)}
          disabled={batchProgress.isRunning}
          className="inline-flex items-center gap-1.5 rounded-xl bg-cyan-500/20 px-3 py-2 text-xs font-semibold text-cyan-300 hover:bg-cyan-500/30 disabled:opacity-50"
        >
          <Zap className="h-4 w-4" /> Testar lote
        </button>
      </div>

      {/* Separation & Saved Playlist Bar */}
      <div className="space-y-2 rounded-xl border border-slate-800/80 bg-[#121726]/80 p-2.5">
        {sources.length > 0 && (
          <div className="flex items-center gap-2 text-xs">
            <span className="shrink-0 font-semibold text-slate-400">Playlist aberta:</span>
            <select
              value={selectedSourceId}
              onChange={(e) => {
                onSelectSourceId(e.target.value);
                setGroupFilter('ALL');
              }}
              className="min-w-0 flex-1 rounded-lg border border-slate-700 bg-[#0B0D14] px-2.5 py-1 text-xs font-medium text-cyan-300"
            >
              <option value="ALL">Todas as playlists salvas ({channels.length})</option>
              {sources.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name} ({s.channelCount})
                </option>
              ))}
            </select>
          </div>
        )}

        <div className="flex flex-wrap gap-1.5 text-[11px]">
          <button
            onClick={() => setCurationFilter('ALL')}
            className={`rounded-lg px-2.5 py-1 font-semibold transition ${
              curationFilter === 'ALL'
                ? 'bg-cyan-400 text-slate-950'
                : 'bg-slate-800/90 text-slate-300 hover:bg-slate-700'
            }`}
          >
            Todos ({curationCounts.total})
          </button>
          <button
            onClick={() => setCurationFilter('PENDING')}
            className={`rounded-lg px-2.5 py-1 font-semibold transition ${
              curationFilter === 'PENDING'
                ? 'bg-amber-400 text-slate-950'
                : 'bg-amber-500/15 text-amber-300 hover:bg-amber-500/25'
            }`}
          >
            Pendentes ({curationCounts.pending})
          </button>
          <button
            onClick={() => setCurationFilter('ADDED')}
            className={`rounded-lg px-2.5 py-1 font-semibold transition ${
              curationFilter === 'ADDED'
                ? 'bg-emerald-400 text-slate-950'
                : 'bg-emerald-500/15 text-emerald-300 hover:bg-emerald-500/25'
            }`}
          >
            Adicionados ({curationCounts.added})
          </button>
          <button
            onClick={() => setCurationFilter('NOT_WORKING')}
            className={`rounded-lg px-2.5 py-1 font-semibold transition ${
              curationFilter === 'NOT_WORKING'
                ? 'bg-rose-400 text-slate-950'
                : 'bg-rose-500/15 text-rose-300 hover:bg-rose-500/25'
            }`}
          >
            Não funciona ({curationCounts.notWorking})
          </button>
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-1.5 text-xs">
        <select
          value={groupFilter}
          onChange={(e) => setGroupFilter(e.target.value)}
          className="max-w-[170px] rounded-lg border border-slate-700 bg-[#121622] px-2.5 py-1.5 text-slate-200"
        >
          <option value="ALL">Todos grupos ({groups.length})</option>
          {groups.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>

        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value as ChannelStatus | 'ALL')}
          className="rounded-lg border border-slate-700 bg-[#121622] px-2.5 py-1.5 text-slate-200"
        >
          <option value="ALL">Todos status</option>
          <option value="ONLINE">Online</option>
          <option value="OFFLINE">Offline</option>
          <option value="UNVERIFIABLE">Não verificável</option>
          <option value="UNCHECKED">Não testado</option>
        </select>

        <button
          onClick={() => setOnlyFav((v) => !v)}
          className={`rounded-lg px-2.5 py-1.5 font-medium ${
            onlyFav ? 'bg-rose-500/20 text-rose-300' : 'bg-slate-800 text-slate-300'
          }`}
        >
          ★ Favoritos
        </button>

        <button
          onClick={() => setSortByScore((v) => !v)}
          className={`rounded-lg px-2.5 py-1.5 font-medium ${
            sortByScore ? 'bg-cyan-400/20 text-cyan-300' : 'bg-slate-800 text-slate-300'
          }`}
        >
          ⚡ Por Score
        </button>

        <span className="ml-auto text-slate-400">
          {filtered.length.toLocaleString('pt-BR')} de {scopedBySource.length.toLocaleString('pt-BR')}
        </span>
      </div>

      {batchProgress.isRunning && (
        <div className="rounded-xl border border-slate-700 bg-[#1A2032] p-3">
          <div className="flex items-center justify-between text-xs">
            <span className="font-semibold text-white">
              {batchProgress.isPaused ? 'Pausado' : 'Testando'}: {batchProgress.completed}/{batchProgress.total}
            </span>
            <div className="flex gap-1.5">
              <button onClick={onToggleBatchPause} className="rounded bg-slate-700 p-1.5 text-cyan-300">
                {batchProgress.isPaused ? <Play className="h-3.5 w-3.5" /> : <Pause className="h-3.5 w-3.5" />}
              </button>
              <button onClick={onCancelBatchTest} className="rounded bg-slate-700 p-1.5 text-rose-400">
                <Square className="h-3.5 w-3.5" />
              </button>
            </div>
          </div>
          <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-slate-800">
            <div
              className="h-full bg-cyan-400 transition-all"
              style={{
                width: `${batchProgress.total ? (batchProgress.completed / batchProgress.total) * 100 : 0}%`,
              }}
            />
          </div>
          <div className="mt-1.5 flex gap-3 text-[11px]">
            <span className="text-emerald-400">Online: {batchProgress.onlineCount}</span>
            <span className="text-rose-400">Offline: {batchProgress.offlineCount}</span>
            <span className="text-amber-400">Não verificável: {batchProgress.unverifiableCount}</span>
          </div>
        </div>
      )}

      {/* Virtualized container smooth at 20k+ channels */}
      <div
        ref={listContainerRef}
        onScroll={(e) => setScrollTop(e.currentTarget.scrollTop)}
        className="relative flex-1 overflow-y-auto pr-1"
      >
        <div style={{ height: filtered.length * ROW_HEIGHT, position: 'relative' }}>
          {visibleRows.map((ch, idx) => {
            const top = (startIndex + idx) * ROW_HEIGHT;
            const isActive = ch.id === activeChannelId;
            return (
              <div
                key={ch.id}
                style={{ position: 'absolute', top, left: 0, right: 0, height: ROW_HEIGHT - 6 }}
                className={`flex items-center gap-2.5 rounded-xl border px-3 transition-all ${
                  isActive
                    ? 'border-cyan-400/70 bg-gradient-to-r from-[#1A253D] to-[#131928] shadow-[0_0_18px_rgba(34,211,238,0.12)]'
                    : 'border-slate-800/80 bg-[#121726]/90 hover:border-slate-700 hover:bg-[#161D30]'
                }`}
              >
                <button
                  onClick={() => onPlayChannel(ch)}
                  className="flex min-w-0 flex-1 items-center gap-2.5 text-left"
                >
                  {ch.logoUrl ? (
                    <img
                      src={ch.logoUrl}
                      alt={ch.name}
                      className="h-10 w-10 shrink-0 rounded-lg bg-slate-900 object-contain p-1"
                    />
                  ) : (
                    <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-slate-800 text-xs font-bold text-cyan-400">
                      {ch.name.slice(0, 2).toUpperCase()}
                    </div>
                  )}
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-1.5">
                      <span className="truncate text-sm font-semibold text-white">{ch.name}</span>
                      {(() => {
                        const cur = ch.curationStatus || 'PENDING';
                        return (
                          <span
                            className={`shrink-0 rounded-full px-1.5 py-0.5 text-[10px] font-semibold ${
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
                    </div>
                    <div className="flex items-center gap-2 text-[11px] text-slate-400">
                      <span className="truncate">{ch.groupTitle}</span>
                      <span
                        className={
                          ch.status === 'ONLINE'
                            ? 'text-emerald-400'
                            : ch.status === 'OFFLINE'
                              ? 'text-rose-400'
                              : ch.status === 'UNVERIFIABLE'
                                ? 'text-amber-400'
                                : 'text-slate-500'
                        }
                      >
                        • {ch.status === 'ONLINE' ? `Online${ch.latencyMs ? ` (${ch.latencyMs}ms)` : ''}` : ch.status === 'OFFLINE' ? 'Offline' : ch.status === 'UNVERIFIABLE' ? 'Não verificável' : 'Não testado'}
                      </span>
                      {formatResolutionBadge(ch.resolution) && (
                        <span className="rounded bg-cyan-500/15 px-1 text-[10px] font-semibold text-cyan-300">
                          {formatResolutionBadge(ch.resolution)}
                        </span>
                      )}
                      {ch.score && ch.score > 0 ? (
                        <span className="rounded bg-emerald-500/15 px-1 text-[10px] font-semibold text-emerald-300">
                          {Math.round(ch.score)} pts
                        </span>
                      ) : null}
                      <Shield
                        className={`h-3 w-3 shrink-0 ${
                          ch.securityLevel === 'SAFE'
                            ? 'text-emerald-400'
                            : ch.securityLevel === 'WARNING'
                              ? 'text-amber-400'
                              : 'text-rose-500'
                        }`}
                      />
                    </div>
                  </div>
                </button>

                <button
                  onClick={() =>
                    onSetChannelCuration(
                      ch.id,
                      (ch.curationStatus || 'PENDING') === 'NOT_WORKING' ? 'PENDING' : 'NOT_WORKING'
                    )
                  }
                  title={
                    (ch.curationStatus || 'PENDING') === 'NOT_WORKING'
                      ? 'Voltar para Pendente'
                      : 'Marcar como Não funciona'
                  }
                  aria-label="Marcar como Não funciona"
                  className={`rounded-lg p-1.5 hover:bg-slate-800 ${
                    (ch.curationStatus || 'PENDING') === 'NOT_WORKING'
                      ? 'bg-rose-500/20 text-rose-400'
                      : 'text-slate-400 hover:text-rose-400'
                  }`}
                >
                  {(ch.curationStatus || 'PENDING') === 'NOT_WORKING' ? (
                    <Check className="h-4 w-4" />
                  ) : (
                    <X className="h-4 w-4" />
                  )}
                </button>
                <button
                  onClick={() => onToggleFavorite(ch)}
                  aria-label="Favoritar"
                  className="rounded-lg p-1.5 hover:bg-slate-800"
                >
                  <Heart className={`h-4 w-4 ${ch.isFavorite ? 'fill-rose-500 text-rose-500' : 'text-slate-400'}`} />
                </button>
                <button
                  onClick={() => setPickerChannel(ch)}
                  aria-label="Adicionar à playlist"
                  className="rounded-lg p-1.5 text-cyan-400 hover:bg-slate-800"
                >
                  <Plus className="h-4 w-4" />
                </button>
                <button
                  onClick={() => {
                    navigator.clipboard.writeText(formatExtinfBlock(ch));
                    onToast('Bloco #EXTINF copiado!');
                  }}
                  title="Copiar #EXTINF completo"
                  className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-800"
                >
                  <Copy className="h-4 w-4" />
                </button>
              </div>
            );
          })}
        </div>
      </div>

      {showBatchModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4">
          <div className="w-full max-w-md space-y-4 rounded-2xl border border-slate-700 bg-[#121622] p-5">
            <h3 className="text-lg font-bold text-white">Teste automático em lote</h3>
            <label className="block text-xs text-slate-300">
              Conexões simultâneas: <strong>{concurrency}</strong>
              <input
                type="range"
                min={1}
                max={20}
                value={concurrency}
                onChange={(e) => setConcurrency(Number(e.target.value))}
                className="mt-1 w-full"
              />
            </label>
            <label className="block text-xs text-slate-300">
              Tempo limite (segundos): <strong>{timeoutSec}s</strong>
              <input
                type="range"
                min={2}
                max={15}
                value={timeoutSec}
                onChange={(e) => setTimeoutSec(Number(e.target.value))}
                className="mt-1 w-full"
              />
            </label>
            <label className="flex items-center gap-2 text-xs text-slate-200">
              <input
                type="checkbox"
                checked={onlyUnchecked}
                onChange={(e) => setOnlyUnchecked(e.target.checked)}
              />
              Testar apenas canais não verificados
            </label>
            <div className="flex justify-end gap-2">
              <button
                onClick={() => setShowBatchModal(false)}
                className="rounded-lg px-4 py-2 text-xs text-slate-300 hover:bg-slate-800"
              >
                Cancelar
              </button>
              <button
                onClick={() => {
                  setShowBatchModal(false);
                  onStartBatchTest(concurrency, timeoutSec, onlyUnchecked);
                }}
                className="rounded-lg bg-cyan-400 px-4 py-2 text-xs font-bold text-slate-950"
              >
                Iniciar ({filtered.length})
              </button>
            </div>
          </div>
        </div>
      )}

      {pickerChannel && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4">
          <div className="w-full max-w-sm space-y-3 rounded-2xl border border-slate-700 bg-[#121622] p-5">
            <h3 className="text-base font-bold text-white">Adicionar &quot;{pickerChannel.name}&quot;</h3>
            <div className="space-y-1.5">
              <input
                value={pickerDivision}
                onChange={(e) => setPickerDivision(e.target.value)}
                placeholder="Divisão / Categoria (opcional — vazio usa original)"
                className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-xs text-white"
              />
              {knownDivisions.length > 0 && (
                <div className="flex flex-wrap gap-1">
                  <button
                    onClick={() => setPickerDivision('')}
                    className={`rounded-lg px-2 py-0.5 text-[11px] ${
                      !pickerDivision ? 'bg-cyan-400 font-semibold text-slate-950' : 'bg-slate-800 text-slate-300'
                    }`}
                  >
                    Original
                  </button>
                  {knownDivisions.map((d) => (
                    <button
                      key={d}
                      onClick={() => setPickerDivision(d)}
                      className={`rounded-lg px-2 py-0.5 text-[11px] ${
                        pickerDivision.toLowerCase() === d.toLowerCase()
                          ? 'bg-cyan-400 font-semibold text-slate-950'
                          : 'bg-slate-800 text-slate-300'
                      }`}
                    >
                      {d}
                    </button>
                  ))}
                </div>
              )}
            </div>
            {playlists.length > 0 && (
              <div className="max-h-44 space-y-1.5 overflow-y-auto">
                {playlists.map((p) => (
                  <button
                    key={p.id}
                    onClick={() => {
                      const div = pickerDivision.trim() || undefined;
                      onAddToPlaylist(p.id, pickerChannel, div);
                      setPickerDivision('');
                      setPickerChannel(null);
                    }}
                    className="flex w-full items-center justify-between rounded-lg bg-slate-800 px-3 py-2.5 text-sm text-white hover:bg-slate-700"
                  >
                    <div className="text-left">
                      <div>{p.name}</div>
                      {p.divisions && p.divisions.length > 0 && (
                        <div className="text-[10px] text-cyan-300">Divisões: {p.divisions.join(', ')}</div>
                      )}
                    </div>
                    <span className="text-xs text-slate-400">{p.entries.length} canais</span>
                  </button>
                ))}
              </div>
            )}
            <div className="space-y-2 border-t border-slate-800 pt-2">
              <input
                value={pickerNewName}
                onChange={(e) => setPickerNewName(e.target.value)}
                placeholder="Ou digite o nome de uma nova playlist..."
                className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-xs text-white"
              />
              <div className="flex justify-end gap-2">
                <button
                  onClick={() => setPickerChannel(null)}
                  className="rounded-lg px-3 py-1.5 text-xs text-slate-300 hover:bg-slate-800"
                >
                  Fechar
                </button>
                <button
                  onClick={() => {
                    const div = pickerDivision.trim() || undefined;
                    onCreatePlaylistAndAdd(pickerNewName.trim() || 'Minha Playlist', pickerChannel, div);
                    setPickerNewName('');
                    setPickerDivision('');
                    setPickerChannel(null);
                  }}
                  className="rounded-lg bg-cyan-400 px-3 py-1.5 text-xs font-bold text-slate-950"
                >
                  Criar e adicionar
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
