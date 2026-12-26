/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_APP_VERSION?: string;
  readonly VITE_GITHUB_REPO?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}

interface MinhaTvDesktopBridge {
  isDesktop: boolean;
  getAppInfo: () => Promise<{ version: string; isPortable: boolean; platform: string }>;
  downloadAndInstallUpdate: (payload: {
    downloadUrl: string;
    assetKind: 'setup' | 'portable';
    version: string;
  }) => Promise<{ ok: boolean; mode?: 'portable-overwrite' | 'nsis-overwrite'; error?: string }>;
  openExternal: (url: string) => Promise<boolean>;
  onUpdateProgress: (cb: (data: { downloaded: number; total: number; percent: number }) => void) => () => void;
}

declare global {
  interface Window {
    minhaTvDesktop?: MinhaTvDesktopBridge;
  }
}

export {};
