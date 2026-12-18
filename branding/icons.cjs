// npm install --prefix out/icon-tools @resvg/resvg-js@2.6.2
// Each atlas uses a 20-unit grid. Compact indicators use the top left of their cell.
const { Resvg } = require('../out/icon-tools/node_modules/@resvg/resvg-js');
const fs = require('node:fs');
const root = 'src/com/eteks/sweethome3d/swing/resources/';
const glyphs = [];
for (const file of fs.readdirSync(root + 'actions').filter(f => f.endsWith('.svg')).sort()) {
  const svg = fs.readFileSync(root + 'actions/' + file, 'utf8');
  glyphs.push([file.replace('.svg','.png'),file.endsWith('-small.svg') ? 12 : 20,
    svg.slice(svg.indexOf('<svg')).replace('<svg','<g').replace('</svg>','</g>')]);
}
const symbols = {
  'ascending': [12, 'M5 15l7-7 7 7'],
  'descending': [12, 'M5 9l7 7 7-7'],
  'sameElevation': [12, 'M3 8h18M3 16h18'],
  'furnitureInformation': [16, 'M12 2a10 10 0 1 0 .01 0M12 11v6M12 7v.1'],
  'tab-add-level': [16, 'M12 4v16M4 12h16'],
  'day': [16, 'M12 7a5 5 0 1 0 .01 0M12 1v2M12 21v2M1 12h2M21 12h2M4 4l1.5 1.5M18.5 18.5L20 20M4 20l1.5-1.5M18.5 5.5L20 4'],
  'night': [16, 'M21 14A9.5 9.5 0 0 1 10 3a9.3 9.3 0 1 0 11 11Z'],
  'more': [20,'M4 12h.1M12 12h.1M20 12h.1'],
  'project': [20,'M3 10l9-7 9 7v11H3ZM9 21v-8h6v8']
};
for (const [name,[size,path]] of Object.entries(symbols)) {
  glyphs.push([name+'.png',size,'<path fill="none" stroke="#234458" stroke-width="'+
    (name==='more'?3.6:2.1)+'" stroke-linecap="round" stroke-linejoin="round" d="'+path+'"/>']);
}
const out = root+'hd/';
fs.mkdirSync(out,{recursive:true});
fs.writeFileSync(out+'icons.properties',glyphs.map(([name,size],i)=>name+'='+i+','+size).join('\n')+'\n');
for (const scale of [100,125,150,175,200,250,300]) {
  const cell = 20*scale/100, width = 12*cell, height = Math.ceil(glyphs.length/12)*cell;
  const body = glyphs.map(([,size,svg],i)=>
    '<g transform="translate('+(i%12*cell)+' '+(Math.floor(i/12)*cell)+') scale('+(size*scale/2400)+')">'+svg+'</g>').join('');
  const sheet = '<svg xmlns="http://www.w3.org/2000/svg" width="'+width+'" height="'+height+'">'+body+'</svg>';
  fs.writeFileSync(out+scale+'.png',new Resvg(sheet).render().asPng());
}
