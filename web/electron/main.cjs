const { app, BrowserWindow, ipcMain, session, shell } = require('electron');
const { spawn } = require('child_process');
const fs = require('fs');
const https = require('https');
const path = require('path');

if (process.platform === 'win32') {
  app.setAppUserModelId('com.aistudio.minhatv.desktop');
}

const ALLOWED_GITHUB_HOSTS = new Set([
  'github.com',
  'api.github.com',
  'objects.githubusercontent.com',
  'release-assets.githubusercontent.com',
  'codeload.github.com',
]);

function isAllowedGitHubUrl(rawUrl) {
  try {
    const parsed = new URL(rawUrl);
    return parsed.protocol === 'https:' && ALLOWED_GITHUB_HOSTS.has(parsed.hostname.toLowerCase());
  } catch {
    return false;
  }
}

function downloadFileWithRedirects(downloadUrl, destPath, onProgress, redirectCount = 0) {
  return new Promise((resolve, reject) => {
    if (redirectCount > 5) {
      reject(new Error('Muitos redirecionamentos ao baixar a atualização.'));
      return;
    }
    if (!isAllowedGitHubUrl(downloadUrl)) {
      reject(new Error('URL de download não autorizada.'));
      return;
    }

    const req = https.get(
      downloadUrl,
      {
        headers: {
          'User-Agent': `MinhaTV-Desktop/${app.getVersion()}`,
          Accept: 'application/octet-stream',
        },
        timeout: 45000,
      },
      (res) => {
        const status = res.statusCode || 0;
        if (status >= 300 && status < 400 && res.headers.location) {
          res.resume();
          const nextUrl = new URL(res.headers.location, downloadUrl).toString();
          downloadFileWithRedirects(nextUrl, destPath, onProgress, redirectCount + 1)
            .then(resolve)
            .catch(reject);
          return;
        }
        if (status !== 200) {
          res.resume();
          reject(new Error(`Falha ao baixar atualização (HTTP ${status}).`));
          return;
        }

        const total = Number(res.headers['content-length'] || 0);
        let downloaded = 0;
        let lastEmit = 0;
        const partPath = `${destPath}.part`;

        const out = fs.createWriteStream(partPath);
        res.on('data', (chunk) => {
          downloaded += chunk.length;
          const now = Date.now();
          if (now - lastEmit >= 120 || (total > 0 && downloaded >= total)) {
            lastEmit = now;
            const percent = total > 0 ? Math.min(100, Math.round((downloaded / total) * 100)) : 0;
            onProgress({ downloaded, total, percent });
          }
        });

        res.pipe(out);

        out.on('finish', () => {
          out.close(() => {
            try {
              const stat = fs.statSync(partPath);
              if (stat.size < 512 * 1024) {
                fs.rmSync(partPath, { force: true });
                reject(new Error('Arquivo baixado incompleto ou inválido.'));
                return;
              }
              const header = Buffer.alloc(2);
              const fd = fs.openSync(partPath, 'r');
              fs.readSync(fd, header, 0, 2, 0);
              fs.closeSync(fd);
              // Verify Windows PE executable signature ("MZ")
              if (header[0] !== 0x4d || header[1] !== 0x5a) {
                fs.rmSync(partPath, { force: true });
                reject(new Error('O arquivo baixado não é um executável Windows válido.'));
                return;
              }
              // Overwrite existing cached update executable cleanly
              fs.rmSync(destPath, { force: true });
              fs.renameSync(partPath, destPath);
              onProgress({ downloaded: stat.size, total: Math.max(total, stat.size), percent: 100 });
              resolve(destPath);
            } catch (err) {
              fs.rmSync(partPath, { force: true });
              reject(err);
            }
          });
        });

        out.on('error', (err) => {
          fs.rmSync(partPath, { force: true });
          reject(err);
        });
      }
    );

    req.on('timeout', () => {
      req.destroy(new Error('Tempo limite excedido ao baixar atualização.'));
    });
    req.on('error', reject);
  });
}

function launchWindowsOverwriteInstall(downloadedExePath) {
  const portableTarget = process.env.PORTABLE_EXECUTABLE_FILE;
  if (portableTarget && portableTarget.toLowerCase().endsWith('.exe') && fs.existsSync(portableTarget)) {
    // Portable mode: wait for current PID to close, overwrite the existing .exe directly, then relaunch it.
    // Paths are passed exclusively via environment variables to avoid any shell/command injection.
    const psScript = [
      '$ErrorActionPreference = "SilentlyContinue"',
      '$pidToWait = [int]$env:MINHATV_PID',
      'if ($pidToWait -gt 0) { Wait-Process -Id $pidToWait -Timeout 25 }',
      'for ($i = 0; $i -lt 20; $i++) {',
      '  try {',
      '    Copy-Item -LiteralPath $env:MINHATV_SRC_EXE -Destination $env:MINHATV_DST_EXE -Force -ErrorAction Stop',
      '    Remove-Item -LiteralPath $env:MINHATV_SRC_EXE -Force -ErrorAction SilentlyContinue',
      '    Start-Process -FilePath $env:MINHATV_DST_EXE',
      '    exit 0',
      '  } catch {',
      '    Start-Sleep -Milliseconds 400',
      '  }',
      '}',
    ].join('; ');

    const child = spawn(
      'powershell.exe',
      ['-NoProfile', '-NonInteractive', '-WindowStyle', 'Hidden', '-Command', psScript],
      {
        detached: true,
        stdio: 'ignore',
        shell: false,
        env: {
          ...process.env,
          MINHATV_PID: String(process.pid),
          MINHATV_SRC_EXE: downloadedExePath,
          MINHATV_DST_EXE: portableTarget,
        },
      }
    );
    child.unref();
    setTimeout(() => app.quit(), 450);
    return 'portable-overwrite';
  }

  // Installed NSIS mode: run NSIS silently (/S) to overwrite existing install in place and relaunch automatically
  const child = spawn(downloadedExePath, ['/S'], {
    detached: true,
    stdio: 'ignore',
    shell: false,
  });
  child.unref();
  setTimeout(() => app.quit(), 450);
  return 'nsis-overwrite';
}

let mainWindowRef = null;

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
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      webSecurity: false, // Allows testing/playing personal HTTP & cross-origin IPTV streams on Windows Desktop
    },
  });

  mainWindowRef = mainWindow;
  mainWindow.on('closed', () => {
    if (mainWindowRef === mainWindow) mainWindowRef = null;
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

ipcMain.handle('app:info', () => ({
  version: app.getVersion(),
  isPortable: Boolean(process.env.PORTABLE_EXECUTABLE_FILE),
  platform: process.platform,
}));

ipcMain.handle('app:openExternal', async (_event, url) => {
  if (typeof url !== 'string' || !isAllowedGitHubUrl(url)) return false;
  await shell.openExternal(url);
  return true;
});

ipcMain.handle('app:downloadAndInstallUpdate', async (_event, payload) => {
  try {
    if (process.platform !== 'win32') {
      return { ok: false, error: 'Instalação automática disponível na versão Windows (.exe).' };
    }
    const downloadUrl = payload && typeof payload.downloadUrl === 'string' ? payload.downloadUrl : '';
    if (!isAllowedGitHubUrl(downloadUrl)) {
      return { ok: false, error: 'Link de atualização inválido ou fora do GitHub.' };
    }

    const baseDir = path.resolve(app.getPath('temp'), 'minha-tv-updates');
    fs.mkdirSync(baseDir, { recursive: true });
    const targetPath = path.resolve(baseDir, 'MinhaTV-update.exe');
    if (!targetPath.startsWith(baseDir + path.sep)) {
      return { ok: false, error: 'Caminho de atualização inválido.' };
    }

    await downloadFileWithRedirects(downloadUrl, targetPath, (progress) => {
      if (mainWindowRef && !mainWindowRef.isDestroyed()) {
        mainWindowRef.webContents.send('updater:progress', progress);
      }
    });

    const mode = launchWindowsOverwriteInstall(targetPath);
    return { ok: true, mode };
  } catch (err) {
    return { ok: false, error: err && err.message ? err.message : 'Erro ao baixar/instalar atualização.' };
  }
});

app.whenReady().then(() => {
  createWindow();
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});
