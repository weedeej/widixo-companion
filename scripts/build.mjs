import { buildUI } from './ui.mjs'
import { buildWeb } from './web.mjs'
import { prepareReleaseKey } from './release-key.mjs'
await prepareReleaseKey()
await buildUI('../../dist/ui')
await buildWeb()
