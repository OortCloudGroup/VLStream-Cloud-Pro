import { each } from '../primitives/core.js'
import { circle, disc, panel, round, sides, teal } from './tools.js'
import { pot } from './nature.js'
import { person } from './people.js'

export function court(k) {
  const hoop = k.part('training basket', 1.68, 0, -4.25)
  round(hoop, 0, 0.23, 0, 1.36, 0.46, 1.63, 0.092, '#246481')
  hoop.box(0, 1.51, -0.2, 0.209, 2.83, 0.23, 'steel')
  hoop.box(0, 1.1, -0.19, 0.47, 1.41, 0.45, '#286987')
  for (const s of sides) {
    hoop.rod([0, 2.37, -0.2],[s*0.54, 3.08, 1.19], 0.055, 'steel')
    hoop.box(s*0.899, 3.34, 1.21, 0.05, 1.1, 0.069, 'ivory')
    hoop.box(0, 3.34+s*0.548, 1.21, 1.83, 0.05, 0.069, 'ivory')
    hoop.box(s*0.304, 3.25, 1.253, 0.041, 0.42, 0.032, 'marking')
    hoop.box(0, 3.25+s*0.2, 1.253, 0.61, 0.041, 0.032, 'marking')
  }
  hoop.box(0, 3.34, 1.2, 1.79, 1.06, 0.048, 'glassRoof')
  hoop.box(0, 3.04, 1.34, 0.156, 0.069, 0.19, 'rust')
  hoop.ring(0, 3.05, 1.641, 0.225, 0.225, 0.016, 'rust')
  circle(12,(c,s) => hoop.rod([c*0.225,3.04,1.641+s*0.225],[c*0.151,2.638,1.641+s*0.151],0.005,'ivory'))
  each(5, (i) => hoop.ring(0,3.01-0.086*i,1.641,0.22-0.015*i,0.22-0.015*i,0.005,'ivory'))
  for (const s of sides) hoop.box(2.42*s, 0.004, 3.2, 0.067, 0.006, 5.9, 'marking')
  for (const z of [0.28,6.14]) hoop.box(0, 0.004, z, 4.91, 0.006, 0.067, 'marking')
  hoop.ring(0, 0.009, 6.18, 1.8, 1.8, 0.035, 'marking').scale.y = 0.08
  for (const x of [6.48, -5.52]) {
    each(4, (r) => {
      const z = -2.71 - r*0.672
      k.box(x, 0.18 + 0.172*r, z, 5.62, 0.36 + 0.344*r, 0.672, 'plinth')
      each(9, (i,t) => {
        const y = 0.368 + r * 0.344
        k.box(x+t*5.46, y, z, 0.529, 0.118, 0.464, i%4 ? 'cobalt':'orange')
        k.box(x+t*5.46, y+0.21, z-0.184, 0.529, 0.432, 0.08, i%4 ? 'cobalt':'orange')
      })
    })
  }
}

// A finished return wall prevents looking directly out into the sky next to
// the doors at oblique angles. Leave clearances at the front of the section.
export function roomReturns(k, room, height) {
  const sterile = room === 'clean' || room === 'care'
  const utility = ['warehouse', 'factory', 'farm', 'underground', 'rack'].includes(room)
  const wall = sterile ? '#bbd1cd' : utility ? 'corrugated' : room === 'kitchen' ? 'tile'
    : room === 'screens' || room === 'theatre' ? '#354653' : 'ivory'
  const radius = utility ? 12.1 : 9.1
  for (const s of sides) {
    const wing = k.part('return wall', s*radius, 0, 0)
    wing.parent.rotation.y = -s * Math.PI / 2
    wing.box(0,height/2,0,2*radius,height,0.143,wall)
    wing.box(0,0.096,0.101,2*radius,0.192,0.068,'steel')
    wing.box(0,1.041,0.09,2*radius,0.094,0.047,sterile?teal:'wood')
    each(6, (i,f) => {
      wing.box(f*radius*2,height/2,0.108,0.109,height,0.077,utility?'metal':'trim')
      wing.box(f*radius*2,height-0.42,0.159,radius*0.211,0.06,0.093,'lamp')
      if (!sterile && !utility && room !== 'theatre') {
        wing.box(f*radius*2,1.735,0.131,1.28,0.94,0.1,'wood')
        wing.box(f*radius*2,1.735,0.194,1.18,0.84,0.05,i%2?'plinth':'carpet')
      }
    })
  }
  k.box(0,height/2,radius,2*radius,height,0.14,wall)
  k.box(0,0.097,radius-0.1,2*radius,0.194,0.08,'dark')
  each(8, (i,f) => k.box(f*radius*1.98,height*0.56,radius-0.14,radius*0.201,height*0.56,0.11,
    sterile ? 'trim' : utility ? 'rackGrille' : 'glassRoof'))
}

export function sterileFittings(k, place) {
  for (const x of [-6.8,-2.09,2.36,6.95]) {
    k.box(x,1.211,-3.685,1.29,2.422,0.668,'metal')
    for (const s of sides) {
      const door = x + s*0.314
      k.box(door,1.81,-3.323,0.606,1.08,0.076,'dark')
      k.box(door,1.81,-3.278,0.563,1.03,0.044,'glassRoof')
      each(3, (i,f) => {
        k.box(door,0.609+f*1.14,-3.317,0.598,0.359,0.094,'chalk')
        k.box(door,0.713+f*1.14,-3.249,0.263,0.027,0.067,'steel')
        k.box(door,1.81+f*0.93,-3.241,0.503,0.028,0.064,'metal')
        each(3, (j,u) => {
          disc(k,door+0.409*u,1.671+f*0.93,-3.227,0.048,0.171,i===j?'ivory':'plinth','y')
          disc(k,door+0.409*u,1.767+f*0.93,-3.227,0.04,0.027,i===j?teal:'ivory','y')
        })
      })
    }
    k.box(x,2.409,-3.292,1.23,0.057,0.095,'lamp')
  }
  for (const x of [-3.977,4.033]) {
    panel(k,x,1.72,-4.102,0.861,0.482,'metal')
    k.box(x,1.064,-3.933,0.86,0.069,0.34,'metal')
    k.box(x,1.126,-3.924,0.55,0.045,0.192,'plinth')
  }
  if (place === 'theatre' || place === 'imaging') {
    k.box(0, 0.003, -1.66, 17.71, 0.006, 0.057, teal)
    person(k, 'clinical', { x: -2.715, z: -2.226, yaw: 2.639, scale: 0.974, lean: 0.16, phase: 1.741,
      hand: [-2.479, 1.327, -2.663], support: [-2.537, 1.167, -2.577] })
    k.box(-2.522,1.237,-2.681,0.266,0.34,0.036,'steel').rotation.x = -0.45
  }
}

export function museumInterior(k) {
  k.box(0, 2.2, -4.9, 20, 4.4, 0.15, '#35474b')
  k.box(0, 1.66, -4.788, 20, 0.04, 0.101, 'timber')
  each(7, (i,f) => {
    const x = f * 11.24
    k.box(x,0.402,-3.69,1.18,0.805,1.02,'timber')
    k.box(x,0.823,-3.69,1.23,0.064,1.08,'ivory')
    k.box(x,1.438,-3.69,1.16,1.18,1.01,'guardGlass')
    k.box(x,2.071,-3.69,1.17,0.103,1.052,'metal')
    k.box(x,2.011,-3.69,1.09,0.025,0.89,'lamp')
    for (const s of sides) k.box(x+s*0.574,1.44,-3.201,0.017,1.16,0.024,'metal')
    disc(k,x,0.878,-3.69,0.34,0.044,'dark','y')
    const mat = ['#8d7558','#b7c7b3','#8b543e'][i % 3]
    k.oval(x,1.16,-3.684,0.227,0.266,0.227,mat)
    k.cyl(x,1.462,-3.684,0.102,0.165,0.21,mat)
    k.ring(x,1.573,-3.684,0.11,0.11,0.022,'wood')
    for (let r=0;r<5;r++) k.ring(x,1.139+0.023*r,-3.684,0.227,0.227,0.004,'olive')
    k.box(x,0.808,-3.109,0.262,0.142,0.043,'ivory').rotation.x = -0.56
  })
  for (const s of sides) pot(k,s*2.452,0,-2.396,0.78)
}
