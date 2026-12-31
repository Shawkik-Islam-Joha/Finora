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
writeFileSync(res + '/drawable/ic_launcher_foreground.xml', `<?xml version="1.0" encoding="utf-8"?>
<!-- Generated from branding/finora.svg by scripts/launcher.mjs. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="1872" android:viewportHeight="1872">
    <group android:translateX="${x}" android:translateY="${y}">
${layers}
    </group>
</vector>
`)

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
