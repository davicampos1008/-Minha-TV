import React, { useMemo, useState } from 'react';
import {
  Check,
  CloudDownload,
  Copy,
  Download,
  ExternalLink,
  Film,
  Play,
  Plus,
  RefreshCw,
  Search,
  Shield,
  Trash2,
  Tv,
  X,
} from 'lucide-react';
import { CustomPlaylist, VodItem, VodMediaType, VodSource } from '../types';
import { serializeVodItemsToM3u } from '../utils/vodParser';

interface VodViewProps {
  vodSources: VodSource[];
  vodItems: VodItem[];
  playlists: CustomPlaylist[];
  isImporting: boolean;
  onImportVodUrl: (url: string, name: string, skipDangerous: boolean) => void;
  onImportVodText: (raw: string, name: string, baseUrl: string, skipDangerous: boolean) => void;
  onRefreshVodSource: (sourceId: string) => void;
  onDeleteVodSource: (sourceId: string) => void;
  onPlayVod: (item: VodItem) => void;
  onAddVodItemsToPlaylist: (playlistId: string, items: VodItem[], targetDivision?: string) => void;
  onCreatePlaylistWithVods: (playlistName: string, items: VodItem[], targetDivision?: string) => void;
  onToast: (msg: string) => void;
}

export const VodView: React.FC<VodViewProps> = ({
  vodSources,
  vodItems,
  playlists,
  isImporting,
  onImportVodUrl,
  onImportVodText,
  onRefreshVodSource,
  onDeleteVodSource,
  onPlayVod,
  onAddVodItemsToPlaylist,
  onCreatePlaylistWithVods,
  onToast,
}) => {
  const [showImporter, setShowImporter] = useState(vodItems.length === 0);
  const [mode, setMode] = useState<'url' | 'paste'>('url');
  const [url, setUrl] = useState('');
  const [sourceName, setSourceName] = useState('');
  const [pastedText, setPastedText] = useState('');
  const [pastedBaseUrl, setPastedBaseUrl] = useState('');
  const [skipDangerous, setSkipDangerous] = useState(true);

  const [search, setSearch] = useState('');
  const [mediaType, setMediaType] = useState<'ALL' | VodMediaType>('ALL');
  const [onlyDirect, setOnlyDirect] = useState(false);
  const [selectedCategory, setSelectedCategory] = useState('ALL');
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [detailItem, setDetailItem] = useState<VodItem | null>(null);
  const [pickerItems, setPickerItems] = useState<VodItem[] | null>(null);
  const [newPlaylistName, setNewPlaylistName] = useState('');
  const [targetDivision, setTargetDivision] = useState('');

  const knownDivisions = useMemo(() => {
    const set = new Set<string>();
    for (const p of playlists) {
      for (const d of p.divisions || []) set.add(d);
    }
    return Array.from(set);
  }, [playlists]);

  const categories = useMemo(() => {
    const set = new Set<string>();
    for (const item of vodItems) {
      if (item.category) set.add(item.category);
    }
    return Array.from(set).sort();
  }, [vodItems]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return vodItems.filter((item) => {
      if (mediaType !== 'ALL' && item.mediaType !== mediaType) return false;
      if (onlyDirect && item.linkKind !== 'DIRECT_STREAM') return false;
      if (selectedCategory !== 'ALL' && item.category !== selectedCategory) return false;
      if (q) {
        const hay = `${item.title} ${item.rawTitle} ${item.category} ${item.quality} ${item.year}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });
  }, [vodItems, search, mediaType, onlyDirect, selectedCategory]);

  const toggleSelect = (id: string) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const selectedList = useMemo(
    () => vodItems.filter((i) => selectedIds.has(i.id)),
    [vodItems, selectedIds]
  );

  const exportSelectedM3u = () => {
    if (selectedList.length === 0) return;
    const m3u = serializeVodItemsToM3u(selectedList);
    const blob = new Blob([m3u], { type: 'audio/x-mpegurl' });
    const dlUrl = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = dlUrl;
    a.download = 'vod_selecionados.m3u';
    a.click();
    URL.revokeObjectURL(dlUrl);
    onToast(`${selectedList.length} links VOD exportados em .m3u!`);
  };

  return (
    <div className="flex h-full flex-col overflow-y-auto p-3 space-y-3">
      <div className="flex items-center justify-between gap-2">
        <div>
          <h2 className="text-lg font-bold text-white">Repertório VOD ({vodItems.length})</h2>
          <p className="text-xs text-slate-400">
            Leia feeds RSS, JSON, páginas HTML ou playlists .m3u para visualizar e selecionar filmes e séries.
          </p>
        </div>
        <button
          onClick={() => setShowImporter((v) => !v)}
          className="inline-flex shrink-0 items-center gap-1.5 rounded-xl bg-slate-800 px-3 py-2 text-xs font-semibold text-cyan-300 hover:bg-slate-700"
        >
          {showImporter ? <X className="h-4 w-4" /> : <Plus className="h-4 w-4" />}
          {showImporter ? 'Fechar' : 'Novo link VOD'}
        </button>
      </div>

      {showImporter && (
        <div className="space-y-2.5 rounded-2xl border border-slate-800 bg-[#121622] p-3.5">
          <div className="grid grid-cols-2 gap-2 rounded-xl bg-[#0B0D14] p-1">
            <button
              onClick={() => setMode('url')}
              className={`rounded-lg py-1.5 text-xs font-semibold ${
                mode === 'url' ? 'bg-cyan-400 text-slate-950' : 'text-slate-300'
              }`}
            >
              Ler Link VOD
            </button>
            <button
              onClick={() => setMode('paste')}
              className={`rounded-lg py-1.5 text-xs font-semibold ${
                mode === 'paste' ? 'bg-cyan-400 text-slate-950' : 'text-slate-300'
              }`}
            >
              Colar HTML / RSS / JSON
            </button>
          </div>

          <input
            value={sourceName}
            onChange={(e) => setSourceName(e.target.value)}
            placeholder="Nome da fonte VOD (opcional)"
            className="w-full rounded-xl border border-slate-700 bg-[#0B0D14] px-3 py-2 text-xs text-white"
          />

          {mode === 'url' ? (
            <>
              <input
                value={url}
                onChange={(e) => setUrl(e.target.value)}
                placeholder="https://exemplo.com/rss ou /filmes.json ou /vod.m3u"
                className="w-full rounded-xl border border-slate-700 bg-[#0B0D14] px-3 py-2 text-xs text-white"
              />
              <p className="text-[11px] text-slate-400">
                Dica: se um site exigir login ou bloquear CORS no navegador, abra a página no navegador, copie o código-fonte (HTML/RSS) e use a aba &quot;Colar HTML / RSS / JSON&quot;.
              </p>
            </>
          ) : (
            <>
              <input
                value={pastedBaseUrl}
                onChange={(e) => setPastedBaseUrl(e.target.value)}
                placeholder="URL base do site (opcional, resolve links relativos)"
                className="w-full rounded-xl border border-slate-700 bg-[#0B0D14] px-3 py-2 text-xs text-white"
              />
              <textarea
                value={pastedText}
                onChange={(e) => setPastedText(e.target.value)}
                rows={4}
                placeholder="Cole aqui o HTML, XML/RSS, JSON ou lista de links..."
                className="w-full rounded-xl border border-slate-700 bg-[#0B0D14] p-2.5 font-mono text-xs text-white"
              />
            </>
          )}

          <label className="flex items-center gap-2 text-xs text-slate-300">
            <input type="checkbox" checked={skipDangerous} onChange={(e) => setSkipDangerous(e.target.checked)} />
            Bloquear links de risco (.apk, .exe)
          </label>

          <button
            disabled={isImporting}
            onClick={() => {
              if (mode === 'url') {
                onImportVodUrl(url, sourceName, skipDangerous);
              } else {
                onImportVodText(pastedText, sourceName, pastedBaseUrl, skipDangerous);
              }
            }}
            className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-cyan-400 py-2.5 text-xs font-bold text-slate-950 hover:bg-cyan-300 disabled:opacity-50"
          >
            <CloudDownload className="h-4 w-4" />
            {isImporting ? 'Lendo repertório VOD...' : 'Ler filmes e séries'}
          </button>
        </div>
      )}

      {vodSources.length > 0 && (
        <div className="flex gap-2 overflow-x-auto pb-1">
          {vodSources.map((src) => (
            <div
              key={src.id}
              className="flex shrink-0 items-center gap-2 rounded-xl border border-slate-800 bg-[#121622] px-3 py-1.5"
            >
              <div>
                <div className="text-xs font-semibold text-white">{src.name}</div>
                <div className="text-[11px] text-slate-400">
                  {src.itemCount} itens • {src.detectedFormat}
                </div>
              </div>
              {src.sourceUrl && (
                <button
                  onClick={() => onRefreshVodSource(src.id)}
                  title="Atualizar fonte VOD"
                  className="rounded-lg p-1.5 text-cyan-400 hover:bg-slate-800"
                >
                  <RefreshCw className="h-3.5 w-3.5" />
                </button>
              )}
              <button
                onClick={() => onDeleteVodSource(src.id)}
                title="Excluir fonte VOD"
                className="rounded-lg p-1.5 text-rose-400 hover:bg-slate-800"
              >
                <Trash2 className="h-3.5 w-3.5" />
              </button>
            </div>
          ))}
        </div>
      )}

      <div className="space-y-2">
        <div className="relative">
          <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Buscar filme, série, ano ou qualidade (1080p, 4K)..."
            className="w-full rounded-xl border border-slate-700 bg-[#121622] py-2 pl-9 pr-3 text-xs text-white"
          />
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          {([
            ['ALL', 'Todos'],
            ['MOVIE', 'Filmes'],
            ['SERIES', 'Séries'],
          ] as const).map(([key, label]) => (
            <button
              key={key}
              onClick={() => setMediaType(key)}
              className={`rounded-lg px-2.5 py-1 text-xs font-semibold ${
                mediaType === key ? 'bg-cyan-400 text-slate-950' : 'bg-slate-800 text-slate-300'
              }`}
            >
              {label}
            </button>
          ))}
          <button
            onClick={() => setOnlyDirect((v) => !v)}
            className={`rounded-lg px-2.5 py-1 text-xs font-semibold ${
              onlyDirect ? 'bg-emerald-500 text-slate-950' : 'bg-slate-800 text-slate-300'
            }`}
          >
            Só reproduzíveis
          </button>
          {categories.length > 0 && (
            <select
              value={selectedCategory}
              onChange={(e) => setSelectedCategory(e.target.value)}
              className="rounded-lg border border-slate-700 bg-slate-800 px-2 py-1 text-xs text-slate-200"
            >
              <option value="ALL">Todas categorias ({categories.length})</option>
              {categories.map((c) => (
                <option key={c} value={c}>
                  {c}
                </option>
              ))}
            </select>
          )}
        </div>
      </div>

      {selectedIds.size > 0 && (
        <div className="space-y-2 rounded-xl border border-cyan-500/40 bg-cyan-500/10 p-2.5">
          <div className="flex items-center justify-between text-xs">
            <span className="font-bold text-cyan-300">{selectedIds.size} link(s) VOD selecionado(s)</span>
            <div className="flex gap-2">
              <button
                onClick={() => setSelectedIds(new Set(filtered.map((i) => i.id)))}
                className="text-cyan-300 hover:underline"
              >
                Todos visíveis
              </button>
              <button onClick={() => setSelectedIds(new Set())} className="text-slate-300 hover:underline">
                Limpar
              </button>
            </div>
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              onClick={() => setPickerItems(selectedList)}
              className="inline-flex items-center gap-1 rounded-lg bg-cyan-400 px-3 py-1.5 text-xs font-bold text-slate-950"
            >
              <Plus className="h-3.5 w-3.5" /> + Minha Playlist
            </button>
            <button
              onClick={exportSelectedM3u}
              className="inline-flex items-center gap-1 rounded-lg bg-slate-800 px-3 py-1.5 text-xs font-semibold text-white"
            >
              <Download className="h-3.5 w-3.5" /> Exportar .m3u
            </button>
          </div>
        </div>
      )}

      {filtered.length === 0 ? (
        <div className="rounded-2xl border border-slate-800 bg-[#121622] p-6 text-center text-xs text-slate-400">
          {vodItems.length === 0
            ? 'Nenhum catálogo VOD carregado. Cole acima um link RSS, JSON, página HTML ou importe uma playlist M3U com filmes/séries.'
            : 'Nenhum título encontrado para os filtros aplicados.'}
        </div>
      ) : (
        <div className="space-y-2 pb-4">
          {filtered.map((item) => {
            const isSelected = selectedIds.has(item.id);
            const isDirect = item.linkKind === 'DIRECT_STREAM';
            return (
              <div
                key={item.id}
                className={`flex items-center gap-2.5 rounded-xl border p-2.5 transition ${
                  isSelected
                    ? 'border-cyan-400/60 bg-cyan-500/10'
                    : 'border-slate-800 bg-[#121622] hover:border-slate-700'
                }`}
              >
                <button
                  onClick={() => toggleSelect(item.id)}
                  className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-md border ${
                    isSelected ? 'border-cyan-400 bg-cyan-400 text-slate-950' : 'border-slate-600 bg-[#0B0D14]'
                  }`}
                  title="Selecionar"
                >
                  {isSelected && <Check className="h-4 w-4" />}
                </button>

                <button
                  onClick={() => setDetailItem(item)}
                  className="flex min-w-0 flex-1 items-center gap-2.5 text-left"
                >
                  <div className="flex h-14 w-10 shrink-0 items-center justify-center overflow-hidden rounded-lg bg-[#1A2033]">
                    {item.posterUrl ? (
                      <img src={item.posterUrl} alt="" className="h-full w-full object-cover" loading="lazy" />
                    ) : item.mediaType === 'SERIES' ? (
                      <Tv className="h-5 w-5 text-cyan-400/70" />
                    ) : (
                      <Film className="h-5 w-5 text-cyan-400/70" />
                    )}
                  </div>

                  <div className="min-w-0 flex-1 space-y-1">
                    <div className="truncate text-sm font-semibold text-white">{item.title}</div>
                    <div className="truncate text-[11px] text-cyan-300">
                      {[
                        item.mediaType === 'SERIES' ? 'Série' : item.mediaType === 'MOVIE' ? 'Filme' : 'VOD',
                        item.seasonEpisode,
                        item.year,
                        item.quality,
                        item.fileSize,
                      ]
                        .filter(Boolean)
                        .join(' • ')}
                    </div>
                    <div className="flex items-center gap-1.5 text-[10px]">
                      <span
                        className={`rounded-full px-2 py-0.5 font-semibold ${
                          isDirect
                            ? 'bg-emerald-500/15 text-emerald-300'
                            : 'bg-amber-500/15 text-amber-300'
                        }`}
                      >
                        {isDirect ? 'Stream direto' : 'Link externo'}
                      </span>
                      <span
                        className={`inline-flex items-center gap-0.5 rounded-full px-2 py-0.5 ${
                          item.securityLevel === 'SAFE'
                            ? 'bg-emerald-500/10 text-emerald-300'
                            : item.securityLevel === 'WARNING'
                              ? 'bg-amber-500/10 text-amber-300'
                              : 'bg-rose-500/15 text-rose-300'
                        }`}
                      >
                        <Shield className="h-2.5 w-2.5" />
                        {item.securityLevel === 'SAFE'
                          ? 'Seguro'
                          : item.securityLevel === 'WARNING'
                            ? 'Atenção'
                            : 'Risco'}
                      </span>
                    </div>
                  </div>
                </button>

                <div className="flex shrink-0 items-center gap-1">
                  {isDirect ? (
                    <button
                      onClick={() => onPlayVod(item)}
                      title="Assistir"
                      className="rounded-lg p-2 text-emerald-400 hover:bg-slate-800"
                    >
                      <Play className="h-4 w-4" />
                    </button>
                  ) : (
                    <a
                      href={item.url}
                      target="_blank"
                      rel="noopener noreferrer"
                      title="Abrir link externo"
                      className="rounded-lg p-2 text-cyan-400 hover:bg-slate-800"
                    >
                      <ExternalLink className="h-4 w-4" />
                    </a>
                  )}
                  <button
                    onClick={() => setPickerItems([item])}
                    title="Adicionar à playlist"
                    className="rounded-lg p-2 text-cyan-400 hover:bg-slate-800"
                  >
                    <Plus className="h-4 w-4" />
                  </button>
                  <button
                    onClick={() => {
                      navigator.clipboard.writeText(item.url);
                      onToast('Link VOD copiado!');
                    }}
                    title="Copiar link"
                    className="rounded-lg p-2 text-slate-300 hover:bg-slate-800"
                  >
                    <Copy className="h-4 w-4" />
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {detailItem && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4">
          <div className="max-h-[85vh] w-full max-w-lg space-y-3 overflow-y-auto rounded-2xl border border-slate-700 bg-[#121622] p-5">
            <div className="flex items-start justify-between gap-2">
              <h3 className="text-base font-bold text-white">{detailItem.title}</h3>
              <button onClick={() => setDetailItem(null)} className="text-slate-400 hover:text-white">
                <X className="h-5 w-5" />
              </button>
            </div>
            <div className="text-xs font-semibold text-cyan-300">
              {[
                detailItem.mediaType === 'SERIES' ? 'Série' : detailItem.mediaType === 'MOVIE' ? 'Filme' : 'VOD',
                detailItem.seasonEpisode,
                detailItem.year,
                detailItem.quality,
                detailItem.fileSize,
              ]
                .filter(Boolean)
                .join(' • ')}
            </div>
            {detailItem.category && (
              <div className="text-xs text-slate-400">Categoria: {detailItem.category}</div>
            )}
            {detailItem.synopsis && (
              <p className="rounded-xl bg-[#0B0D14] p-3 text-xs leading-relaxed text-slate-200">
                {detailItem.synopsis}
              </p>
            )}
            <div className="space-y-1 rounded-xl border border-slate-800 bg-[#0B0D14] p-3 text-xs">
              <div className="text-slate-300">Segurança: {detailItem.securitySummary}</div>
              <div className="break-all font-mono text-[11px] text-slate-400">{detailItem.url}</div>
            </div>
            <div className="flex flex-wrap justify-end gap-2 pt-1">
              <button
                onClick={() => {
                  navigator.clipboard.writeText(detailItem.url);
                  onToast('Link VOD copiado!');
                }}
                className="inline-flex items-center gap-1 rounded-xl bg-slate-800 px-3 py-2 text-xs text-white"
              >
                <Copy className="h-3.5 w-3.5" /> Copiar
              </button>
              <button
                onClick={() => {
                  const target = detailItem;
                  setDetailItem(null);
                  setPickerItems([target]);
                }}
                className="inline-flex items-center gap-1 rounded-xl bg-slate-800 px-3 py-2 text-xs text-cyan-300"
              >
                <Plus className="h-3.5 w-3.5" /> + Playlist
              </button>
              {detailItem.linkKind === 'DIRECT_STREAM' ? (
                <button
                  onClick={() => {
                    const target = detailItem;
                    setDetailItem(null);
                    onPlayVod(target);
                  }}
                  className="inline-flex items-center gap-1 rounded-xl bg-emerald-400 px-4 py-2 text-xs font-bold text-slate-950"
                >
                  <Play className="h-3.5 w-3.5" /> Assistir agora
                </button>
              ) : (
                <a
                  href={detailItem.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1 rounded-xl bg-cyan-400 px-4 py-2 text-xs font-bold text-slate-950"
                >
                  <ExternalLink className="h-3.5 w-3.5" /> Abrir link
                </a>
              )}
            </div>
          </div>
        </div>
      )}

      {pickerItems && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4">
          <div className="w-full max-w-sm space-y-3 rounded-2xl border border-slate-700 bg-[#121622] p-5">
            <h3 className="text-base font-bold text-white">
              Adicionar {pickerItems.length === 1 ? `"${pickerItems[0].title}"` : `${pickerItems.length} itens VOD`}
            </h3>
            <div className="space-y-1.5">
              <input
                value={targetDivision}
                onChange={(e) => setTargetDivision(e.target.value)}
                placeholder="Divisão / Categoria (opcional — vazio usa original)"
                className="w-full rounded-xl border border-slate-700 bg-[#0B0D14] px-3 py-2 text-xs text-white"
              />
              {knownDivisions.length > 0 && (
                <div className="flex flex-wrap gap-1">
                  <button
                    onClick={() => setTargetDivision('')}
                    className={`rounded-lg px-2 py-0.5 text-[11px] ${
                      !targetDivision ? 'bg-cyan-400 text-slate-950 font-semibold' : 'bg-slate-800 text-slate-300'
                    }`}
                  >
                    Original
                  </button>
                  {knownDivisions.map((d) => (
                    <button
                      key={d}
                      onClick={() => setTargetDivision(d)}
                      className={`rounded-lg px-2 py-0.5 text-[11px] ${
                        targetDivision.toLowerCase() === d.toLowerCase()
                          ? 'bg-cyan-400 text-slate-950 font-semibold'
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
              <div className="max-h-48 space-y-1.5 overflow-y-auto">
                {playlists.map((p) => (
                  <button
                    key={p.id}
                    onClick={() => {
                      const div = targetDivision.trim() || undefined;
                      onAddVodItemsToPlaylist(p.id, pickerItems, div);
                      setSelectedIds(new Set());
                      setTargetDivision('');
                      setPickerItems(null);
                    }}
                    className="flex w-full items-center justify-between rounded-xl bg-[#0B0D14] px-3 py-2 text-xs text-white hover:bg-slate-800"
                  >
                    <div className="text-left">
                      <div className="font-semibold">{p.name}</div>
                      {p.divisions && p.divisions.length > 0 && (
                        <div className="text-[10px] text-cyan-300">Divisões: {p.divisions.join(', ')}</div>
                      )}
                    </div>
                    <span className="text-slate-400">{p.entries.length} itens</span>
                  </button>
                ))}
              </div>
            )}
            <div className="space-y-2 border-t border-slate-800 pt-2">
              <input
                value={newPlaylistName}
                onChange={(e) => setNewPlaylistName(e.target.value)}
                placeholder="Nome de uma nova playlist..."
                className="w-full rounded-xl border border-slate-700 bg-[#0B0D14] px-3 py-2 text-xs text-white"
              />
              <div className="flex justify-end gap-2">
                <button
                  onClick={() => setPickerItems(null)}
                  className="px-3 py-1.5 text-xs text-slate-300"
                >
                  Cancelar
                </button>
                <button
                  onClick={() => {
                    const name = newPlaylistName.trim() || 'Meus VODs';
                    const div = targetDivision.trim() || undefined;
                    onCreatePlaylistWithVods(name, pickerItems, div);
                    setNewPlaylistName('');
                    setTargetDivision('');
                    setSelectedIds(new Set());
                    setPickerItems(null);
                  }}
                  className="rounded-xl bg-cyan-400 px-3 py-1.5 text-xs font-bold text-slate-950"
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
