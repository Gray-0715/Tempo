const { app, BrowserWindow, ipcMain, dialog, screen } = require('electron');
const path = require('path');
const { execFile } = require('child_process');

let win = null;

function createWindow() {
  const { width, height } = screen.getPrimaryDisplay().workAreaSize;

  win = new BrowserWindow({
    width,
    height,
    minWidth: 1024,
    minHeight: 640,
    frame: false,
    backgroundColor: '#07080A',
    show: false,
    autoHideMenuBar: true,
    title: 'Tempo',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      spellcheck: false
    }
  });

  win.loadFile(path.join(__dirname, 'src', 'index.html'));

  win.on('ready-to-show', () => {
    win.maximize();
    win.show();
  });

  win.on('maximize', () => win.webContents.send('win:maximized', true));
  win.on('unmaximize', () => win.webContents.send('win:maximized', false));
  win.on('closed', () => { win = null; });
}

/* ------------------------------------------------------------------ IPC */

ipcMain.on('win:minimize', () => win?.minimize());
ipcMain.on('win:maximize', () => {
  if (!win) return;
  win.isMaximized() ? win.unmaximize() : win.maximize();
});
ipcMain.on('win:close', () => win?.close());
ipcMain.on('win:fullscreen', () => {
  if (!win) return;
  win.setFullScreen(!win.isFullScreen());
});
ipcMain.handle('win:isMaximized', () => win?.isMaximized() ?? false);
ipcMain.handle('win:isFullscreen', () => win?.isFullScreen() ?? false);

/* -------------------------------------------------------- app extras */

// Schedule image picker: returns a file:// URL the renderer can put in <img>.
ipcMain.handle('app:pickImage', async () => {
  const res = await dialog.showOpenDialog(win, {
    title: 'Choose schedule image',
    filters: [{ name: 'Images', extensions: ['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp'] }],
    properties: ['openFile']
  });
  if (res.canceled || !res.filePaths.length) return null;
  return 'file:///' + res.filePaths[0].replace(/\\/g, '/');
});

// Media keys (Spotify strip parity with the phone app): sends the hardware
// media-key virtual codes so whatever player is active responds.
ipcMain.on('media:key', (_e, key) => {
  const vk = { prev: 0xB1, playPause: 0xB3, next: 0xB0 }[key];
  if (vk === undefined) return;
  const ps = `Add-Type -TypeDefinition 'using System;using System.Runtime.InteropServices;public class M{[DllImport("user32.dll")]public static extern void keybd_event(byte bVk,byte bScan,uint dwFlags,UIntPtr dwExtraInfo);}'; [M]::keybd_event(${vk},0,0,[UIntPtr]::Zero); [M]::keybd_event(${vk},0,2,[UIntPtr]::Zero)`;
  execFile('powershell.exe', ['-NoProfile', '-Command', ps], () => {});
});

/* --------------------------------------------------------------- launch */

const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (win) {
      if (win.isMinimized()) win.restore();
      win.focus();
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
}
