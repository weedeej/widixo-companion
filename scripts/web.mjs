import { Resvg } from '@resvg/resvg-js'
import { mkdir, readFile, rm, writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'

// Web-only resources stay outside the signed Android web bundle. The hashed
// editor scripts, fonts and styles in dist/ui serve both Companion clients.
export async function buildWeb() {
  const root = fileURLToPath(new URL('../dist/web/', import.meta.url))
  await rm(root, { recursive: true, force: true })
  await mkdir(root, { recursive: true })
  const html = await readFile('dist/ui/index.html', 'utf8')
  const icon = await readFile('node_modules/@widixo/core/assets/icon.svg', 'utf8')
  // Extend the tile to the edges for OS-applied masks. A 44-unit viewBox
  // places the entire ribbon and playhead inside the PWA safe circle.
  const touch = icon.replace(' rx="7"', '')
  const maskable = touch
    .replace('viewBox="0 0 32 32"', 'viewBox="-6 -6 44 44"')
    .replace('<rect width="32" height="32"', '<rect x="-6" y="-6" width="44" height="44"')
  const icons = []
  for (const [size, mask] of [
    [180, false],
    [192, false],
    [512, false],
    [512, true],
  ]) {
    const name = mask ? 'maskable-512.png' : 'icon-' + size + '.png'
    const svg = mask ? maskable : size === 180 ? touch : icon
    const png = new Resvg(svg, { fitTo: { mode: 'width', value: size } }).render().asPng()
    await writeFile(root + name, png)
    if (size !== 180)
      icons.push({
        src: '/' + name,
        sizes: size + 'x' + size,
        type: 'image/png',
        purpose: mask ? 'maskable' : 'any',
      })
  }
  const manifest = {
    id: '/',
    name: 'Widixo Companion',
    short_name: 'Widixo',
    description: 'Edit, preview and export a project on your Widixo desktop.',
    scope: '/',
    start_url: '/',
    display: 'standalone',
    theme_color: '#121317',
    background_color: '#121317',
    icons,
  }
  await writeFile(root + 'manifest.webmanifest', JSON.stringify(manifest))
  await writeFile(
    root + 'index.html',
    html.replace(
      '<head>',
      `<head>
    <meta name="cutline-platform" content="web">
    <meta name="theme-color" content="#121317">
    <meta name="apple-mobile-web-app-capable" content="yes">
    <meta name="apple-mobile-web-app-title" content="Widixo">
    <link rel="stylesheet" href="/touch.css">
    <script defer src="/touch.js"></script>
    <link rel="manifest" href="/manifest.webmanifest">
    <link rel="apple-touch-icon" href="/icon-180.png">`,
    ),
  )
  // Keep both offline logos available without adding another host route.
  const light = await readFile('node_modules/@widixo/core/assets/icon-light.svg')
  const offline = await readFile(new URL('../src/web/offline.html', import.meta.url), 'utf8')
  await writeFile(
    root + 'offline.html',
    offline.replace('icon-light.svg', 'data:image/svg+xml;base64,' + light.toString('base64')),
  )
  for (const file of ['sw.js', 'touch.css', 'touch.js']) {
    await writeFile(root + file, await readFile(new URL('../src/web/' + file, import.meta.url)))
  }
}
