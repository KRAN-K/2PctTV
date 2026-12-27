'use strict';
const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('desktop', {
  fetchText: (url) => ipcRenderer.invoke('fetch-text', url),
  setPlaybackHeaders: (headers) => ipcRenderer.invoke('playback-headers', headers),
  openLink: (url) => ipcRenderer.invoke('open-link', url),
  hasVlc: () => ipcRenderer.invoke('has-vlc'),
  openInVlc: (url, headers) => ipcRenderer.invoke('open-in-vlc', url, headers),
  pickVideo: () => ipcRenderer.invoke('pick-video'),
  accountStatus: () => ipcRenderer.invoke('account-status'),
  startSignIn: (service) => ipcRenderer.invoke('account-start', service),
  waitForSignIn: () => ipcRenderer.invoke('account-wait'),
  cancelSignIn: () => ipcRenderer.invoke('account-cancel'),
  signOut: (service) => ipcRenderer.invoke('account-sign-out', service),
  setUpSignIn: (service, first, second) => ipcRenderer.invoke('account-setup', service, first, second),
  sync: (library) => ipcRenderer.invoke('account-sync', library),
  scrobble: (action, video, percent) => ipcRenderer.invoke('scrobble', action, video, percent)
});
