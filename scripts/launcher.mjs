// Run with Node, Inkscape and ImageMagick 7 from the repository root.
// The master is a 108dp adaptive layer. The usual 72dp crop spans 1248 units.
import { readFileSync, writeFileSync, mkdtempSync, rmSync } from 'node:fs'
import { execFileSync } from 'node:child_process'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const res = 'app/src/main/res'
const svg = readFileSync('branding/finora.svg', 'utf8')
const [, x, y] = svg.match(/transform="translate\((\d+) (\d+)\)"/)
const paths = [...svg.matchAll(/<path id="(\w+)" d="([^"]+)"\/>/g)]
if (paths.length !== 4) throw Error('Check the wallet paths before exporting')
const layers = paths.map(([, id, d]) => `        <path android:name="${id}" android:fillColor="#FFFFFF"
            android:fillType="evenOdd" android:pathData="${d.replace(/\s+/g, ' ')}" />`).join('\n')
const vector = (dp, inset) => `<?xml version="1.0" encoding="utf-8"?>
<!-- Generated from branding/finora.svg by scripts/launcher.mjs. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="${dp}dp" android:height="${dp}dp"
    android:viewportWidth="${1872 - inset * 2}" android:viewportHeight="${1872 - inset * 2}">
    <group android:translateX="${x - inset}" android:translateY="${y - inset}">
${layers}
    </group>
</vector>
`
writeFileSync(res + '/drawable/ic_launcher_foreground.xml', vector(108, 0))
writeFileSync(res + '/drawable/ic_finora_mark.xml', vector(72, 312))

const temp = mkdtempSync(join(tmpdir(), 'finora-'))
function render(name, box, size, mask = '') {
    const source = join(temp, name + '.svg')
    const png = join(temp, name + '.png')
    const image = svg.replace('viewBox="0 0 1872 1872"', 'viewBox="' + box + '"')
        .replace('width="1872" height="1872"', 'width="' + size + '" height="' + size + '"')
        .replace('<rect id="background"', mask ? '<defs><clipPath id="mask">' + mask + '</clipPath></defs><g clip-path="url(#mask)"><rect id="background"' : '<rect id="background"')
        .replace('</svg>', mask ? '</g></svg>' : '</svg>')
    writeFileSync(source, image)
    execFileSync('inkscape', [source, '-o', png, '-w', String(size * 4)])
    return png
}
try {
    // Remove only the background. Keep the cutouts and the centered 72 dp crop.
    const mark = svg.replace(/  <rect id="background"[^>]+\/>\n/, '')
        .replace('viewBox="0 0 1872 1872"', 'viewBox="312 312 1248 1248"')
        .replace('width="1872" height="1872"', 'width="512" height="512"')
    if (mark.includes('<rect')) throw Error('Unexpected background in transparent mark')
    for (const [tone, ink] of [['white', '#ffffff'], ['black', '#000000']]) {
        const base = 'branding/finora-' + tone
        writeFileSync(base + '.svg', mark.replace('fill="#ffffff"', 'fill="' + ink + '"'))
        execFileSync('inkscape', [base + '.svg', '-o', base + '-512.png', '-w', '512', '--export-background-opacity=0'])
        execFileSync('magick', ['mogrify', '-strip', base + '-512.png'])
    }
    const store = render('store', '168 168 1536 1536', 512)
    execFileSync('magick', [store, '-resize', '512x512', '-strip', 'PNG32:branding/finora-play-512.png'])
    for (const [suffix, mask] of [
        ['', '<rect x="312" y="312" width="1248" height="1248" rx="270"/>'],
        ['_round', '<circle cx="936" cy="936" r="624"/>']
    ]) {
        const image = render('launcher' + suffix, '312 312 1248 1248', 192, mask)
        for (const [density, size] of Object.entries({mdpi:48, hdpi:72, xhdpi:96, xxhdpi:144, xxxhdpi:192})) {
            execFileSync('magick', [image, '-resize', size + 'x' + size, '-strip', '-define', 'webp:lossless=true',
                res + '/mipmap-' + density + '/ic_launcher' + suffix + '.webp'])
        }
    }
} finally {
    rmSync(temp, { recursive: true, force: true })
}

// Illustrative launcher masks. Android chooses the actual shape and themed palette.
const variants = [
    ['Circle', '#000000', '#FFFFFF', '<circle cx="624" cy="624" r="624"/>'],
    ['Rounded square', '#000000', '#FFFFFF', '<rect width="1248" height="1248" rx="270"/>'],
    ['Squircle', '#000000', '#FFFFFF', '<path d="M624 0 C1140 0 1248 108 1248 624 S1140 1248 624 1248 S0 1140 0 624 S108 0 624 0Z"/>'],
    ['Light theme', '#B2F0D7', '#00382C', '<circle cx="624" cy="624" r="624"/>'],
    ['Dark theme', '#104D43', '#B2F0D7', '<circle cx="624" cy="624" r="624"/>']
]
const marks = variants.map(([label, bg, fg, shape], i) => `  <g transform="translate(${36 + 176*i} 36)">
    <g transform="scale(0.096153846)">
      <g fill="${bg}">${shape}</g>
      <use xlink:href="#mark" fill="${fg}"/>
    </g>
    <text x="60" y="157" fill="${i < 3 ? '#18211F' : '#F1F7F4'}">${label}</text>
  </g>`).join('\n')
writeFileSync('branding/launcher-preview.svg', `<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="896" height="228" viewBox="0 0 896 228">
  <title>Finora launcher mask and themed color simulations</title>
  <defs>
    <g id="mark" transform="translate(${x-312} ${y-312})" fill-rule="evenodd">
${paths.map(([, , d]) => '      <path d="' + d + '"/>').join('\n')}
    </g>
  </defs>
  <rect width="896" height="228" fill="#F0F3F1"/>
  <rect x="536" width="360" height="228" fill="#171C1B"/>
  <g font-family="sans-serif" font-size="15" text-anchor="middle">
${marks}
  </g>
</svg>
`)

