import React, { useMemo, useState } from 'react';
import {
  Check,
  Download,
  Edit3,
  FolderPlus,
  GripVertical,
  Heart,
  Plus,
  Share2,
  Sparkles,
  Trash2,
  Upload,
  X,
} from 'lucide-react';
import { Channel, CurationStatus, CustomPlaylist } from '../types';
import { formatResolutionBadge, serializePlaylistToM3u } from '../utils/m3u';

interface PlaylistsViewProps {
  playlists: CustomPlaylist[];
  channelsById: Map<string, Channel>;
  onCreatePlaylist: (name: string, divisions?: string[]) => void;
  onCreateFromFavorites: (name: string) => void;
  onCreateCleanPlaylist: (name: string, minScore: number) => void;
  onSetPlaylistEpgUrl: (playlistId: string, epgUrl: string) => void;
  onRenamePlaylist: (id: string, name: string) => void;
  onDeletePlaylist: (id: string) => void;
  onAddDivision: (playlistId: string, divisionName: string) => void;
  onRemoveDivision: (playlistId: string, divisionName: string) => void;
  onMoveEntryDivision: (playlistId: string, entryId: string, divisionName: string) => void;
  onGroupByDivision: (playlistId: string) => void;
  onReorder: (playlistId: string, fromIdx: number, toIdx: number) => void;
  onEditEntry: (playlistId: string, entryId: string, name: string, group: string, logo: string) => void;
  onRemoveEntry: (playlistId: string, entryId: string) => void;
  onRemoveDuplicates: (playlistId: string) => void;
  onPlayChannel: (ch: Channel) => void;
  onSetChannelCuration?: (channelId: string, curation: CurationStatus) => void;
  onExportBackup: () => void;
  onRestoreBackup: (json: string) => void;
}

const DIVISION_PRESETS = ['TV Ao Vivo', 'Esportes', 'Filmes', 'Séries', 'Infantil', 'Notícias'];

export const PlaylistsView: React.FC<PlaylistsViewProps> = ({
  playlists,
  channelsById,
  onCreatePlaylist,
  onCreateFromFavorites,
  onCreateCleanPlaylist,
  onSetPlaylistEpgUrl,
  onRenamePlaylist,
  onDeletePlaylist,
  onAddDivision,
  onRemoveDivision,
  onMoveEntryDivision,
  onGroupByDivision,
  onReorder,
  onEditEntry,
  onRemoveEntry,
  onRemoveDuplicates,
  onPlayChannel,
  onSetChannelCuration,
  onExportBackup,
  onRestoreBackup,
}) => {
  const [selectedId, setSelectedId] = useState<string>(playlists[0]?.id || '');
  const [category, setCategory] = useState<string>('ALL');
  const [entryCurationFilter, setEntryCurationFilter] = useState<CurationStatus | 'ALL'>('ALL');
  const [dragIdx, setDragIdx] = useState<number | null>(null);
  const [editing, setEditing] = useState<{ entryId: string; name: string; group: string; logo: string } | null>(null);

  const [showCreateModal, setShowCreateModal] = useState(false);
  const [newListName, setNewListName] = useState('');
  const [selectedPresets, setSelectedPresets] = useState<string[]>([]);
  const [customDivsText, setCustomDivsText] = useState('');
  const [newDivisionInput, setNewDivisionInput] = useState('');
  const [showNewDivisionInput, setShowNewDivisionInput] = useState(false);
  const [renameModal, setRenameModal] = useState<{ id: string; name: string } | null>(null);
  const [showCleanModal, setShowCleanModal] = useState(false);
  const [cleanName, setCleanName] = useState('Lista Limpa Online');
  const [cleanMinScore, setCleanMinScore] = useState(0);
  const [epgModal, setEpgModal] = useState<{ id: string; url: string } | null>(null);

  const active = playlists.find((p) => p.id === selectedId) || playlists[0] || null;

  const categories = useMemo(() => {
    if (!active) return [];
    const defined = active.divisions || [];
    const fromEntries = active.entries.map((e) => e.customGroup || 'Sem grupo');
    const seen = new Set<string>();
    const out: string[] = [];
    for (const c of [...defined, ...fromEntries]) {
      const clean = c.trim();
      if (!clean) continue;
      const key = clean.toLowerCase();
      if (!seen.has(key)) {
        seen.add(key);
        out.push(clean);
      }
    }
    return out;
  }, [active]);

  const categoryCounts = useMemo(() => {
    const map = new Map<string, number>();
    if (!active) return map;
    for (const e of active.entries) {
      const key = (e.customGroup || 'Sem grupo').toLowerCase();
      map.set(key, (map.get(key) || 0) + 1);
    }
    return map;
  }, [active]);

  const visibleEntries = useMemo(() => {
    if (!active) return [];
    return active.entries.filter((e) => {
      const matchesCat = category === 'ALL' || (e.customGroup || 'Sem grupo').toLowerCase() === category.toLowerCase();
      const ch = channelsById.get(e.channelId);
      const cur = ch?.curationStatus || 'ADDED';
      const matchesCur = entryCurationFilter === 'ALL' || cur === entryCurationFilter;
      return matchesCat && matchesCur;
    });
  }, [active, category, entryCurationFilter, channelsById]);

  const exportM3u = () => {
    if (!active) return;
    const rows = active.entries
      .map((e) => {
        const ch = channelsById.get(e.channelId);
        return ch ? { ...e, channel: ch } : null;
      })
      .filter((x): x is NonNullable<typeof x> => x !== null);
    const m3u = serializePlaylistToM3u(rows, active.epgUrl);
    const blob = new Blob([m3u], { type: 'audio/x-mpegurl' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${active.name.replace(/[^A-Za-z0-9_-]/g, '_') || 'playlist'}.m3u`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const shareM3u = async () => {
    if (!active) return;
    const rows = active.entries
      .map((e) => {
        const ch = channelsById.get(e.channelId);
        return ch ? { ...e, channel: ch } : null;
      })
      .filter((x): x is NonNullable<typeof x> => x !== null);
    const m3u = serializePlaylistToM3u(rows, active.epgUrl);
    if (navigator.share) {
      await navigator.share({ title: active.name, text: m3u }).catch(() => {});
    } else {
      await navigator.clipboard.writeText(m3u);
    }
  };

  return (
    <div className="h-full space-y-4 overflow-y-auto p-4">
      <div className="flex flex-wrap items-center gap-2">
        <button
          onClick={() => {
            setNewListName('');
            setSelectedPresets([]);
            setCustomDivsText('');
            setShowCreateModal(true);
          }}
          className="inline-flex items-center gap-1 rounded-xl bg-cyan-400 px-3 py-2 text-xs font-bold text-slate-950"
        >
          <Plus className="h-4 w-4" /> Nova lista
        </button>
        <button
          onClick={() => {
            setCleanName('Lista Limpa Online');
            setCleanMinScore(0);
            setShowCleanModal(true);
          }}
          className="inline-flex items-center gap-1 rounded-xl bg-cyan-500/20 px-3 py-2 text-xs font-semibold text-cyan-300"
        >
          <Sparkles className="h-4 w-4" /> Montar melhores
        </button>
        <button
          onClick={() => onCreateFromFavorites('Meus Favoritos')}
          className="inline-flex items-center gap-1 rounded-xl bg-rose-500/20 px-3 py-2 text-xs font-semibold text-rose-300"
        >
          <Heart className="h-4 w-4" /> Montar com favoritos
        </button>
        <button
          onClick={onExportBackup}
          className="inline-flex items-center gap-1 rounded-xl bg-slate-800 px-3 py-2 text-xs text-slate-200"
        >
          <Download className="h-3.5 w-3.5" /> Backup JSON
        </button>
        <label className="inline-flex cursor-pointer items-center gap-1 rounded-xl bg-slate-800 px-3 py-2 text-xs text-slate-200">
          <Upload className="h-3.5 w-3.5" /> Restaurar JSON
          <input
            type="file"
            accept=".json,application/json"
            className="hidden"
            onChange={async (e) => {
              const f = e.target.files?.[0];
              if (f) onRestoreBackup(await f.text());
              e.target.value = '';
            }}
          />
        </label>
      </div>

      {playlists.length > 0 && (
        <div className="flex flex-wrap gap-1.5">
          {playlists.map((p) => (
            <button
              key={p.id}
              onClick={() => {
                setSelectedId(p.id);
                setCategory('ALL');
              }}
              className={`rounded-lg px-3 py-1.5 text-xs font-semibold ${
                active?.id === p.id ? 'bg-cyan-400 text-slate-950' : 'bg-slate-800 text-slate-300'
              }`}
            >
              {p.name} ({p.entries.length})
            </button>
          ))}
        </div>
      )}

      {active ? (
        <>
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-slate-800 bg-[#121622] p-3">
            <div>
              <h3 className="text-base font-bold text-white">{active.name}</h3>
              <p className="text-xs text-slate-400">
                {active.entries.length} itens salvos • Sempre disponível para acessar e editar
              </p>
            </div>
            <div className="flex flex-wrap gap-1.5">
              <button onClick={exportM3u} className="rounded-lg bg-slate-800 px-2.5 py-1.5 text-xs text-cyan-300">
                <Download className="mr-1 inline h-3.5 w-3.5" /> .m3u
              </button>
              <button onClick={shareM3u} className="rounded-lg bg-slate-800 px-2.5 py-1.5 text-xs text-slate-200">
                <Share2 className="mr-1 inline h-3.5 w-3.5" /> Compartilhar
              </button>
              <button
                onClick={() => onRemoveDuplicates(active.id)}
                className="rounded-lg bg-slate-800 px-2.5 py-1.5 text-xs text-slate-200"
              >
                <Sparkles className="mr-1 inline h-3.5 w-3.5" /> Remover duplicados
              </button>
              <button
                onClick={() => setEpgModal({ id: active.id, url: active.epgUrl || '' })}
                className={`rounded-lg px-2.5 py-1.5 text-xs ${
                  active.epgUrl ? 'bg-cyan-500/20 text-cyan-300' : 'bg-slate-800 text-slate-200'
                }`}
              >
                {active.epgUrl ? 'EPG ativo' : 'EPG (url-tvg)'}
              </button>
              <button
                onClick={() => setRenameModal({ id: active.id, name: active.name })}
                title="Renomear playlist"
                className="rounded-lg bg-slate-800 p-1.5 text-slate-300"
              >
                <Edit3 className="h-3.5 w-3.5" />
              </button>
              <button
                onClick={() => onDeletePlaylist(active.id)}
                className="rounded-lg bg-slate-800 p-1.5 text-rose-400"
              >
                <Trash2 className="h-3.5 w-3.5" />
              </button>
            </div>
          </div>

          <div className="space-y-2 rounded-2xl border border-slate-800 bg-[#121622] p-3">
            <div className="flex items-center justify-between gap-2">
              <div>
                <div className="text-xs font-bold text-white">Divisões da playlist (group-title)</div>
                <div className="text-[11px] text-slate-400">
                  Cada divisão vira uma pasta separada ao abrir o .m3u em outro player.
                </div>
              </div>
              <button
                onClick={() => setShowNewDivisionInput((v) => !v)}
                className="inline-flex shrink-0 items-center gap-1 rounded-lg bg-slate-800 px-2.5 py-1.5 text-xs font-semibold text-cyan-300 hover:bg-slate-700"
              >
                <FolderPlus className="h-3.5 w-3.5" /> + Divisão
              </button>
            </div>

            {showNewDivisionInput && (
              <div className="flex gap-2">
                <input
                  value={newDivisionInput}
                  onChange={(e) => setNewDivisionInput(e.target.value)}
                  placeholder="Ex.: Filmes 4K, Esportes, Infantil"
                  className="flex-1 rounded-lg border border-slate-700 bg-[#0B0D14] px-2.5 py-1.5 text-xs text-white"
                />
                <button
                  onClick={() => {
                    if (newDivisionInput.trim()) {
                      onAddDivision(active.id, newDivisionInput.trim());
                      setNewDivisionInput('');
                      setShowNewDivisionInput(false);
                    }
                  }}
                  className="rounded-lg bg-cyan-400 px-3 py-1.5 text-xs font-bold text-slate-950"
                >
                  Criar
                </button>
              </div>
            )}

            <div className="flex flex-wrap gap-1.5">
              <button
                onClick={() => setCategory('ALL')}
                className={`rounded-lg px-2.5 py-1 text-xs ${
                  category === 'ALL' ? 'bg-cyan-500/20 text-cyan-300' : 'bg-slate-800 text-slate-400'
                }`}
              >
                Todas ({active.entries.length})
              </button>
              {categories.map((c) => {
                const count = categoryCounts.get(c.toLowerCase()) || 0;
                return (
                  <button
                    key={c}
                    onClick={() => setCategory(c)}
                    className={`rounded-lg px-2.5 py-1 text-xs ${
                      category.toLowerCase() === c.toLowerCase()
                        ? 'bg-cyan-500/20 text-cyan-300'
                        : 'bg-slate-800 text-slate-400'
                    }`}
                  >
                    {c} ({count})
                  </button>
                );
              })}
            </div>

            {active.entries.length > 1 && categories.length > 1 && (
              <button
                onClick={() => onGroupByDivision(active.id)}
                className="rounded-lg border border-slate-700 bg-[#0B0D14] px-2.5 py-1 text-[11px] font-semibold text-slate-200 hover:border-cyan-400"
              >
                Organizar ordem por divisões
              </button>
            )}

            {active.entries.length > 0 && (
              <div className="flex flex-wrap gap-1.5 border-t border-slate-800/80 pt-2">
                {(['ALL', 'ADDED', 'PENDING', 'NOT_WORKING'] as const).map((st) => {
                  const lbl =
                    st === 'ALL'
                      ? 'Todos'
                      : st === 'ADDED'
                        ? 'Adicionados'
                        : st === 'PENDING'
                          ? 'Pendentes'
                          : 'Não funciona';
                  return (
                    <button
                      key={st}
                      onClick={() => setEntryCurationFilter(st)}
                      className={`rounded-lg px-2 py-0.5 text-[11px] font-semibold ${
                        entryCurationFilter === st ? 'bg-cyan-400 text-slate-950' : 'bg-slate-800 text-slate-400'
                      }`}
                    >
                      {lbl}
                    </button>
                  );
                })}
              </div>
            )}
          </div>

          {category !== 'ALL' && visibleEntries.length === 0 && (
            <div className="space-y-2 rounded-xl border border-slate-800 bg-[#121622] p-4 text-xs text-slate-300">
              <div className="font-semibold text-white">Divisão &quot;{category}&quot; vazia</div>
              <p className="text-slate-400">
                Ao adicionar canais ou VODs escolha esta divisão, ou mova itens existentes abaixo.
              </p>
              <div className="flex gap-2">
                <button
                  onClick={() => setCategory('ALL')}
                  className="rounded-lg bg-slate-800 px-3 py-1.5 text-xs text-slate-200"
                >
                  Ver todos
                </button>
                <button
                  onClick={() => {
                    onRemoveDivision(active.id, category);
                    setCategory('ALL');
                  }}
                  className="rounded-lg bg-rose-500/15 px-3 py-1.5 text-xs text-rose-300"
                >
                  Excluir divisão
                </button>
              </div>
            </div>
          )}

          <div className="space-y-2">
            {visibleEntries.map((entry, idx) => {
              const ch = channelsById.get(entry.channelId);
              return (
                <div
                  key={entry.entryId}
                  draggable={category === 'ALL'}
                  onDragStart={() => setDragIdx(idx)}
                  onDragOver={(e) => e.preventDefault()}
                  onDrop={() => {
                    if (dragIdx !== null && dragIdx !== idx) {
                      onReorder(active.id, dragIdx, idx);
                    }
                    setDragIdx(null);
                  }}
                  className="flex items-center gap-2 rounded-xl border border-slate-800 bg-[#121622] px-3 py-2"
                >
                  {category === 'ALL' && <GripVertical className="h-4 w-4 shrink-0 cursor-grab text-slate-500" />}
                  <button
                    onClick={() => ch && onPlayChannel(ch)}
                    className="min-w-0 flex-1 text-left"
                  >
                    <div className="flex items-center gap-1.5">
                      <span className="truncate text-sm font-semibold text-white">{entry.customName}</span>
                      {ch && (
                        <span
                          className={`shrink-0 rounded-full px-1.5 py-0.5 text-[10px] font-semibold ${
                            (ch.curationStatus || 'ADDED') === 'NOT_WORKING'
                              ? 'bg-rose-500/20 text-rose-300'
                              : (ch.curationStatus || 'ADDED') === 'PENDING'
                                ? 'bg-amber-500/20 text-amber-300'
                                : 'bg-emerald-500/15 text-emerald-300'
                          }`}
                        >
                          {(ch.curationStatus || 'ADDED') === 'NOT_WORKING'
                            ? 'Não funciona'
                            : (ch.curationStatus || 'ADDED') === 'PENDING'
                              ? 'Pendente'
                              : 'Adicionado'}
                        </span>
                      )}
                    </div>
                    <div className="flex items-center gap-1.5 truncate text-xs text-cyan-300">
                      <span>{entry.customGroup}</span>
                      {ch && formatResolutionBadge(ch.resolution) && (
                        <span className="rounded bg-cyan-500/15 px-1 text-[10px] text-cyan-200">
                          {formatResolutionBadge(ch.resolution)}
                        </span>
                      )}
                      {ch?.score && ch.score > 0 ? (
                        <span className="rounded bg-emerald-500/15 px-1 text-[10px] text-emerald-300">
                          {Math.round(ch.score)} pts
                        </span>
                      ) : null}
                    </div>
                  </button>
                  {categories.length > 0 && (
                    <select
                      value={entry.customGroup}
                      onChange={(e) => onMoveEntryDivision(active.id, entry.entryId, e.target.value)}
                      title="Mover para divisão"
                      className="max-w-[110px] rounded-lg border border-slate-700 bg-[#0B0D14] px-1.5 py-1 text-[11px] text-slate-200"
                    >
                      {!categories.some((c) => c.toLowerCase() === entry.customGroup.toLowerCase()) && (
                        <option value={entry.customGroup}>{entry.customGroup}</option>
                      )}
                      {categories.map((c) => (
                        <option key={c} value={c}>
                          {c}
                        </option>
                      ))}
                    </select>
                  )}
                  {onSetChannelCuration && ch && (
                    <button
                      onClick={() =>
                        onSetChannelCuration(
                          ch.id,
                          ch.curationStatus === 'NOT_WORKING' ? 'ADDED' : 'NOT_WORKING'
                        )
                      }
                      title={
                        ch.curationStatus === 'NOT_WORKING'
                          ? 'Marcar como Adicionado'
                          : 'Marcar como Não funciona'
                      }
                      className={`rounded-lg p-1.5 hover:bg-slate-800 ${
                        ch.curationStatus === 'NOT_WORKING' ? 'text-emerald-400' : 'text-rose-400'
                      }`}
                    >
                      {ch.curationStatus === 'NOT_WORKING' ? (
                        <Check className="h-4 w-4" />
                      ) : (
                        <X className="h-4 w-4" />
                      )}
                    </button>
                  )}
                  <button
                    onClick={() =>
                      setEditing({
                        entryId: entry.entryId,
                        name: entry.customName,
                        group: entry.customGroup,
                        logo: entry.customLogoUrl,
                      })
                    }
                    className="rounded-lg p-1.5 text-cyan-400 hover:bg-slate-800"
                  >
                    <Edit3 className="h-4 w-4" />
                  </button>
                  <button
                    onClick={() => onRemoveEntry(active.id, entry.entryId)}
                    className="rounded-lg p-1.5 text-rose-400 hover:bg-slate-800"
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                </div>
              );
            })}
          </div>
        </>
      ) : (
        <div className="rounded-2xl border border-slate-800 bg-[#121622] p-6 text-center text-sm text-slate-400">
          Nenhuma playlist criada ainda.
        </div>
      )}

      {showCreateModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4">
          <div className="w-full max-w-md space-y-3 rounded-2xl border border-slate-700 bg-[#121622] p-5">
            <h3 className="text-base font-bold text-white">Nova playlist com divisões</h3>
            <input
              value={newListName}
              onChange={(e) => setNewListName(e.target.value)}
              placeholder="Nome da playlist (ex.: Minha TV Completa)"
              className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-sm text-white"
            />
            <div className="space-y-1.5">
              <div className="text-xs text-slate-400">Divisões iniciais (opcionais — viram pastas no player):</div>
              <div className="flex flex-wrap gap-1.5">
                {DIVISION_PRESETS.map((preset) => {
                  const activePreset = selectedPresets.includes(preset);
                  return (
                    <button
                      key={preset}
                      onClick={() =>
                        setSelectedPresets((prev) =>
                          activePreset ? prev.filter((p) => p !== preset) : [...prev, preset]
                        )
                      }
                      className={`rounded-lg px-2.5 py-1 text-xs font-semibold ${
                        activePreset ? 'bg-cyan-400 text-slate-950' : 'bg-slate-800 text-slate-300'
                      }`}
                    >
                      {preset}
                    </button>
                  );
                })}
              </div>
              <input
                value={customDivsText}
                onChange={(e) => setCustomDivsText(e.target.value)}
                placeholder="Outras divisões separadas por vírgula (ex.: Animes, 4K)"
                className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-xs text-white"
              />
            </div>
            <div className="flex justify-end gap-2">
              <button onClick={() => setShowCreateModal(false)} className="px-3 py-1.5 text-xs text-slate-300">
                Cancelar
              </button>
              <button
                onClick={() => {
                  const extras = customDivsText
                    .split(',')
                    .map((s) => s.trim())
                    .filter(Boolean);
                  const allDivs = Array.from(new Set([...selectedPresets, ...extras]));
                  onCreatePlaylist(newListName.trim() || 'Minha Playlist', allDivs);
                  setSelectedId('');
                  setCategory('ALL');
                  setShowCreateModal(false);
                }}
                className="rounded-lg bg-cyan-400 px-4 py-1.5 text-xs font-bold text-slate-950"
              >
                Criar playlist
              </button>
            </div>
          </div>
        </div>
      )}

      {renameModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4">
          <div className="w-full max-w-sm space-y-3 rounded-2xl border border-slate-700 bg-[#121622] p-5">
            <h3 className="text-base font-bold text-white">Renomear playlist</h3>
            <input
              value={renameModal.name}
              onChange={(e) => setRenameModal({ ...renameModal, name: e.target.value })}
              placeholder="Nome da playlist"
              className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-sm text-white"
            />
            <div className="flex justify-end gap-2">
              <button onClick={() => setRenameModal(null)} className="px-3 py-1.5 text-xs text-slate-300">
                Cancelar
              </button>
              <button
                onClick={() => {
                  const clean = renameModal.name.trim();
                  if (clean) onRenamePlaylist(renameModal.id, clean);
                  setRenameModal(null);
                }}
                className="rounded-lg bg-cyan-400 px-4 py-1.5 text-xs font-bold text-slate-950"
              >
                Salvar
              </button>
            </div>
          </div>
        </div>
      )}

      {showCleanModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4">
          <div className="w-full max-w-md space-y-3 rounded-2xl border border-slate-700 bg-[#121622] p-5">
            <h3 className="text-base font-bold text-white">Montar lista limpa (Melhores Online)</h3>
            <p className="text-xs text-slate-400">
              Filtra canais Online validados, remove duplicados (ex.: HD vs FHD) mantendo o maior score e organiza por divisões.
            </p>
            <input
              value={cleanName}
              onChange={(e) => setCleanName(e.target.value)}
              placeholder="Nome da lista limpa"
              className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-sm text-white"
            />
            <div className="flex flex-wrap gap-1.5">
              {[
                [0, 'Todos Online'],
                [65, 'Score ≥ 65'],
                [80, 'Score ≥ 80 (HD+)'],
              ].map(([val, lbl]) => (
                <button
                  key={val}
                  onClick={() => setCleanMinScore(Number(val))}
                  className={`rounded-lg px-2.5 py-1 text-xs font-semibold ${
                    cleanMinScore === val ? 'bg-cyan-400 text-slate-950' : 'bg-slate-800 text-slate-300'
                  }`}
                >
                  {lbl}
                </button>
              ))}
            </div>
            <div className="flex justify-end gap-2">
              <button onClick={() => setShowCleanModal(false)} className="px-3 py-1.5 text-xs text-slate-300">
                Cancelar
              </button>
              <button
                onClick={() => {
                  onCreateCleanPlaylist(cleanName.trim() || 'Lista Limpa Online', cleanMinScore);
                  setSelectedId('');
                  setCategory('ALL');
                  setShowCleanModal(false);
                }}
                className="rounded-lg bg-cyan-400 px-4 py-1.5 text-xs font-bold text-slate-950"
              >
                Montar lista
              </button>
            </div>
          </div>
        </div>
      )}

      {epgModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4">
          <div className="w-full max-w-sm space-y-3 rounded-2xl border border-slate-700 bg-[#121622] p-5">
            <h3 className="text-base font-bold text-white">Guia EPG (url-tvg)</h3>
            <input
              value={epgModal.url}
              onChange={(e) => setEpgModal({ ...epgModal, url: e.target.value })}
              placeholder="https://exemplo.com/epg.xml (vazio remove)"
              className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-sm text-white"
            />
            <div className="flex justify-end gap-2">
              <button onClick={() => setEpgModal(null)} className="px-3 py-1.5 text-xs text-slate-300">
                Cancelar
              </button>
              <button
                onClick={() => {
                  onSetPlaylistEpgUrl(epgModal.id, epgModal.url.trim());
                  setEpgModal(null);
                }}
                className="rounded-lg bg-cyan-400 px-4 py-1.5 text-xs font-bold text-slate-950"
              >
                Salvar EPG
              </button>
            </div>
          </div>
        </div>
      )}

      {editing && active && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4">
          <div className="w-full max-w-sm space-y-3 rounded-2xl border border-slate-700 bg-[#121622] p-5">
            <h3 className="text-base font-bold text-white">Editar canal</h3>
            <input
              value={editing.name}
              onChange={(e) => setEditing({ ...editing, name: e.target.value })}
              placeholder="Nome"
              className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-sm text-white"
            />
            <input
              value={editing.group}
              onChange={(e) => setEditing({ ...editing, group: e.target.value })}
              placeholder="Divisão / Categoria (group-title)"
              className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-sm text-white"
            />
            {categories.length > 0 && (
              <div className="flex flex-wrap gap-1.5">
                {categories.map((c) => (
                  <button
                    key={c}
                    onClick={() => setEditing({ ...editing, group: c })}
                    className={`rounded-lg px-2 py-1 text-[11px] ${
                      editing.group.toLowerCase() === c.toLowerCase()
                        ? 'bg-cyan-400 text-slate-950 font-semibold'
                        : 'bg-slate-800 text-slate-300'
                    }`}
                  >
                    {c}
                  </button>
                ))}
              </div>
            )}
            <input
              value={editing.logo}
              onChange={(e) => setEditing({ ...editing, logo: e.target.value })}
              placeholder="URL do logo"
              className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-sm text-white"
            />
            <div className="flex justify-end gap-2">
              <button onClick={() => setEditing(null)} className="px-3 py-1.5 text-xs text-slate-300">
                Cancelar
              </button>
              <button
                onClick={() => {
                  onEditEntry(active.id, editing.entryId, editing.name, editing.group, editing.logo);
                  setEditing(null);
                }}
                className="rounded-lg bg-cyan-400 px-4 py-1.5 text-xs font-bold text-slate-950"
              >
                Salvar
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
