import React, { useEffect, useMemo, useRef, useState } from 'react';
import { CloudDownload, ListMusic, Tv } from 'lucide-react';
import { AppTab, BatchTestProgress, Channel, CustomPlaylist, PlaylistSource } from './types';
import { loadSnapshot, saveSnapshot } from './utils/db';
import { parseM3u } from './utils/m3u';
import { analyzeUrlSecurity } from './utils/security';
import { probeChannelStream } from './utils/batchTester';
import { ImportView } from './components/ImportView';
import { VirtualizedChannels } from './components/VirtualizedChannels';
import { PlaylistsView } from './components/PlaylistsView';
import { PlayerView } from './components/PlayerView';

function uid(): string {
  return Math.random().toString(36).slice(2) + Date.now().toString(36);
}

export default function App() {
  const [tab, setTab] = useState<AppTab>('channels');
  const [sources, setSources] = useState<PlaylistSource[]>([]);
  const [channels, setChannels] = useState<Channel[]>([]);
  const [playlists, setPlaylists] = useState<CustomPlaylist[]>([]);
  const [activeChannelId, setActiveChannelId] = useState<string | null>(null);
  const [targetPlaylistId, setTargetPlaylistId] = useState<string>('');
  const [isImporting, setIsImporting] = useState(false);
  const [toast, setToast] = useState<string | null>(null);
  const [loaded, setLoaded] = useState(false);

  const [batchProgress, setBatchProgress] = useState<BatchTestProgress>({
    isRunning: false,
    isPaused: false,
    total: 0,
    completed: 0,
    onlineCount: 0,
    offlineCount: 0,
    unverifiableCount: 0,
    currentChannelName: '',
  });
  const batchCancelRef = useRef(false);
  const batchPauseRef = useRef(false);

  const showToast = (msg: string) => {
    setToast(msg);
    setTimeout(() => setToast((cur) => (cur === msg ? null : cur)), 3200);
  };

  useEffect(() => {
    loadSnapshot().then((snap) => {
      setSources(snap.sources);
      setChannels(snap.channels);
      setPlaylists(snap.playlists);
      if (snap.channels.length === 0) setTab('import');
      if (snap.playlists[0]) setTargetPlaylistId(snap.playlists[0].id);
      setLoaded(true);
    });
  }, []);

  useEffect(() => {
    if (!loaded) return;
    saveSnapshot({ sources, channels, playlists }).catch(() => {});
  }, [sources, channels, playlists, loaded]);

  const channelsById = useMemo(() => {
    const map = new Map<string, Channel>();
    for (const c of channels) map.set(c.id, c);
    return map;
  }, [channels]);

  const activeChannel = activeChannelId ? channelsById.get(activeChannelId) || null : null;

  const importRawContent = (
    raw: string,
    sourceName: string,
    sourceUrl: string | undefined,
    autoUpdate: boolean,
    replaceExisting: boolean,
    skipDangerous: boolean
  ) => {
    const parsed = parseM3u(raw);
    if (parsed.errorMessage) {
      showToast(parsed.errorMessage);
      return;
    }
    const safeList = skipDangerous
      ? parsed.channels.filter((c) => c.securityReport.level !== 'DANGEROUS')
      : parsed.channels;

    if (safeList.length === 0) {
      showToast('Todos os links foram bloqueados pelo verificador de segurança.');
      return;
    }

    const sourceId = uid();
    const newSource: PlaylistSource = {
      id: sourceId,
      name: sourceName || 'Playlist',
      sourceUrl,
      autoUpdate,
      updateIntervalHours: 12,
      lastUpdatedAt: Date.now(),
      channelCount: safeList.length,
    };

    const newChannels: Channel[] = safeList.map((c) => ({
      id: uid(),
      sourceId,
      name: c.name,
      url: c.url,
      logoUrl: c.logoUrl,
      groupTitle: c.groupTitle,
      tvgId: c.tvgId,
      userAgent: c.userAgent,
      referrer: c.referrer,
      rawExtinf: c.rawExtinf,
      status: 'UNCHECKED',
      statusReason: '',
      securityLevel: c.securityReport.level,
      securitySummary: c.securityReport.summary,
      isFavorite: false,
    }));

    setSources((prev) => (replaceExisting ? [newSource] : [newSource, ...prev]));
    setChannels((prev) => (replaceExisting ? newChannels : [...prev, ...newChannels]));
    setTab('channels');
    showToast(`${newChannels.length} canais importados!`);
  };

  const handleImportUrl = async (
    rawUrl: string,
    name: string,
    autoUpdate: boolean,
    replace: boolean,
    skipDangerous: boolean
  ) => {
    const clean = rawUrl.trim();
    const sec = analyzeUrlSecurity(clean);
    if (sec.level === 'DANGEROUS') {
      showToast(`Link bloqueado: ${sec.summary}`);
      return;
    }
    setIsImporting(true);
    try {
      const resp = await fetch(clean);
      if (!resp.ok) throw new Error(`Erro HTTP ${resp.status}`);
      const text = await resp.text();
      importRawContent(text, name || clean.split('/').pop() || 'Playlist Web', clean, autoUpdate, replace, skipDangerous);
    } catch {
      showToast('Falha ao baixar URL (no navegador pode ser CORS ou link offline; no app Windows/Android funciona direto).');
    } finally {
      setIsImporting(false);
    }
  };

  const handleRefreshSource = async (sourceId: string) => {
    const src = sources.find((s) => s.id === sourceId);
    if (!src?.sourceUrl) return;
    try {
      const resp = await fetch(src.sourceUrl);
      if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
      const raw = await resp.text();
      const parsed = parseM3u(raw);
      if (parsed.errorMessage) {
        showToast(parsed.errorMessage);
        return;
      }
      setChannels((prev) => {
        const existingByUrl = new Map(prev.filter((c) => c.sourceId === sourceId).map((c) => [c.url, c]));
        const others = prev.filter((c) => c.sourceId !== sourceId);
        const merged = parsed.channels.map((p) => {
          const old = existingByUrl.get(p.url);
          return {
            id: old?.id || uid(),
            sourceId,
            name: p.name,
            url: p.url,
            logoUrl: p.logoUrl,
            groupTitle: p.groupTitle,
            tvgId: p.tvgId,
            userAgent: p.userAgent,
            referrer: p.referrer,
            rawExtinf: p.rawExtinf,
            status: old?.status || ('UNCHECKED' as const),
            statusReason: old?.statusReason || '',
            latencyMs: old?.latencyMs,
            securityLevel: p.securityReport.level,
            securitySummary: p.securityReport.summary,
            isFavorite: old?.isFavorite || false,
          };
        });
        return [...others, ...merged];
      });
      setSources((prev) =>
        prev.map((s) =>
          s.id === sourceId ? { ...s, lastUpdatedAt: Date.now(), channelCount: parsed.channels.length } : s
        )
      );
      showToast('Playlist atualizada!');
    } catch {
      showToast('Erro ao atualizar playlist.');
    }
  };

  const handleAddToPlaylist = (playlistId: string, ch: Channel) => {
    setPlaylists((prev) =>
      prev.map((p) => {
        if (p.id !== playlistId) return p;
        if (p.entries.some((e) => e.channelId === ch.id)) return p;
        return {
          ...p,
          updatedAt: Date.now(),
          entries: [
            ...p.entries,
            {
              entryId: uid(),
              channelId: ch.id,
              customName: ch.name,
              customGroup: ch.groupTitle,
              customLogoUrl: ch.logoUrl,
            },
          ],
        };
      })
    );
  };

  const playNext = () => {
    if (channels.length === 0) return;
    const idx = channels.findIndex((c) => c.id === activeChannelId);
    const next = channels[(idx + 1) % channels.length];
    setActiveChannelId(next.id);
  };

  const confirmWorkingAndAdd = () => {
    if (!activeChannel) return;
    setChannels((prev) =>
      prev.map((c) => (c.id === activeChannel.id ? { ...c, status: 'ONLINE', statusReason: 'Confirmado no player' } : c))
    );
    let pid = targetPlaylistId;
    if (!pid || !playlists.some((p) => p.id === pid)) {
      const created: CustomPlaylist = {
        id: uid(),
        name: 'Canais Funcionando',
        entries: [],
        updatedAt: Date.now(),
      };
      pid = created.id;
      setPlaylists((prev) => [created, ...prev]);
      setTargetPlaylistId(pid);
    }
    setTimeout(() => handleAddToPlaylist(pid, activeChannel), 0);
    showToast(`"${activeChannel.name}" adicionado!`);
    playNext();
  };

  // PC Keyboard Shortcuts
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const tag = (e.target as HTMLElement)?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || !activeChannel) return;
      const key = e.key.toLowerCase();
      if (key === 'a') {
        e.preventDefault();
        confirmWorkingAndAdd();
      } else if (key === 'p') {
        e.preventDefault();
        playNext();
      } else if (key === 'n') {
        e.preventDefault();
        playNext();
      } else if (key === 'l') {
        e.preventDefault();
        setChannels((prev) =>
          prev.map((c) => (c.id === activeChannel.id ? { ...c, isFavorite: !c.isFavorite } : c))
        );
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [activeChannel, targetPlaylistId, playlists, channels]);

  const startBatchTest = async (concurrency: number, timeoutSec: number, onlyUnchecked: boolean) => {
    const list = onlyUnchecked ? channels.filter((c) => c.status === 'UNCHECKED') : channels;
    if (list.length === 0) return;

    batchCancelRef.current = false;
    batchPauseRef.current = false;
    setBatchProgress({
      isRunning: true,
      isPaused: false,
      total: list.length,
      completed: 0,
      onlineCount: 0,
      offlineCount: 0,
      unverifiableCount: 0,
      currentChannelName: '',
    });

    let cursor = 0;
    const worker = async () => {
      while (!batchCancelRef.current) {
        while (batchPauseRef.current && !batchCancelRef.current) {
          await new Promise((r) => setTimeout(r, 150));
        }
        if (batchCancelRef.current) break;
        const idx = cursor++;
        if (idx >= list.length) break;
        const ch = list[idx];
        setBatchProgress((p) => ({ ...p, currentChannelName: ch.name }));
        const res = await probeChannelStream(ch, timeoutSec);
        setChannels((prev) =>
          prev.map((c) =>
            c.id === ch.id ? { ...c, status: res.status, statusReason: res.reason, latencyMs: res.latencyMs } : c
          )
        );
        setBatchProgress((p) => ({
          ...p,
          completed: p.completed + 1,
          onlineCount: p.onlineCount + (res.status === 'ONLINE' ? 1 : 0),
          offlineCount: p.offlineCount + (res.status === 'OFFLINE' ? 1 : 0),
          unverifiableCount: p.unverifiableCount + (res.status === 'UNVERIFIABLE' ? 1 : 0),
        }));
      }
    };

    await Promise.all(Array.from({ length: Math.min(concurrency, list.length) }, () => worker()));
    setBatchProgress((p) => ({ ...p, isRunning: false, isPaused: false, currentChannelName: '' }));
  };

  return (
    <div className="flex h-screen flex-col bg-[#0B0D14] text-slate-100">
      <header className="flex items-center justify-between border-b border-slate-800 px-4 py-2.5">
        <div className="text-lg font-extrabold tracking-tight">
          Minha <span className="text-cyan-400">TV</span>
        </div>
        <nav className="hidden gap-2 md:flex">
          {([
            ['import', 'Importar', CloudDownload],
            ['channels', 'Canais', Tv],
            ['playlists', 'Minhas listas', ListMusic],
          ] as const).map(([id, label, Icon]) => (
            <button
              key={id}
              onClick={() => setTab(id)}
              className={`inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-semibold ${
                tab === id ? 'bg-cyan-400 text-slate-950' : 'bg-slate-900 text-slate-300 hover:bg-slate-800'
              }`}
            >
              <Icon className="h-4 w-4" /> {label}
            </button>
          ))}
        </nav>
      </header>

      <main className="grid min-h-0 flex-1 grid-cols-1 md:grid-cols-12">
        <section className="min-h-0 overflow-hidden border-r border-slate-800 md:col-span-5">
          {tab === 'import' && (
            <ImportView
              sources={sources}
              isImporting={isImporting}
              onImportUrl={handleImportUrl}
              onImportText={(raw, name, rep, skip) => importRawContent(raw, name, undefined, false, rep, skip)}
              onRefreshSource={handleRefreshSource}
              onDeleteSource={(id) => {
                setSources((p) => p.filter((s) => s.id !== id));
                setChannels((p) => p.filter((c) => c.sourceId !== id));
              }}
            />
          )}
          {tab === 'channels' && (
            <VirtualizedChannels
              channels={channels}
              activeChannelId={activeChannelId}
              playlists={playlists}
              batchProgress={batchProgress}
              onPlayChannel={(c) => setActiveChannelId(c.id)}
              onToggleFavorite={(ch) =>
                setChannels((prev) => prev.map((c) => (c.id === ch.id ? { ...c, isFavorite: !c.isFavorite } : c)))
              }
              onAddToPlaylist={handleAddToPlaylist}
              onStartBatchTest={startBatchTest}
              onToggleBatchPause={() => {
                batchPauseRef.current = !batchPauseRef.current;
                setBatchProgress((p) => ({ ...p, isPaused: batchPauseRef.current }));
              }}
              onCancelBatchTest={() => {
                batchCancelRef.current = true;
              }}
              onGoImport={() => setTab('import')}
              onToast={showToast}
            />
          )}
          {tab === 'playlists' && (
            <PlaylistsView
              playlists={playlists}
              channelsById={channelsById}
              onCreatePlaylist={(name) => {
                const p: CustomPlaylist = { id: uid(), name, entries: [], updatedAt: Date.now() };
                setPlaylists((prev) => [p, ...prev]);
                setTargetPlaylistId(p.id);
              }}
              onCreateFromFavorites={(name) => {
                const favs = channels.filter((c) => c.isFavorite);
                if (favs.length === 0) {
                  showToast('Favorite alguns canais primeiro.');
                  return;
                }
                const p: CustomPlaylist = {
                  id: uid(),
                  name,
                  updatedAt: Date.now(),
                  entries: favs.map((c) => ({
                    entryId: uid(),
                    channelId: c.id,
                    customName: c.name,
                    customGroup: c.groupTitle,
                    customLogoUrl: c.logoUrl,
                  })),
                };
                setPlaylists((prev) => [p, ...prev]);
                setTargetPlaylistId(p.id);
                showToast(`Lista criada com ${favs.length} favoritos!`);
              }}
              onRenamePlaylist={(id, name) =>
                setPlaylists((prev) => prev.map((p) => (p.id === id ? { ...p, name } : p)))
              }
              onDeletePlaylist={(id) => setPlaylists((prev) => prev.filter((p) => p.id !== id))}
              onReorder={(pid, from, to) => {
                setPlaylists((prev) =>
                  prev.map((p) => {
                    if (p.id !== pid) return p;
                    const arr = [...p.entries];
                    const [moved] = arr.splice(from, 1);
                    arr.splice(to, 0, moved);
                    return { ...p, entries: arr };
                  })
                );
              }}
              onEditEntry={(pid, eid, name, group, logo) =>
                setPlaylists((prev) =>
                  prev.map((p) =>
                    p.id !== pid
                      ? p
                      : {
                          ...p,
                          entries: p.entries.map((e) =>
                            e.entryId === eid ? { ...e, customName: name, customGroup: group, customLogoUrl: logo } : e
                          ),
                        }
                  )
                )
              }
              onRemoveEntry={(pid, eid) =>
                setPlaylists((prev) =>
                  prev.map((p) =>
                    p.id !== pid ? p : { ...p, entries: p.entries.filter((e) => e.entryId !== eid) }
                  )
                )
              }
              onRemoveDuplicates={(pid) => {
                setPlaylists((prev) =>
                  prev.map((p) => {
                    if (p.id !== pid) return p;
                    const seen = new Set<string>();
                    const unique = p.entries.filter((e) => {
                      const url = channelsById.get(e.channelId)?.url.toLowerCase() || e.entryId;
                      if (seen.has(url)) return false;
                      seen.add(url);
                      return true;
                    });
                    return { ...p, entries: unique };
                  })
                );
                showToast('Duplicados removidos.');
              }}
              onPlayChannel={(c) => setActiveChannelId(c.id)}
              onExportBackup={() => {
                const json = JSON.stringify({ sources, channels, playlists }, null, 2);
                const blob = new Blob([json], { type: 'application/json' });
                const url = URL.createObjectURL(blob);
                const a = document.createElement('a');
                a.href = url;
                a.download = 'minha_tv_backup.json';
                a.click();
                URL.revokeObjectURL(url);
              }}
              onRestoreBackup={(raw) => {
                try {
                  const data = JSON.parse(raw);
                  setSources(data.sources || []);
                  setChannels(data.channels || []);
                  setPlaylists(data.playlists || []);
                  showToast('Backup restaurado!');
                } catch {
                  showToast('Arquivo JSON inválido.');
                }
              }}
            />
          )}
        </section>

        <section className="min-h-0 p-3 md:col-span-7">
          <PlayerView
            channel={activeChannel}
            playlists={playlists}
            targetPlaylistId={targetPlaylistId}
            onSelectTargetPlaylist={setTargetPlaylistId}
            onConfirmWorkingAndAdd={confirmWorkingAndAdd}
            onSkip={playNext}
            onNext={playNext}
            onToggleFavorite={(ch) =>
              setChannels((prev) => prev.map((c) => (c.id === ch.id ? { ...c, isFavorite: !c.isFavorite } : c)))
            }
            onMarkStatus={(id, status, reason) =>
              setChannels((prev) => prev.map((c) => (c.id === id ? { ...c, status, statusReason: reason } : c)))
            }
            onToast={showToast}
          />
        </section>
      </main>

      <nav className="grid grid-cols-3 border-t border-slate-800 bg-[#121622] md:hidden">
        {([
          ['import', 'Importar', CloudDownload],
          ['channels', 'Canais', Tv],
          ['playlists', 'Minhas listas', ListMusic],
        ] as const).map(([id, label, Icon]) => (
          <button
            key={id}
            onClick={() => setTab(id)}
            className={`flex flex-col items-center gap-1 py-2.5 text-xs ${
              tab === id ? 'text-cyan-400' : 'text-slate-400'
            }`}
          >
            <Icon className="h-5 w-5" />
            <span>{label}</span>
          </button>
        ))}
      </nav>

      {toast && (
        <div className="fixed bottom-16 right-4 z-50 rounded-xl bg-cyan-400 px-4 py-2.5 text-xs font-bold text-slate-950 shadow-lg md:bottom-4">
          {toast}
        </div>
      )}
    </div>
  );
}
