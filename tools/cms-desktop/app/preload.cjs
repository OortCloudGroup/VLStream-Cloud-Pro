'use strict'
const {contextBridge,ipcRenderer}=require('electron')
contextBridge.exposeInMainWorld('desktop',{
  action:(name,value)=>ipcRenderer.send('action',name,value),
  listen:callback=>ipcRenderer.on('state',(_event,m)=>callback(m))
})
