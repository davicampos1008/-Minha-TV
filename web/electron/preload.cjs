const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('minhaTvDesktop', {
  isDesktop: true,
  getAppInfo: () => ipcRenderer.invoke('app:info'),
  downloadAndInstallUpdate: (payload) => ipcRenderer.invoke('app:downloadAndInstallUpdate', payload),
  openExternal: (url) => ipcRenderer.invoke('app:openExternal', url),
  onUpdateProgress: (callback) => {
    if (typeof callback !== 'function') return () => {};
    const listener = (_event, data) => callback(data);
    ipcRenderer.on('updater:progress', listener);
    return () => {
      ipcRenderer.removeListener('updater:progress', listener);
    };
  },
});
