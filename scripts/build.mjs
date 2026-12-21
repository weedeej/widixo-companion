import { rm } from 'node:fs/promises'
import { buildUI } from './ui.mjs'
import { buildWeb } from './web.mjs'
import { prepareReleaseKey } from './release-key.mjs'

// Only a completed Android build can pair this UI with an APK for a host kit.
await rm('dist/android.json', { force: true })
await prepareReleaseKey()
await buildUI('../../dist/ui')
await buildWeb()
