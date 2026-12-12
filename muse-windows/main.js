// Muse Windows 客户端：Electron 壳加载 https://muse.ai
// 功能：托盘、开机自启（托盘菜单可开关）、单实例、窗口位置/大小记忆。
// 登录走网页正常流程，壳不存密码、不加任何采集。
const { app, BrowserWindow, Tray, Menu, shell, nativeImage } = require('electron');
const path = require('path');
const fs = require('fs');

const HOME_URL = 'https://muse.ai';
const stateFile = () => path.join(app.getPath('userData'), 'window-state.json');

let mainWindow = null;
let tray = null;
let quitting = false;

function loadWindowState() {
  try {
    const s = JSON.parse(fs.readFileSync(stateFile(), 'utf8'));
    if (s && s.bounds && s.bounds.width >= 400 && s.bounds.height >= 300) return s;
  } catch (_) { /* first run */ }
  return { bounds: { width: 1280, height: 800 }, maximized: false };
}

function saveWindowState() {
  if (!mainWindow || mainWindow.isDestroyed()) return;
  try {
    const state = { bounds: mainWindow.getNormalBounds(), maximized: mainWindow.isMaximized() };
    fs.mkdirSync(path.dirname(stateFile()), { recursive: true });
    fs.writeFileSync(stateFile(), JSON.stringify(state));
  } catch (_) { /* ignore */ }
}

function trayIcon() {
  // 16x16 indigo dot fallback if no icon file is bundled.
  const iconPath = path.join(__dirname, 'build', 'icon.png');
  if (fs.existsSync(iconPath)) {
    const img = nativeImage.createFromPath(iconPath);
    if (!img.isEmpty()) return img.resize({ width: 16, height: 16 });
  }
  return nativeImage.createEmpty();
}

function refreshTrayMenu() {
  if (!tray) return;
  const autoStart = app.getLoginItemSettings().openAtLogin;
  tray.setContextMenu(Menu.buildFromTemplate([
    { label: '打开 Muse', click: () => showWindow() },
    { label: '重新加载', click: () => { if (mainWindow) mainWindow.webContents.reload(); } },
    { type: 'separator' },
    {
      label: '开机自启',
      type: 'checkbox',
      checked: autoStart,
      click: (item) => {
        app.setLoginItemSettings({ openAtLogin: item.checked, path: process.execPath });
        refreshTrayMenu();
      },
    },
    { type: 'separator' },
    { label: '退出', click: () => { quitting = true; app.quit(); } },
  ]));
}

function showWindow() {
  if (!mainWindow || mainWindow.isDestroyed()) {
    createWindow();
    return;
  }
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.show();
  mainWindow.focus();
}

function createWindow() {
  const state = loadWindowState();
  mainWindow = new BrowserWindow({
    ...state.bounds,
    minWidth: 480,
    minHeight: 360,
    title: 'Muse',
    autoHideMenuBar: true,
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  });
  if (state.maximized) mainWindow.maximize();

  mainWindow.loadURL(HOME_URL);

  // Links to other sites open in the system browser; muse.ai stays in-app.
  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    try {
      const host = new URL(url).hostname;
      if (host === 'muse.ai' || host.endsWith('.muse.ai')) return { action: 'allow' };
    } catch (_) { /* fall through */ }
    shell.openExternal(url);
    return { action: 'deny' };
  });
  mainWindow.webContents.on('will-navigate', (event, url) => {
    try {
      const host = new URL(url).hostname;
      const allowed = host === 'muse.ai' || host.endsWith('.muse.ai')
        || host.endsWith('.meta.com') || host.endsWith('.facebook.com')
        || host.endsWith('.instagram.com') || host === 'accounts.google.com';
      if (!allowed) {
        event.preventDefault();
        shell.openExternal(url);
      }
    } catch (_) { /* ignore */ }
  });

  let saveTimer = null;
  const queueSave = () => {
    clearTimeout(saveTimer);
    saveTimer = setTimeout(saveWindowState, 500);
  };
  mainWindow.on('resize', queueSave);
  mainWindow.on('move', queueSave);
  mainWindow.on('maximize', queueSave);
  mainWindow.on('unmaximize', queueSave);

  // Close button hides to tray; real quit is via tray menu.
  mainWindow.on('close', (event) => {
    saveWindowState();
    if (!quitting) {
      event.preventDefault();
      mainWindow.hide();
    }
  });
  mainWindow.on('closed', () => { mainWindow = null; });
}

// Single instance: a second launch focuses the existing window.
if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', () => showWindow());

  app.whenReady().then(() => {
    createWindow();
    tray = new Tray(trayIcon());
    tray.setToolTip('Muse');
    tray.on('click', () => showWindow());
    tray.on('double-click', () => showWindow());
    refreshTrayMenu();
  });

  app.on('activate', () => showWindow());
  app.on('before-quit', () => { quitting = true; saveWindowState(); });
  // Stay in tray when the window is hidden; quit only from the tray menu.
  app.on('window-all-closed', () => { /* keep running in tray */ });
}
