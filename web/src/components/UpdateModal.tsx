import React, { useState } from 'react';
import { Check, CloudDownload, Download, RefreshCw, Shield, X } from 'lucide-react';
import { DesktopUpdateInfo, formatBytesMb } from '../utils/updater';

interface UpdateModalProps {
  open: boolean;
  currentVersion: string;
  isDesktop: boolean;
  isPortable: boolean;
  githubRepo: string;
  isChecking: boolean;
  availableUpdate: DesktopUpdateInfo | null;
  upToDateMessage: string | null;
  errorMessage: string | null;
  isDownloading: boolean;
  downloadProgress: { downloaded: number; total: number; percent: number };
  onScanNow: () => void;
  onSaveRepoAndScan: (repo: string) => void;
  onDownloadAndInstall: () => void;
  onOpenReleasePage: (url: string) => void;
  onClose: () => void;
}

export const UpdateModal: React.FC<UpdateModalProps> = ({
  open,
  currentVersion,
  isDesktop,
  isPortable,
  githubRepo,
  isChecking,
  availableUpdate,
  upToDateMessage,
  errorMessage,
  isDownloading,
  downloadProgress,
  onScanNow,
  onSaveRepoAndScan,
  onDownloadAndInstall,
  onOpenReleasePage,
  onClose,
}) => {
  const [repoInput, setRepoInput] = useState(githubRepo);
  const [showRepoConfig, setShowRepoConfig] = useState(false);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
      <div className="w-full max-w-lg rounded-2xl border border-slate-800 bg-[#0F1422] p-5 shadow-2xl">
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl border border-cyan-500/30 bg-cyan-500/15 text-cyan-300">
              <CloudDownload className="h-5 w-5" />
            </div>
            <div>
              <h2 className="text-base font-bold text-white">Atualizações do Minha TV</h2>
              <p className="text-xs text-slate-400">
                Versão instalada: <span className="font-mono text-cyan-300">v{currentVersion}</span>
                {isDesktop ? (isPortable ? ' • Windows Portátil' : ' • Windows Instalado') : ' • Web PWA'}
              </p>
            </div>
          </div>
          <button
            onClick={onClose}
            aria-label="Fechar janela de atualizações"
            className="rounded-lg p-1.5 text-slate-400 transition hover:bg-slate-800 hover:text-white"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="mt-4 flex items-start gap-2.5 rounded-xl border border-emerald-500/25 bg-emerald-500/10 p-3 text-xs text-emerald-100">
          <Shield className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" />
          <p>
            <strong>Atualização por cima:</strong>{' '}
            {isDesktop
              ? isPortable
                ? 'substitui diretamente o arquivo .exe existente sem precisar apagar manualmente e mantém suas playlists.'
                : 'sobrescreve a instalação atual do Windows automaticamente sem desinstalar e mantém todas as playlists salvas.'
              : 'baixe o instalador atualizado do GitHub Releases para sobrescrever a versão anterior mantendo seus dados.'}
          </p>
        </div>

        <div className="mt-4 space-y-3">
          {isChecking && (
            <div className="flex items-center gap-3 rounded-xl border border-slate-800 bg-[#141A2B] p-3.5 text-xs text-slate-200">
              <RefreshCw className="h-4 w-4 animate-spin text-cyan-400" />
              <span>Varrendo GitHub Releases em {githubRepo}...</span>
            </div>
          )}

          {!isChecking && availableUpdate && (
            <div className="space-y-3 rounded-xl border border-cyan-500/35 bg-[#141A2B] p-4">
              <div className="flex items-center justify-between gap-2">
                <div className="text-sm font-bold text-cyan-300">
                  {availableUpdate.title || `Versão v${availableUpdate.version}`}
                </div>
                {availableUpdate.assetSize > 0 && (
                  <span className="rounded-full bg-slate-800 px-2 py-0.5 font-mono text-[11px] text-slate-300">
                    {formatBytesMb(availableUpdate.assetSize)}
                  </span>
                )}
              </div>

              {availableUpdate.notes && (
                <p className="max-h-28 overflow-y-auto whitespace-pre-line text-xs leading-relaxed text-slate-300">
                  {availableUpdate.notes}
                </p>
              )}

              {isDownloading ? (
                <div className="space-y-1.5">
                  <div className="h-2.5 w-full overflow-hidden rounded-full bg-slate-800">
                    <div
                      className="h-full rounded-full bg-gradient-to-r from-cyan-400 to-emerald-400 transition-all"
                      style={{ width: `${Math.max(4, downloadProgress.percent)}%` }}
                    />
                  </div>
                  <div className="flex items-center justify-between text-[11px] text-cyan-300">
                    <span>
                      Baixando {availableUpdate.assetName}... ({downloadProgress.percent}%)
                    </span>
                    <span className="font-mono">
                      {formatBytesMb(downloadProgress.downloaded)}
                      {downloadProgress.total > 0 ? ` / ${formatBytesMb(downloadProgress.total)}` : ''}
                    </span>
                  </div>
                </div>
              ) : (
                <div className="flex flex-wrap items-center gap-2">
                  <button
                    onClick={onDownloadAndInstall}
                    className="inline-flex flex-1 items-center justify-center gap-2 rounded-xl bg-cyan-400 px-4 py-2.5 text-xs font-bold text-slate-950 transition hover:bg-cyan-300"
                  >
                    <Download className="h-4 w-4" />
                    {isDesktop ? 'Baixar e instalar por cima agora' : `Baixar ${availableUpdate.assetName}`}
                  </button>
                  {availableUpdate.htmlUrl && (
                    <button
                      onClick={() => onOpenReleasePage(availableUpdate.htmlUrl)}
                      className="rounded-xl border border-slate-700 px-3 py-2.5 text-xs font-semibold text-slate-300 transition hover:bg-slate-800"
                    >
                      Ver no GitHub
                    </button>
                  )}
                </div>
              )}
            </div>
          )}

          {!isChecking && !availableUpdate && upToDateMessage && (
            <div className="flex items-center gap-2.5 rounded-xl border border-slate-800 bg-[#141A2B] p-3.5 text-xs text-slate-200">
              <Check className="h-4 w-4 shrink-0 text-emerald-400" />
              <span>{upToDateMessage}</span>
            </div>
          )}

          {errorMessage && (
            <div className="rounded-xl border border-rose-500/35 bg-rose-500/10 p-3 text-xs text-rose-300">
              {errorMessage}
            </div>
          )}
        </div>

        <div className="mt-4 flex flex-col gap-2">
          <button
            onClick={onScanNow}
            disabled={isChecking || isDownloading}
            className="inline-flex w-full items-center justify-center gap-2 rounded-xl border border-slate-700 bg-[#141A2B] px-4 py-2.5 text-xs font-semibold text-slate-100 transition hover:border-cyan-500/50 hover:text-cyan-300 disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${isChecking ? 'animate-spin' : ''}`} />
            Varrer atualizações agora
          </button>

          <button
            onClick={() => {
              setRepoInput(githubRepo);
              setShowRepoConfig((v) => !v);
            }}
            className="self-start text-[11px] text-slate-400 transition hover:text-cyan-300"
          >
            {showRepoConfig ? 'Ocultar repositório GitHub' : `Repositório: ${githubRepo} (alterar)`}
          </button>

          {showRepoConfig && (
            <div className="flex gap-2">
              <input
                type="text"
                value={repoInput}
                onChange={(e) => setRepoInput(e.target.value)}
                placeholder="usuario/repositorio"
                className="flex-1 rounded-xl border border-slate-700 bg-[#0B0D14] px-3 py-2 text-xs text-white outline-none focus:border-cyan-400"
              />
              <button
                onClick={() => onSaveRepoAndScan(repoInput)}
                disabled={isChecking || isDownloading}
                className="rounded-xl bg-slate-800 px-3 py-2 text-xs font-semibold text-cyan-300 transition hover:bg-slate-700 disabled:opacity-50"
              >
                Salvar e varrer
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
