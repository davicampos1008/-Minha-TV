const { app, BrowserWindow, session } = require('electron');
const path = require('path');

if (process.platform === 'win32') {
  app.setAppUserModelId('com.aistudio.minhatv.desktop');
}

function createWindow() {
  const mainWindow = new BrowserWindow({
    width: 1360,
    height: 860,
    minWidth: 940,
    minHeight: 620,
    backgroundColor: '#0B0D14',
    title: 'Minha TV',
    icon: path.join(__dirname, '..', 'dist', 'app-icon.png'),
    autoHideMenuBar: true,
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      webSecurity: false, // Allows testing/playing personal HTTP & cross-origin IPTV streams on Windows Desktop
    },
  });

  // Inject custom User-Agent / Referer headers requested by player/tester via query/custom header
  session.defaultSession.webRequest.onBeforeSendHeaders((details, callback) => {
    const headers = { ...details.requestHeaders };
    if (headers['X-MinhaTV-UA']) {
      headers['User-Agent'] = headers['X-MinhaTV-UA'];
      delete headers['X-MinhaTV-UA'];
    }
    if (headers['X-MinhaTV-Referer']) {
      headers['Referer'] = headers['X-MinhaTV-Referer'];
      delete headers['X-MinhaTV-Referer'];
    }
    callback({ requestHeaders: headers });
  });

  mainWindow.loadFile(path.join(__dirname, '..', 'dist', 'index.html'));
}

app.whenReady().then(() => {
  createWindow();
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});
