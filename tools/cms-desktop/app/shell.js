'use strict'
const el=id=>document.getElementById(id)
const button=id=>document.querySelector('[data-id="'+id+'"]')
const mode=id=>{
  for(const name of ['form','loading','error'])el(name).hidden=name!==id
  el('title').hidden=id==='console'
  el('tabs').hidden=id!=='console'
  document.querySelector('main').hidden=id==='console'
}
document.querySelectorAll('[data-id]').forEach(b=>b.addEventListener('click',()=>window.desktop.action(b.dataset.id)))
el('form').addEventListener('submit',e=>{
  e.preventDefault()
  const pass=el('password').value
  if(!pass.trim()||pass!==el('confirm').value){el('message').textContent='请确认两次输入的密码一致且不全为空格';return}
  mode('loading')
  el('form').reset()
  window.desktop.action('initialize',pass)
})
window.desktop.listen(m=>{
  if(m.setup){mode('form');el('password').focus()}
  else if(m.error){el('reason').textContent=m.error;mode('error')}
  else if(m.page!==undefined){
    mode('console')
    const home=['ai','welcome','login',''].includes(m.page)
    button('ai').classList.toggle('active',home)
    button('workspace').classList.toggle('active',!home)
    button('back').disabled=!m.back
    button('forward').disabled=!m.forward
  }else if(m.label){
    mode('loading')
    el('status').textContent=m.label
    document.querySelector('progress').value=m.percent
    el('note').hidden=m.label.includes('关闭')
    if(m.label.includes('关闭'))el('status').textContent='正在安全关闭本机服务…'
  }
})
window.desktop.action('boot')
