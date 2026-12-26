const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('tempo', {
  minimize: () => ipcRenderer.send('win:minimize'),
  maximize: () => ipcRenderer.send('win:maximize'),
  close: () => ipcRenderer.send('win:close'),
  toggleFullscreen: () => ipcRenderer.send('win:fullscreen'),
  isMaximized: () => ipcRenderer.invoke('win:isMaximized'),
  isFullscreen: () => ipcRenderer.invoke('win:isFullscreen'),
  onMaximized: (cb) => ipcRenderer.on('win:maximized', (_, v) => cb(v)),
  pickImage: () => ipcRenderer.invoke('app:pickImage'),
  mediaKey: (key) => ipcRenderer.send('media:key', key)
});
