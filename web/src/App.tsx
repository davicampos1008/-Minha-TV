import React, { useEffect, useMemo, useRef, useState } from 'react';
import { CloudDownload, Film, ListMusic, RefreshCw, Tv, X } from 'lucide-react';
import { AppTab, BatchTestProgress, Channel, CurationStatus, CustomPlaylist, PlaylistSource, VodItem, VodSource } from './types';
import { loadSnapshot, saveSnapshot } from './utils/db';
import { computeChannelScore, formatExtinfBlock, normalizeChannelKey, parseM3u } from './utils/m3u';
import { analyzeUrlSecurity } from './utils/security';
import { probeChannelStream } from './utils/batchTester';
import { classifyVodLinkKind, extractVodMetadata, isM3uChannelVod, parseVodRepository } from './utils/vodParser';
import {
  checkForWindowsUpdate,
  DesktopUpdateInfo,
  getDefaultAppVersion,
  getDefaultGithubRepo,
  isAllowedGitHubUrl,
  saveGithubRepo,
} from './utils/updater';
import { ImportView } from './components/ImportView';
import { VirtualizedChannels } from './components/VirtualizedChannels';
import { PlaylistsView } from './components/PlaylistsView';
import { PlayerView } from './components/PlayerView';
import { VodView } from './components/VodView';
import { UpdateModal } from './components/UpdateModal';

function uid(): string {
  return Math.random().toString(36).slice(2) + Date.now().toString(36);
}

export default function App() {
  const [tab, setTab] = useState<AppTab>('channels');
  const [sources, setSources] = useState<PlaylistSource[]>([]);
  const [channels, setChannels] = useState<Channel[]>([]);
  const [playlists, setPlaylists] = useState<CustomPlaylist[]>([]);
  const [vodSources, setVodSources] = useState<VodSource[]>([]);
  const [vodItems, setVodItems] = useState<VodItem[]>([]);
  const [selectedSourceId, setSelectedSourceId] = useState<string>('ALL');
  const [activeChannelId, setActiveChannelId] = useState<string | null>(null);
  const [targetPlaylistId, setTargetPlaylistId] = useState<string>('');
  const [isImporting, setIsImporting] = useState(false);
  const [isImportingVod, setIsImportingVod] = useState(false);
  const [toast, setToast] = useState<string | null>(null);
  const [loaded, setLoaded] = useState(false);

  // Auto-update & in-place overwrite state (Windows Desktop + Web PWA)
  const isDesktop = Boolean(typeof window !== 'undefined' && window.minhaTvDesktop?.isDesktop);
  const [appVersion, setAppVersion] = useState<string>(() => getDefaultAppVersion());
  const [isPortable, setIsPortable] = useState<boolean>(false);
  const [githubRepo, setGithubRepo] = useState<string>(() => getDefaultGithubRepo());
  const [updateModalOpen, setUpdateModalOpen] = useState<boolean>(false);
  const [isCheckingUpdate, setIsCheckingUpdate] = useState<boolean>(false);
  const [availableUpdate, setAvailableUpdate] = useState<DesktopUpdateInfo | null>(null);
  const [updateBannerDismissedTag, setUpdateBannerDismissedTag] = useState<string | null>(null);
  const [upToDateMessage, setUpToDateMessage] = useState<string | null>(null);
  const [updateError, setUpdateError] = useState<string | null>(null);
  const [isDownloadingUpdate, setIsDownloadingUpdate] = useState<boolean>(false);
  const [downloadProgress, setDownloadProgress] = useState<{ downloaded: number; total: number; percent: number }>({
    downloaded: 0,
    total: 0,
    percent: 0,
  });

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

  const scanForUpdates = async (
    manual: boolean,
    opts?: { repo?: string; version?: string; portable?: boolean }
  ) => {
    if (isCheckingUpdate || isDownloadingUpdate) return;
    const repoToCheck = opts?.repo ?? githubRepo;
    const verToCheck = opts?.version ?? appVersion;
    const portableMode = opts?.portable ?? isPortable;

    setIsCheckingUpdate(true);
    setUpdateError(null);
    if (manual) setUpToDateMessage(null);

    try {
      const found = await checkForWindowsUpdate(repoToCheck, verToCheck, portableMode);
      if (found) {
        setAvailableUpdate(found);
        setUpToDateMessage(null);
        if (manual) {
          setUpdateBannerDismissedTag(null);
          showToast(`Nova versão v${found.version} encontrada!`);
        }
      } else {
        setAvailableUpdate(null);
        setUpToDateMessage(`Seu Minha TV já está na versão mais recente (v${verToCheck}).`);
        if (manual) showToast('Você já está na versão mais recente!');
      }
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Erro ao verificar atualizações.';
      if (manual) {
        setUpdateError(message);
        showToast(message);
      }
    } finally {
      setIsCheckingUpdate(false);
    }
  };

  const handleSaveRepoAndScan = (rawRepo: string) => {
    const saved = saveGithubRepo(rawRepo);
    if (!saved) {
      setUpdateError('Informe um repositório válido no formato usuario/repositorio.');
      return;
    }
    setGithubRepo(saved);
    setUpdateError(null);
    scanForUpdates(true, { repo: saved });
  };

  const handleDownloadAndInstallUpdate = async () => {
    if (!availableUpdate || isDownloadingUpdate) return;
    if (window.minhaTvDesktop?.downloadAndInstallUpdate) {
      setIsDownloadingUpdate(true);
      setUpdateError(null);
      setDownloadProgress({ downloaded: 0, total: availableUpdate.assetSize || 0, percent: 0 });
      try {
        const result = await window.minhaTvDesktop.downloadAndInstallUpdate({
          downloadUrl: availableUpdate.downloadUrl,
          assetKind: availableUpdate.assetKind,
          version: availableUpdate.version,
        });
        if (!result.ok) {
          setIsDownloadingUpdate(false);
          setUpdateError(result.error || 'Erro ao baixar/instalar atualização.');
          showToast(result.error || 'Falha ao instalar atualização.');
        } else {
          showToast('Atualização baixada! Reiniciando e sobrescrevendo o app...');
        }
      } catch (err) {
        setIsDownloadingUpdate(false);
        const msg = err instanceof Error ? err.message : 'Erro ao instalar atualização.';
        setUpdateError(msg);
      }
      return;
    }

    // Web browser fallback: direct HTTPS download strictly from GitHub Release
    if (!isAllowedGitHubUrl(availableUpdate.downloadUrl)) {
      setUpdateError('Link de download fora dos domínios autorizados do GitHub.');
      return;
    }
    window.open(availableUpdate.downloadUrl, '_blank', 'noopener,noreferrer');
    showToast(`Baixando ${availableUpdate.assetName}...`);
  };

  const handleOpenReleasePage = (url: string) => {
    if (!isAllowedGitHubUrl(url)) return;
    if (window.minhaTvDesktop?.openExternal) {
      window.minhaTvDesktop.openExternal(url).catch(() => {});
    } else {
      window.open(url, '_blank', 'noopener,noreferrer');
    }
  };

  useEffect(() => {
    let cleanupProgress: (() => void) | undefined;
    if (window.minhaTvDesktop?.onUpdateProgress) {
      cleanupProgress = window.minhaTvDesktop.onUpdateProgress((p) => {
        setDownloadProgress(p);
      });
    }

    const initUpdater = async () => {
      let currentVer = getDefaultAppVersion();
      let portableMode = false;
      if (window.minhaTvDesktop?.getAppInfo) {
        try {
          const info = await window.minhaTvDesktop.getAppInfo();
          if (info?.version) {
            currentVer = info.version;
            setAppVersion(info.version);
          }
          portableMode = Boolean(info?.isPortable);
          setIsPortable(portableMode);
        } catch {
          // fallback to env version
        }
      }
      scanForUpdates(false, { version: currentVer, portable: portableMode });
    };

    initUpdater();
    return () => {
      if (cleanupProgress) cleanupProgress();
    };
  }, []);

  useEffect(() => {
    loadSnapshot().then((snap) => {
      setSources(snap.sources);
      setChannels(snap.channels);
      setPlaylists(snap.playlists);
      setVodSources(snap.vodSources || []);
      setVodItems(snap.vodItems || []);
      if (snap.channels.length === 0 && (snap.vodItems?.length || 0) === 0) setTab('import');
      else if (snap.channels.length === 0 && (snap.vodItems?.length || 0) > 0) setTab('vod');
      if (snap.playlists[0]) setTargetPlaylistId(snap.playlists[0].id);
      setLoaded(true);
    });
  }, []);

  useEffect(() => {
    if (!loaded) return;
    saveSnapshot({ sources, channels, playlists, vodSources, vodItems }).catch(() => {});
  }, [sources, channels, playlists, vodSources, vodItems, loaded]);

  const channelsById = useMemo(() => {
    const map = new Map<string, Channel>();
    for (const c of channels) map.set(c.id, c);
    return map;
  }, [channels]);

  const allVodItems = useMemo(() => {
    const seenUrls = new Set(vodItems.map((v) => v.url));
    const derived: VodItem[] = [];
    for (const ch of channels) {
      if (seenUrls.has(ch.url)) continue;
      if (!isM3uChannelVod(ch.name, ch.groupTitle, ch.url)) continue;
      const meta = extractVodMetadata(ch.name, ch.groupTitle, ch.url);
      derived.push({
        id: `m3u:${ch.id}`,
        sourceId: `m3u:${ch.sourceId}`,
        title: meta.cleanTitle,
        rawTitle: ch.name,
        url: ch.url,
        posterUrl: ch.logoUrl,
        category: ch.groupTitle || (meta.mediaType === 'SERIES' ? 'Série' : 'Filme'),
        synopsis: '',
        mediaType: meta.mediaType,
        linkKind: classifyVodLinkKind(ch.url),
        year: meta.year,
        quality: meta.quality,
        seasonEpisode: meta.seasonEpisode,
        fileSize: '',
        userAgent: ch.userAgent,
        referrer: ch.referrer,
        securityLevel: ch.securityLevel,
        securitySummary: ch.securitySummary,
      });
    }
    return [...vodItems, ...derived];
  }, [vodItems, channels]);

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
      curationStatus: 'PENDING',
      securityLevel: c.securityReport.level,
      securitySummary: c.securityReport.summary,
      isFavorite: false,
      normKey: c.normKey,
    }));

    setSources((prev) => (replaceExisting ? [newSource] : [newSource, ...prev]));
    setChannels((prev) => (replaceExisting ? newChannels : [...prev, ...newChannels]));
    setSelectedSourceId(sourceId);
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

  const importVodRaw = (
    raw: string,
    name: string,
    sourceUrl: string | undefined,
    skipDangerous: boolean
  ) => {
    const parsed = parseVodRepository(raw, sourceUrl);
    if (parsed.errorMessage || parsed.items.length === 0) {
      showToast(parsed.errorMessage || 'Nenhum item VOD reconhecido.');
      return;
    }
    const safeList = skipDangerous
      ? parsed.items.filter((i) => i.securityReport.level !== 'DANGEROUS')
      : parsed.items;
    if (safeList.length === 0) {
      showToast('Todos os links foram bloqueados pelo verificador de segurança.');
      return;
    }

    const srcId = uid();
    let hostName = 'Fonte VOD';
    if (sourceUrl) {
      try {
        hostName = new URL(sourceUrl).hostname.replace(/^www\./, '');
      } catch {
        hostName = 'Fonte VOD';
      }
    }
    const newSource: VodSource = {
      id: srcId,
      name: name.trim() || hostName,
      sourceUrl,
      detectedFormat: parsed.detectedFormat,
      lastUpdatedAt: Date.now(),
      itemCount: safeList.length,
    };
    const newItems: VodItem[] = safeList.map((p) => ({
      id: uid(),
      sourceId: srcId,
      title: p.title,
      rawTitle: p.rawTitle,
      url: p.url,
      posterUrl: p.posterUrl,
      category: p.category,
      synopsis: p.synopsis,
      mediaType: p.mediaType,
      linkKind: p.linkKind,
      year: p.year,
      quality: p.quality,
      seasonEpisode: p.seasonEpisode,
      fileSize: p.fileSize,
      userAgent: p.userAgent,
      referrer: p.referrer,
      securityLevel: p.securityReport.level,
      securitySummary: p.securityReport.summary,
    }));

    setVodSources((prev) => [newSource, ...prev]);
    setVodItems((prev) => [...newItems, ...prev]);
    showToast(`${newItems.length} itens VOD lidos (${parsed.detectedFormat})!`);
  };

  const handleImportVodUrl = async (rawUrl: string, name: string, skipDangerous: boolean) => {
    const clean = rawUrl.trim();
    if (!clean) {
      showToast('Cole a URL do feed ou página VOD.');
      return;
    }
    const sec = analyzeUrlSecurity(clean);
    if (sec.level === 'DANGEROUS') {
      showToast(`Link bloqueado: ${sec.summary}`);
      return;
    }
    setIsImportingVod(true);
    try {
      const resp = await fetch(clean);
      if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
      const text = await resp.text();
      importVodRaw(text, name, clean, skipDangerous);
    } catch {
      showToast('Site bloqueou leitura direta (CORS/login). Cole o HTML ou XML na aba "Colar HTML / RSS / JSON".');
    } finally {
      setIsImportingVod(false);
    }
  };

  const handleRefreshVodSource = async (sourceId: string) => {
    const src = vodSources.find((s) => s.id === sourceId);
    if (!src?.sourceUrl) return;
    setIsImportingVod(true);
    try {
      const resp = await fetch(src.sourceUrl);
      if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
      const raw = await resp.text();
      const parsed = parseVodRepository(raw, src.sourceUrl);
      if (parsed.errorMessage || parsed.items.length === 0) {
        showToast(parsed.errorMessage || 'Catálogo VOD inválido.');
        return;
      }
      const safeList = parsed.items.filter((i) => i.securityReport.level !== 'DANGEROUS');
      const newItems: VodItem[] = safeList.map((p) => ({
        id: uid(),
        sourceId,
        title: p.title,
        rawTitle: p.rawTitle,
        url: p.url,
        posterUrl: p.posterUrl,
        category: p.category,
        synopsis: p.synopsis,
        mediaType: p.mediaType,
        linkKind: p.linkKind,
        year: p.year,
        quality: p.quality,
        seasonEpisode: p.seasonEpisode,
        fileSize: p.fileSize,
        userAgent: p.userAgent,
        referrer: p.referrer,
        securityLevel: p.securityReport.level,
        securitySummary: p.securityReport.summary,
      }));
      setVodItems((prev) => [...prev.filter((i) => i.sourceId !== sourceId), ...newItems]);
      setVodSources((prev) =>
        prev.map((s) =>
          s.id === sourceId
            ? { ...s, lastUpdatedAt: Date.now(), itemCount: newItems.length, detectedFormat: parsed.detectedFormat }
            : s
        )
      );
      showToast(`Catálogo VOD atualizado (${newItems.length} itens)!`);
    } catch {
      showToast('Falha ao atualizar fonte VOD.');
    } finally {
      setIsImportingVod(false);
    }
  };

  const ensureChannelsForVods = (items: VodItem[]): Channel[] => {
    const byUrl = new Map(channels.map((c) => [c.url, c]));
    const toCreate: Channel[] = [];
    const resolved: Channel[] = [];
    for (const v of items) {
      const existing = byUrl.get(v.url);
      if (existing) {
        resolved.push(existing);
      } else {
        const created: Channel = {
          id: uid(),
          sourceId: v.sourceId,
          name: v.title,
          url: v.url,
          logoUrl: v.posterUrl,
          groupTitle: v.category || 'VOD',
          tvgId: '',
          userAgent: v.userAgent,
          referrer: v.referrer,
          rawExtinf: formatExtinfBlock({
            name: v.title,
            logoUrl: v.posterUrl,
            groupTitle: v.category || 'VOD',
            tvgId: '',
            userAgent: v.userAgent,
            referrer: v.referrer,
            url: v.url,
          }),
          status: 'UNCHECKED',
          statusReason: '',
          curationStatus: 'PENDING',
          securityLevel: v.securityLevel,
          securitySummary: v.securitySummary,
          isFavorite: false,
        };
        byUrl.set(created.url, created);
        toCreate.push(created);
        resolved.push(created);
      }
    }
    if (toCreate.length > 0) {
      setChannels((prev) => [...prev, ...toCreate]);
    }
    return resolved;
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
            curationStatus: old?.curationStatus || ('PENDING' as const),
            latencyMs: old?.latencyMs,
            securityLevel: p.securityReport.level,
            securitySummary: p.securityReport.summary,
            isFavorite: old?.isFavorite || false,
            normKey: p.normKey,
            resolution: old?.resolution,
            bandwidth: old?.bandwidth,
            bestUrl: old?.bestUrl,
            score: old?.score,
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

  const setChannelCuration = (channelId: string, curation: CurationStatus, silent = false) => {
    setChannels((prev) =>
      prev.map((c) => {
        if (c.id !== channelId) return c;
        if (curation === 'NOT_WORKING') {
          return {
            ...c,
            curationStatus: 'NOT_WORKING',
            status: 'OFFLINE',
            statusReason: 'Catalogado: Não funciona',
          };
        }
        if (curation === 'PENDING' && c.statusReason === 'Catalogado: Não funciona') {
          return {
            ...c,
            curationStatus: 'PENDING',
            status: 'UNCHECKED',
            statusReason: '',
          };
        }
        return { ...c, curationStatus: curation };
      })
    );
    if (!silent) {
      showToast(
        curation === 'ADDED'
          ? 'Catalogado como Adicionado'
          : curation === 'NOT_WORKING'
            ? 'Catalogado como Não funciona'
            : 'Catalogado como Pendente'
      );
    }
  };

  const handleAddToPlaylist = (playlistId: string, ch: Channel, targetDivision?: string) => {
    const cleanDiv = targetDivision?.trim();
    setPlaylists((prev) =>
      prev.map((p) => {
        if (p.id !== playlistId) return p;
        if (p.entries.some((e) => e.channelId === ch.id)) return p;
        const curDivs = p.divisions || [];
        const nextDivs =
          cleanDiv && !curDivs.some((d) => d.toLowerCase() === cleanDiv.toLowerCase())
            ? [...curDivs, cleanDiv]
            : curDivs;
        return {
          ...p,
          divisions: nextDivs,
          updatedAt: Date.now(),
          entries: [
            ...p.entries,
            {
              entryId: uid(),
              channelId: ch.id,
              customName: ch.name,
              customGroup: cleanDiv || ch.groupTitle,
              customLogoUrl: ch.logoUrl,
            },
          ],
        };
      })
    );
    setChannelCuration(ch.id, 'ADDED', true);
    showToast(`"${ch.name}" adicionado à playlist!`);
  };

  const playNext = () => {
    const pool = selectedSourceId === 'ALL' ? channels : channels.filter((c) => c.sourceId === selectedSourceId);
    const list = pool.length > 0 ? pool : channels;
    if (list.length === 0) return;
    const idx = list.findIndex((c) => c.id === activeChannelId);
    const next = list[(idx + 1) % list.length];
    setActiveChannelId(next.id);
  };

  const confirmWorkingAndAdd = () => {
    if (!activeChannel) return;
    setChannels((prev) =>
      prev.map((c) =>
        c.id === activeChannel.id
          ? { ...c, status: 'ONLINE', statusReason: 'Confirmado no player', curationStatus: 'ADDED' }
          : c
      )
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

  const markNotWorkingAndNext = () => {
    if (!activeChannel) return;
    setChannelCuration(activeChannel.id, 'NOT_WORKING', true);
    showToast(`"${activeChannel.name}" marcado como Não funciona`);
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
      } else if (key === 'x') {
        e.preventDefault();
        markNotWorkingAndNext();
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
  }, [activeChannel, targetPlaylistId, playlists, channels, selectedSourceId]);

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
            c.id === ch.id
              ? {
                  ...c,
                  status: res.status,
                  statusReason: res.reason,
                  latencyMs: res.latencyMs,
                  resolution: res.resolution,
                  bandwidth: res.bandwidth,
                  bestUrl: res.bestUrl,
                  score: res.score,
                }
              : c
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

  const onlineCount = useMemo(() => channels.filter((c) => c.status === 'ONLINE').length, [channels]);
  const offlineCount = useMemo(() => channels.filter((c) => c.status === 'OFFLINE').length, [channels]);

  const navItems = [
    { id: 'import' as const, label: 'Importar', Icon: CloudDownload, count: sources.length, hint: 'Fontes M3U / URL' },
    { id: 'channels' as const, label: 'Canais', Icon: Tv, count: channels.length, hint: 'Lista e validação' },
    { id: 'vod' as const, label: 'VOD', Icon: Film, count: allVodItems.length, hint: 'Filmes e séries' },
    { id: 'playlists' as const, label: 'Minhas Listas', Icon: ListMusic, count: playlists.length, hint: 'Divisões e exportação' },
  ];

  const activeNavMeta = navItems.find((n) => n.id === tab) || navItems[1];

  return (
    <div className="studio-ambient flex h-screen w-screen overflow-hidden bg-[#0B0D14] text-slate-100">
      {/* Desktop Left Navigation Rail */}
      <aside className="hidden w-56 shrink-0 flex-col justify-between border-r border-slate-800/80 bg-[#0D111C] p-3.5 md:flex xl:w-64">
        <div className="space-y-6">
          <div className="flex items-center gap-3 rounded-2xl border border-slate-800/80 bg-[#121726]/90 p-2.5 shadow-lg">
            <img
              src="./app-icon.png"
              alt="Minha TV"
              className="h-10 w-10 shrink-0 rounded-xl shadow-[0_0_16px_rgba(34,211,238,0.28)]"
            />
            <div className="min-w-0">
              <div className="truncate text-base font-extrabold tracking-tight text-white">
                Minha <span className="text-cyan-400">TV</span>
              </div>
              <div className="text-[10px] font-semibold uppercase tracking-wider text-cyan-400/80">
                Desktop Studio
              </div>
            </div>
          </div>

          <nav className="space-y-1.5" aria-label="Navegação principal">
            {navItems.map(({ id, label, Icon, count }) => {
              const isActive = tab === id;
              return (
                <button
                  key={id}
                  onClick={() => setTab(id)}
                  className={`group relative flex w-full items-center justify-between rounded-xl px-3 py-2.5 text-left text-xs font-semibold transition-all ${
                    isActive
                      ? 'bg-gradient-to-r from-cyan-400/20 to-cyan-400/5 text-cyan-300 ring-1 ring-cyan-400/40'
                      : 'text-slate-400 hover:bg-slate-800/60 hover:text-slate-100'
                  }`}
                >
                  {isActive && (
                    <span className="absolute left-0 top-2 bottom-2 w-1 rounded-r-full bg-cyan-400" />
                  )}
                  <span className="flex items-center gap-2.5">
                    <Icon className={`h-4 w-4 ${isActive ? 'text-cyan-400' : 'text-slate-400 group-hover:text-slate-200'}`} />
                    <span>{label}</span>
                  </span>
                  {count > 0 && (
                    <span
                      className={`rounded-md px-1.5 py-0.5 font-mono text-[10px] tabular-nums ${
                        isActive ? 'bg-cyan-400/20 text-cyan-200' : 'bg-slate-800/80 text-slate-400'
                      }`}
                    >
                      {count.toLocaleString('pt-BR')}
                    </span>
                  )}
                </button>
              );
            })}
          </nav>
        </div>

        <div className="space-y-2.5 rounded-2xl border border-slate-800/80 bg-[#121726]/80 p-3">
          <div className="flex items-center justify-between text-[11px] font-semibold text-slate-300">
            <span>Status dos Links</span>
            <span className="h-2 w-2 rounded-full bg-emerald-400 shadow-[0_0_8px_rgba(52,211,153,0.7)]" />
          </div>
          <div className="grid grid-cols-2 gap-2 text-center">
            <div className="rounded-xl bg-[#0B0D14]/80 px-2 py-1.5">
              <div className="font-mono text-sm font-bold text-emerald-400 tabular-nums">
                {onlineCount.toLocaleString('pt-BR')}
              </div>
              <div className="text-[10px] text-slate-400">Online</div>
            </div>
            <div className="rounded-xl bg-[#0B0D14]/80 px-2 py-1.5">
              <div className="font-mono text-sm font-bold text-rose-400 tabular-nums">
                {offlineCount.toLocaleString('pt-BR')}
              </div>
              <div className="text-[10px] text-slate-400">Offline</div>
            </div>
          </div>
          <div className="text-[10px] leading-tight text-slate-500">
            Armazenamento local seguro • Nenhum canal embutido
          </div>
        </div>
      </aside>

      {/* Main Studio Shell */}
      <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
        <header className="flex h-14 shrink-0 items-center justify-between border-b border-slate-800/80 bg-[#0E1320]/85 px-4 backdrop-blur-md">
          <div className="flex items-center gap-2.5">
            <img
              src="./app-icon.png"
              alt="Minha TV"
              className="h-8 w-8 rounded-lg md:hidden"
            />
            <div>
              <h1 className="text-sm font-bold tracking-tight text-white md:text-base">
                {activeNavMeta.label}
              </h1>
              <p className="hidden text-[11px] text-slate-400 md:block">{activeNavMeta.hint}</p>
            </div>
          </div>

          <div className="flex items-center gap-2 text-[11px]">
            {batchProgress.isRunning && (
              <span className="inline-flex items-center gap-1.5 rounded-full border border-cyan-500/40 bg-cyan-500/15 px-2.5 py-1 font-semibold text-cyan-300">
                <span className="h-1.5 w-1.5 animate-ping rounded-full bg-cyan-400" />
                Validando {batchProgress.completed}/{batchProgress.total}
              </span>
            )}
            <span className="hidden rounded-full border border-slate-800 bg-[#121726] px-2.5 py-1 font-medium text-slate-300 sm:inline-flex">
              {channels.length.toLocaleString('pt-BR')} canais
            </span>
            <span className="hidden rounded-full border border-slate-800 bg-[#121726] px-2.5 py-1 font-medium text-emerald-300 sm:inline-flex">
              {onlineCount.toLocaleString('pt-BR')} online
            </span>
            <span className="hidden rounded-full border border-slate-800 bg-[#121726] px-2.5 py-1 font-medium text-cyan-300 lg:inline-flex">
              {playlists.length} listas
            </span>
            <button
              onClick={() => {
                setUpdateModalOpen(true);
                if (!availableUpdate && !isCheckingUpdate && !isDownloadingUpdate) {
                  scanForUpdates(true);
                }
              }}
              title="Verificar atualizações no GitHub"
              className={`relative inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 font-semibold transition ${
                availableUpdate
                  ? 'border-cyan-400/60 bg-cyan-400/15 text-cyan-300 hover:bg-cyan-400/25'
                  : 'border-slate-700 bg-[#121726] text-slate-300 hover:border-cyan-500/40 hover:text-cyan-300'
              }`}
            >
              <RefreshCw className={`h-3.5 w-3.5 ${isCheckingUpdate ? 'animate-spin text-cyan-400' : ''}`} />
              <span>{availableUpdate ? `v${availableUpdate.version}` : 'Atualizar'}</span>
              {availableUpdate && (
                <span className="h-2 w-2 rounded-full bg-cyan-400 shadow-[0_0_8px_rgba(34,211,238,0.85)]" />
              )}
            </button>
          </div>
        </header>

        {availableUpdate && updateBannerDismissedTag !== availableUpdate.tagName && (
          <div className="flex shrink-0 items-center justify-between gap-3 border-b border-cyan-500/30 bg-gradient-to-r from-cyan-500/15 via-[#111829] to-emerald-500/10 px-4 py-2 text-xs">
            <div className="flex min-w-0 items-center gap-2.5">
              <span className="flex h-2 w-2 shrink-0 rounded-full bg-cyan-400 shadow-[0_0_8px_rgba(34,211,238,0.9)]" />
              <span className="truncate font-semibold text-white">
                Nova versão <span className="font-mono text-cyan-300">v{availableUpdate.version}</span> disponível no GitHub!
              </span>
              <span className="hidden truncate text-slate-300 lg:inline">
                {isDownloadingUpdate
                  ? `Baixando (${downloadProgress.percent}%)...`
                  : 'Baixa e instala por cima sem perder suas playlists.'}
              </span>
            </div>
            <div className="flex shrink-0 items-center gap-1.5">
              <button
                onClick={() => setUpdateModalOpen(true)}
                className="rounded-lg bg-cyan-400 px-3 py-1 text-[11px] font-bold text-slate-950 transition hover:bg-cyan-300"
              >
                {isDownloadingUpdate ? `Baixando ${downloadProgress.percent}%` : 'Atualizar agora'}
              </button>
              <button
                onClick={() => setUpdateBannerDismissedTag(availableUpdate.tagName)}
                aria-label="Fechar aviso de atualização"
                className="rounded-lg p-1 text-slate-400 transition hover:bg-slate-800 hover:text-white"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            </div>
          </div>
        )}

        <main className="flex min-h-0 flex-1 flex-col overflow-hidden md:flex-row">
          <section className="min-h-0 flex-1 overflow-hidden border-slate-800/80 bg-[#0C101A]/90 md:w-[420px] md:flex-none md:border-r lg:w-[460px] xl:w-[500px]">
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
                  if (selectedSourceId === id) setSelectedSourceId('ALL');
                }}
                onOpenSource={(id) => {
                  setSelectedSourceId(id);
                  setTab('channels');
                }}
              />
            )}
            {tab === 'channels' && (
              <VirtualizedChannels
                channels={channels}
                sources={sources}
                selectedSourceId={selectedSourceId}
                onSelectSourceId={setSelectedSourceId}
                activeChannelId={activeChannelId}
                playlists={playlists}
                batchProgress={batchProgress}
                onPlayChannel={(c) => setActiveChannelId(c.id)}
                onToggleFavorite={(ch) =>
                  setChannels((prev) => prev.map((c) => (c.id === ch.id ? { ...c, isFavorite: !c.isFavorite } : c)))
                }
                onSetChannelCuration={(id, curation) => setChannelCuration(id, curation)}
                onAddToPlaylist={handleAddToPlaylist}
                onCreatePlaylistAndAdd={(name, ch, targetDivision) => {
                  const cleanDiv = targetDivision?.trim();
                  const created: CustomPlaylist = {
                    id: uid(),
                    name,
                    divisions: cleanDiv ? [cleanDiv] : [],
                    updatedAt: Date.now(),
                    entries: [
                      {
                        entryId: uid(),
                        channelId: ch.id,
                        customName: ch.name,
                        customGroup: cleanDiv || ch.groupTitle,
                        customLogoUrl: ch.logoUrl,
                      },
                    ],
                  };
                  setPlaylists((prev) => [created, ...prev]);
                  setTargetPlaylistId(created.id);
                  setChannelCuration(ch.id, 'ADDED', true);
                  showToast(`Playlist "${name}" criada com "${ch.name}"!`);
                }}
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
            {tab === 'vod' && (
              <VodView
                vodSources={vodSources}
                vodItems={allVodItems}
                playlists={playlists}
                isImporting={isImportingVod}
                onImportVodUrl={handleImportVodUrl}
                onImportVodText={(raw, name, baseUrl, skip) =>
                  importVodRaw(raw, name, baseUrl.trim() || undefined, skip)
                }
                onRefreshVodSource={handleRefreshVodSource}
                onDeleteVodSource={(id) => {
                  setVodSources((p) => p.filter((s) => s.id !== id));
                  setVodItems((p) => p.filter((i) => i.sourceId !== id));
                }}
                onPlayVod={(item) => {
                  const [ch] = ensureChannelsForVods([item]);
                  if (ch) setActiveChannelId(ch.id);
                }}
                onAddVodItemsToPlaylist={(playlistId, items, targetDivision) => {
                  const resolved = ensureChannelsForVods(items);
                  const cleanDiv = targetDivision?.trim();
                  setPlaylists((prev) =>
                    prev.map((p) => {
                      if (p.id !== playlistId) return p;
                      const existingIds = new Set(p.entries.map((e) => e.channelId));
                      const nextDivs =
                        cleanDiv && !(p.divisions || []).some((d) => d.toLowerCase() === cleanDiv.toLowerCase())
                          ? [...(p.divisions || []), cleanDiv]
                          : p.divisions;
                      const additions = resolved
                        .filter((c) => !existingIds.has(c.id))
                        .map((c) => ({
                          entryId: uid(),
                          channelId: c.id,
                          customName: c.name,
                          customGroup: cleanDiv || c.groupTitle,
                          customLogoUrl: c.logoUrl,
                        }));
                      return { ...p, divisions: nextDivs, updatedAt: Date.now(), entries: [...p.entries, ...additions] };
                    })
                  );
                  const resolvedIds = new Set(resolved.map((c) => c.id));
                  setChannels((prev) =>
                    prev.map((c) => (resolvedIds.has(c.id) ? { ...c, curationStatus: 'ADDED' } : c))
                  );
                  showToast(`${resolved.length} item(ns) VOD adicionados à playlist!`);
                }}
                onCreatePlaylistWithVods={(name, items, targetDivision) => {
                  const resolved = ensureChannelsForVods(items);
                  const cleanDiv = targetDivision?.trim();
                  const created: CustomPlaylist = {
                    id: uid(),
                    name,
                    divisions: cleanDiv ? [cleanDiv] : [],
                    updatedAt: Date.now(),
                    entries: resolved.map((c) => ({
                      entryId: uid(),
                      channelId: c.id,
                      customName: c.name,
                      customGroup: cleanDiv || c.groupTitle,
                      customLogoUrl: c.logoUrl,
                    })),
                  };
                  setPlaylists((prev) => [created, ...prev]);
                  setTargetPlaylistId(created.id);
                  const resolvedIds = new Set(resolved.map((c) => c.id));
                  setChannels((prev) =>
                    prev.map((c) => (resolvedIds.has(c.id) ? { ...c, curationStatus: 'ADDED' } : c))
                  );
                  showToast(`Lista "${name}" criada com ${resolved.length} item(ns) VOD!`);
                }}
                onToast={showToast}
              />
            )}
            {tab === 'playlists' && (
              <PlaylistsView
                playlists={playlists}
                channelsById={channelsById}
                onCreatePlaylist={(name, divisions) => {
                  const p: CustomPlaylist = {
                    id: uid(),
                    name,
                    divisions: divisions || [],
                    entries: [],
                    updatedAt: Date.now(),
                  };
                  setPlaylists((prev) => [p, ...prev]);
                  setTargetPlaylistId(p.id);
                  showToast(
                    divisions && divisions.length > 0
                      ? `Playlist "${name}" criada com ${divisions.length} divisão(ões)!`
                      : `Playlist "${name}" criada!`
                  );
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
                    divisions: Array.from(new Set(favs.map((c) => c.groupTitle || 'Sem grupo'))),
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
                  const favIds = new Set(favs.map((c) => c.id));
                  setChannels((prev) =>
                    prev.map((c) => (favIds.has(c.id) ? { ...c, curationStatus: 'ADDED' } : c))
                  );
                  showToast(`Lista criada com ${favs.length} favoritos!`);
                }}
                onCreateCleanPlaylist={(name, minScore) => {
                  const online = channels
                    .filter((c) => c.status === 'ONLINE' && c.securityLevel !== 'DANGEROUS')
                    .filter((c) => (c.score || computeChannelScore(c.latencyMs, c.resolution, c.bandwidth)) >= minScore);
                  if (online.length === 0) {
                    showToast('Nenhum canal Online encontrado com esses critérios. Rode o teste em lote primeiro.');
                    return;
                  }
                  const bestByNorm = new Map<string, Channel>();
                  for (const c of online) {
                    const norm = c.normKey || normalizeChannelKey(c.name) || c.url.trim().toLowerCase();
                    const cur = bestByNorm.get(norm);
                    const cScore = c.score || computeChannelScore(c.latencyMs, c.resolution, c.bandwidth);
                    const curScore = cur ? cur.score || computeChannelScore(cur.latencyMs, cur.resolution, cur.bandwidth) : -1;
                    if (!cur || cScore > curScore || (cScore === curScore && (c.latencyMs ?? 999999) < (cur.latencyMs ?? 999999))) {
                      bestByNorm.set(norm, c);
                    }
                  }
                  const sorted = Array.from(bestByNorm.values()).sort((a, b) => {
                    const ga = (a.groupTitle || 'Sem grupo').toLowerCase();
                    const gb = (b.groupTitle || 'Sem grupo').toLowerCase();
                    if (ga !== gb) return ga.localeCompare(gb);
                    return (b.score || 0) - (a.score || 0);
                  });
                  const p: CustomPlaylist = {
                    id: uid(),
                    name,
                    divisions: Array.from(new Set(sorted.map((c) => c.groupTitle || 'Sem grupo'))),
                    updatedAt: Date.now(),
                    entries: sorted.map((c) => ({
                      entryId: uid(),
                      channelId: c.id,
                      customName: c.name,
                      customGroup: c.groupTitle || 'Sem grupo',
                      customLogoUrl: c.logoUrl,
                    })),
                  };
                  setPlaylists((prev) => [p, ...prev]);
                  setTargetPlaylistId(p.id);
                  const sortedIds = new Set(sorted.map((c) => c.id));
                  setChannels((prev) =>
                    prev.map((c) => (sortedIds.has(c.id) ? { ...c, curationStatus: 'ADDED' } : c))
                  );
                  showToast(`Lista limpa criada com ${sorted.length} canais únicos!`);
                }}
                onSetPlaylistEpgUrl={(pid, epgUrl) => {
                  setPlaylists((prev) =>
                    prev.map((p) => (p.id === pid ? { ...p, epgUrl, updatedAt: Date.now() } : p))
                  );
                  showToast(epgUrl ? 'EPG (url-tvg) salvo!' : 'EPG removido.');
                }}
                onRenamePlaylist={(id, name) =>
                  setPlaylists((prev) => prev.map((p) => (p.id === id ? { ...p, name } : p)))
                }
                onDeletePlaylist={(id) => setPlaylists((prev) => prev.filter((p) => p.id !== id))}
                onAddDivision={(pid, divName) => {
                  const clean = divName.trim();
                  if (!clean) return;
                  setPlaylists((prev) =>
                    prev.map((p) => {
                      if (p.id !== pid) return p;
                      const cur = p.divisions || [];
                      if (cur.some((d) => d.toLowerCase() === clean.toLowerCase())) return p;
                      return { ...p, divisions: [...cur, clean], updatedAt: Date.now() };
                    })
                  );
                  showToast(`Divisão "${clean}" adicionada!`);
                }}
                onRemoveDivision={(pid, divName) => {
                  setPlaylists((prev) =>
                    prev.map((p) =>
                      p.id !== pid
                        ? p
                        : {
                            ...p,
                            divisions: (p.divisions || []).filter((d) => d.toLowerCase() !== divName.toLowerCase()),
                            updatedAt: Date.now(),
                          }
                    )
                  );
                  showToast(`Divisão "${divName}" removida.`);
                }}
                onMoveEntryDivision={(pid, eid, divName) => {
                  const clean = divName.trim() || 'Sem grupo';
                  setPlaylists((prev) =>
                    prev.map((p) => {
                      if (p.id !== pid) return p;
                      const curDivs = p.divisions || [];
                      const nextDivs = curDivs.some((d) => d.toLowerCase() === clean.toLowerCase())
                        ? curDivs
                        : [...curDivs, clean];
                      return {
                        ...p,
                        divisions: nextDivs,
                        updatedAt: Date.now(),
                        entries: p.entries.map((e) => (e.entryId === eid ? { ...e, customGroup: clean } : e)),
                      };
                    })
                  );
                }}
                onGroupByDivision={(pid) => {
                  setPlaylists((prev) =>
                    prev.map((p) => {
                      if (p.id !== pid) return p;
                      const order = new Map((p.divisions || []).map((d, i) => [d.toLowerCase(), i]));
                      const sorted = [...p.entries].sort((a, b) => {
                        const oa = order.get((a.customGroup || '').toLowerCase()) ?? 9999;
                        const ob = order.get((b.customGroup || '').toLowerCase()) ?? 9999;
                        if (oa !== ob) return oa - ob;
                        return (a.customGroup || '').localeCompare(b.customGroup || '');
                      });
                      return { ...p, entries: sorted, updatedAt: Date.now() };
                    })
                  );
                  showToast('Lista organizada por divisões!');
                }}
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
                  let removedCount = 0;
                  setPlaylists((prev) =>
                    prev.map((p) => {
                      if (p.id !== pid) return p;
                      const ranked = [...p.entries].sort((a, b) => {
                        const ca = channelsById.get(a.channelId);
                        const cb = channelsById.get(b.channelId);
                        const ao = ca?.status === 'ONLINE' ? 1 : 0;
                        const bo = cb?.status === 'ONLINE' ? 1 : 0;
                        if (bo !== ao) return bo - ao;
                        return (cb?.score || 0) - (ca?.score || 0);
                      });
                      const seenUrls = new Set<string>();
                      const seenNorms = new Set<string>();
                      const unique = ranked.filter((e) => {
                        const ch = channelsById.get(e.channelId);
                        const url = (ch?.bestUrl || ch?.url || e.entryId).trim().toLowerCase();
                        const norm = ch?.normKey || normalizeChannelKey(e.customName);
                        const dupUrl = seenUrls.has(url);
                        const dupNorm = Boolean(norm && seenNorms.has(norm));
                        if (dupUrl || dupNorm) {
                          removedCount++;
                          return false;
                        }
                        seenUrls.add(url);
                        if (norm) seenNorms.add(norm);
                        return true;
                      });
                      return { ...p, entries: unique };
                    })
                  );
                  showToast(
                    removedCount > 0
                      ? `${removedCount} duplicado(s) removido(s) mantendo os melhores.`
                      : 'Nenhum duplicado encontrado.'
                  );
                }}
                onPlayChannel={(c) => setActiveChannelId(c.id)}
                onSetChannelCuration={(id, curation) => setChannelCuration(id, curation)}
                onExportBackup={() => {
                  const json = JSON.stringify({ sources, channels, playlists, vodSources, vodItems }, null, 2);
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
                    setVodSources(data.vodSources || []);
                    setVodItems(data.vodItems || []);
                    showToast('Backup restaurado!');
                  } catch {
                    showToast('Arquivo JSON inválido.');
                  }
                }}
              />
            )}
          </section>

          <section className={`${activeChannel ? 'block' : 'hidden'} min-h-0 overflow-y-auto p-3 md:block md:flex-1 md:p-4 lg:p-5`}>
            <PlayerView
              channel={activeChannel}
              playlists={playlists}
              targetPlaylistId={targetPlaylistId}
              onSelectTargetPlaylist={setTargetPlaylistId}
              onConfirmWorkingAndAdd={confirmWorkingAndAdd}
              onMarkNotWorkingAndNext={markNotWorkingAndNext}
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

        <nav className="grid shrink-0 grid-cols-4 border-t border-slate-800/80 bg-[#0D111C] md:hidden">
          {navItems.map(({ id, label, Icon }) => (
            <button
              key={id}
              onClick={() => setTab(id)}
              className={`flex flex-col items-center gap-1 py-2.5 text-[11px] font-medium ${
                tab === id ? 'text-cyan-400' : 'text-slate-400'
              }`}
            >
              <Icon className="h-5 w-5" />
              <span>{label === 'Minhas Listas' ? 'Listas' : label}</span>
            </button>
          ))}
        </nav>
      </div>

      <UpdateModal
        open={updateModalOpen}
        currentVersion={appVersion}
        isDesktop={isDesktop}
        isPortable={isPortable}
        githubRepo={githubRepo}
        isChecking={isCheckingUpdate}
        availableUpdate={availableUpdate}
        upToDateMessage={upToDateMessage}
        errorMessage={updateError}
        isDownloading={isDownloadingUpdate}
        downloadProgress={downloadProgress}
        onScanNow={() => scanForUpdates(true)}
        onSaveRepoAndScan={handleSaveRepoAndScan}
        onDownloadAndInstall={handleDownloadAndInstallUpdate}
        onOpenReleasePage={handleOpenReleasePage}
        onClose={() => setUpdateModalOpen(false)}
      />

      {toast && (
        <div className="fixed bottom-16 right-4 z-50 rounded-xl border border-cyan-300/30 bg-cyan-400 px-4 py-2.5 text-xs font-bold text-slate-950 shadow-xl md:bottom-5">
          {toast}
        </div>
      )}
    </div>
  );
}
