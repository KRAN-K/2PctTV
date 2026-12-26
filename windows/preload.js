'use strict';
const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('desktop', {
  fetchText: (url) => ipcRenderer.invoke('fetch-text', url),
  setPlaybackHeaders: (headers) => ipcRenderer.invoke('playback-headers', headers),
  openLink: (url) => ipcRenderer.invoke('open-link', url),
  hasVlc: () => ipcRenderer.invoke('has-vlc'),
  openInVlc: (url, headers) => ipcRenderer.invoke('open-in-vlc', url, headers),
  pickVideo: () => ipcRenderer.invoke('pick-video')
});
