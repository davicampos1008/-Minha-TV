import React, { useMemo, useState } from 'react';
import { FolderOpen, RefreshCw, Shield, Trash2, Upload } from 'lucide-react';
import { PlaylistSource } from '../types';
import { analyzeUrlSecurity } from '../utils/security';

interface ImportViewProps {
  sources: PlaylistSource[];
  isImporting: boolean;
  onImportUrl: (url: string, name: string, autoUpdate: boolean, replace: boolean, skipDangerous: boolean) => void;
  onImportText: (raw: string, name: string, replace: boolean, skipDangerous: boolean) => void;
  onRefreshSource: (sourceId: string) => void;
  onDeleteSource: (sourceId: string) => void;
  onOpenSource?: (sourceId: string) => void;
}

export const ImportView: React.FC<ImportViewProps> = ({
  sources,
  isImporting,
  onImportUrl,
  onImportText,
  onRefreshSource,
  onDeleteSource,
  onOpenSource,
}) => {
  const [mode, setMode] = useState<'url' | 'file' | 'text'>('url');
  const [url, setUrl] = useState('');
  const [name, setName] = useState('');
  const [text, setText] = useState('');
  const [autoUpdate, setAutoUpdate] = useState(true);
  const [replaceExisting, setReplaceExisting] = useState(false);
  const [skipDangerous, setSkipDangerous] = useState(true);

  const security = useMemo(() => (url.trim() ? analyzeUrlSecurity(url) : null), [url]);

  const handleFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const raw = await file.text();
    onImportText(raw, name || file.name, replaceExisting, skipDangerous);
    e.target.value = '';
  };

  return (
    <div className="h-full space-y-4 overflow-y-auto p-4">
      <div>
        <h2 className="text-lg font-bold text-white">Importar Playlist IPTV</h2>
        <p className="text-xs text-slate-400">
          Nenhum canal vem embutido. Tudo é salvo localmente no seu navegador/computador (IndexedDB).
        </p>
      </div>

      <div className="grid grid-cols-3 gap-1.5 rounded-xl border border-slate-800/80 bg-[#121726] p-1">
        {(['url', 'file', 'text'] as const).map((m) => (
          <button
            key={m}
            onClick={() => setMode(m)}
            className={`rounded-lg py-2 text-xs font-semibold transition ${
              mode === m ? 'bg-cyan-400 text-slate-950 shadow-sm' : 'text-slate-300 hover:bg-slate-800/80'
            }`}
          >
            {m === 'url' ? 'Link URL' : m === 'file' ? 'Arquivo .m3u' : 'Texto colado'}
          </button>
        ))}
      </div>

      <div className="space-y-3 rounded-2xl border border-slate-800/90 bg-[#121726]/90 p-4">
        <input
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Nome da fonte (opcional)"
          className="w-full rounded-xl border border-slate-700 bg-[#0B0D14] px-3 py-2 text-sm text-white"
        />

        {mode === 'url' && (
          <>
            <input
              value={url}
              onChange={(e) => setUrl(e.target.value)}
              placeholder="https://exemplo.com/lista.m3u8"
              className="w-full rounded-xl border border-slate-700 bg-[#0B0D14] px-3 py-2 text-sm text-white"
            />
            {security && (
              <div
                className={`rounded-xl p-3 text-xs ${
                  security.level === 'SAFE'
                    ? 'bg-emerald-500/10 text-emerald-300'
                    : security.level === 'WARNING'
                      ? 'bg-amber-500/10 text-amber-300'
                      : 'bg-rose-500/15 text-rose-300'
                }`}
              >
                <div className="flex items-center gap-1.5 font-semibold">
                  <Shield className="h-4 w-4" />
                  Verificador de link: {security.level === 'SAFE' ? 'Seguro' : security.level === 'WARNING' ? 'Atenção' : 'Bloqueado'}
                </div>
                {security.reasons.map((r) => (
                  <p key={r} className="mt-1">
                    • {r}
                  </p>
                ))}
              </div>
            )}
            <label className="flex items-center gap-2 text-xs text-slate-300">
              <input type="checkbox" checked={autoUpdate} onChange={(e) => setAutoUpdate(e.target.checked)} />
              Atualizar playlist automaticamente ao abrir o app
            </label>
          </>
        )}

        {mode === 'file' && (
          <label className="flex cursor-pointer items-center justify-center gap-2 rounded-xl border border-dashed border-cyan-500/50 bg-[#0B0D14] p-6 text-sm text-cyan-300 hover:bg-slate-900">
            <Upload className="h-5 w-5" />
            <span>Selecionar arquivo .m3u / .m3u8</span>
            <input type="file" accept=".m3u,.m3u8,text/plain,audio/x-mpegurl" onChange={handleFile} className="hidden" />
          </label>
        )}

        {mode === 'text' && (
          <textarea
            value={text}
            onChange={(e) => setText(e.target.value)}
            rows={6}
            placeholder="#EXTM3U&#10;#EXTINF:-1 group-title=&quot;TV&quot;,Canal Exemplo&#10;https://..."
            className="w-full rounded-xl border border-slate-700 bg-[#0B0D14] p-3 font-mono text-xs text-white"
          />
        )}

        <div className="space-y-1.5 border-t border-slate-800 pt-2 text-xs text-slate-300">
          <label className="flex items-center gap-2">
            <input type="checkbox" checked={skipDangerous} onChange={(e) => setSkipDangerous(e.target.checked)} />
            Bloquear links suspeitos ou executáveis (.apk, .exe)
          </label>
          <label className="flex items-center gap-2">
            <input type="checkbox" checked={replaceExisting} onChange={(e) => setReplaceExisting(e.target.checked)} />
            Substituir canais importados anteriores
          </label>
        </div>

        {mode === 'url' && (
          <button
            disabled={isImporting || !url.trim()}
            onClick={() => onImportUrl(url, name, autoUpdate, replaceExisting, skipDangerous)}
            className="w-full rounded-xl bg-cyan-400 py-2.5 text-sm font-bold text-slate-950 hover:bg-cyan-300 disabled:opacity-50"
          >
            {isImporting ? 'Importando...' : 'Verificar e importar link'}
          </button>
        )}
        {mode === 'text' && (
          <button
            disabled={isImporting || !text.trim()}
            onClick={() => onImportText(text, name, replaceExisting, skipDangerous)}
            className="w-full rounded-xl bg-cyan-400 py-2.5 text-sm font-bold text-slate-950 hover:bg-cyan-300 disabled:opacity-50"
          >
            Importar texto colado
          </button>
        )}
      </div>

      {sources.length > 0 && (
        <div className="space-y-2">
          <h3 className="text-sm font-bold text-white">Fontes salvas ({sources.length})</h3>
          {sources.map((s) => (
            <div key={s.id} className="flex items-center justify-between rounded-xl border border-slate-800 bg-[#121622] p-3">
              <div className="min-w-0 flex-1">
                <div className="truncate text-sm font-semibold text-white">{s.name}</div>
                <div className="text-xs text-slate-400">{s.channelCount} canais</div>
              </div>
              <div className="flex items-center gap-1">
                {onOpenSource && (
                  <button
                    onClick={() => onOpenSource(s.id)}
                    className="inline-flex items-center gap-1 rounded-lg bg-cyan-500/15 px-2.5 py-1.5 text-[11px] font-semibold text-cyan-300 hover:bg-cyan-500/25"
                    title="Abrir e catalogar"
                  >
                    <FolderOpen className="h-3.5 w-3.5" /> Abrir
                  </button>
                )}
                {s.sourceUrl && (
                  <button
                    onClick={() => onRefreshSource(s.id)}
                    className="rounded-lg p-2 text-cyan-400 hover:bg-slate-800"
                    title="Atualizar agora"
                  >
                    <RefreshCw className="h-4 w-4" />
                  </button>
                )}
                <button
                  onClick={() => onDeleteSource(s.id)}
                  className="rounded-lg p-2 text-rose-400 hover:bg-slate-800"
                  title="Remover fonte"
                >
                  <Trash2 className="h-4 w-4" />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
