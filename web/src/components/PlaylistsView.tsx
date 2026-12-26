import React, { useMemo, useState } from 'react';
import { Download, Edit3, GripVertical, Heart, Plus, Share2, Sparkles, Trash2, Upload } from 'lucide-react';
import { Channel, CustomPlaylist } from '../types';
import { serializePlaylistToM3u } from '../utils/m3u';

interface PlaylistsViewProps {
  playlists: CustomPlaylist[];
  channelsById: Map<string, Channel>;
  onCreatePlaylist: (name: string) => void;
  onCreateFromFavorites: (name: string) => void;
  onRenamePlaylist: (id: string, name: string) => void;
  onDeletePlaylist: (id: string) => void;
  onReorder: (playlistId: string, fromIdx: number, toIdx: number) => void;
  onEditEntry: (playlistId: string, entryId: string, name: string, group: string, logo: string) => void;
  onRemoveEntry: (playlistId: string, entryId: string) => void;
  onRemoveDuplicates: (playlistId: string) => void;
  onPlayChannel: (ch: Channel) => void;
  onExportBackup: () => void;
  onRestoreBackup: (json: string) => void;
}

export const PlaylistsView: React.FC<PlaylistsViewProps> = ({
  playlists,
  channelsById,
  onCreatePlaylist,
  onCreateFromFavorites,
  onRenamePlaylist,
  onDeletePlaylist,
  onReorder,
  onEditEntry,
  onRemoveEntry,
  onRemoveDuplicates,
  onPlayChannel,
  onExportBackup,
  onRestoreBackup,
}) => {
  const [selectedId, setSelectedId] = useState<string>(playlists[0]?.id || '');
  const [category, setCategory] = useState<string>('ALL');
  const [dragIdx, setDragIdx] = useState<number | null>(null);
  const [editing, setEditing] = useState<{ entryId: string; name: string; group: string; logo: string } | null>(null);

  const active = playlists.find((p) => p.id === selectedId) || playlists[0] || null;

  const categories = useMemo(() => {
    if (!active) return [];
    return Array.from(new Set(active.entries.map((e) => e.customGroup || 'Sem grupo'))).sort();
  }, [active]);

  const visibleEntries = useMemo(() => {
    if (!active) return [];
    if (category === 'ALL') return active.entries;
    return active.entries.filter((e) => (e.customGroup || 'Sem grupo') === category);
  }, [active, category]);

  const exportM3u = () => {
    if (!active) return;
    const rows = active.entries
      .map((e) => {
        const ch = channelsById.get(e.channelId);
        return ch ? { ...e, channel: ch } : null;
      })
      .filter((x): x is NonNullable<typeof x> => x !== null);
    const m3u = serializePlaylistToM3u(rows);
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
    const m3u = serializePlaylistToM3u(rows);
    if (navigator.share) {
      await navigator.share({ title: active.name, text: m3u }).catch(() => {});
    } else {
      await navigator.clipboard.writeText(m3u);
    }
  };

  return (
    <div className="space-y-4 overflow-y-auto p-4">
      <div className="flex flex-wrap items-center gap-2">
        <button
          onClick={() => {
            const name = window.prompt('Nome da nova playlist:');
            if (name) onCreatePlaylist(name);
          }}
          className="inline-flex items-center gap-1 rounded-xl bg-cyan-400 px-3 py-2 text-xs font-bold text-slate-950"
        >
          <Plus className="h-4 w-4" /> Nova lista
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
              <p className="text-xs text-slate-400">{active.entries.length} canais • Arraste para reordenar</p>
            </div>
            <div className="flex flex-wrap gap-1.5">
              <button onClick={exportM3u} className="rounded-lg bg-slate-800 px-2.5 py-1.5 text-xs text-cyan-300">
                <Download className="inline h-3.5 w-3.5 mr-1" /> .m3u
              </button>
              <button onClick={shareM3u} className="rounded-lg bg-slate-800 px-2.5 py-1.5 text-xs text-slate-200">
                <Share2 className="inline h-3.5 w-3.5 mr-1" /> Compartilhar
              </button>
              <button
                onClick={() => onRemoveDuplicates(active.id)}
                className="rounded-lg bg-slate-800 px-2.5 py-1.5 text-xs text-slate-200"
              >
                <Sparkles className="inline h-3.5 w-3.5 mr-1" /> Remover duplicados
              </button>
              <button
                onClick={() => {
                  const n = window.prompt('Renomear playlist:', active.name);
                  if (n) onRenamePlaylist(active.id, n);
                }}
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

          {categories.length > 1 && (
            <div className="flex flex-wrap gap-1.5">
              <button
                onClick={() => setCategory('ALL')}
                className={`rounded-lg px-2.5 py-1 text-xs ${
                  category === 'ALL' ? 'bg-cyan-500/20 text-cyan-300' : 'bg-slate-800 text-slate-400'
                }`}
              >
                Todas
              </button>
              {categories.map((c) => (
                <button
                  key={c}
                  onClick={() => setCategory(c)}
                  className={`rounded-lg px-2.5 py-1 text-xs ${
                    category === c ? 'bg-cyan-500/20 text-cyan-300' : 'bg-slate-800 text-slate-400'
                  }`}
                >
                  {c}
                </button>
              ))}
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
                    <div className="truncate text-sm font-semibold text-white">{entry.customName}</div>
                    <div className="truncate text-xs text-slate-400">{entry.customGroup}</div>
                  </button>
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
              placeholder="Categoria"
              className="w-full rounded-lg border border-slate-700 bg-[#0B0D14] px-3 py-2 text-sm text-white"
            />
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
