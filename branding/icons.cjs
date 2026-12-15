// npm install --prefix out/icon-tools @resvg/resvg-js@2.6.2
const { Resvg } = require('../out/icon-tools/node_modules/@resvg/resvg-js');
const fs = require('node:fs');
const root = 'src/com/eteks/sweethome3d/swing/resources/actions/';
for (const file of fs.readdirSync(root).filter(f => f.endsWith('.svg'))) {
  const svg = fs.readFileSync(root + file);
  const size = file.endsWith('-small.svg') ? 12 : 18;
  for (const scale of [1, 2]) {
    const png = new Resvg(svg, {fitTo: {mode:'width', value:size * scale}}).render().asPng();
    fs.writeFileSync(root + file.slice(0,-4) + (scale === 1 ? '' : '@2x') + '.png', png);
  }
}
