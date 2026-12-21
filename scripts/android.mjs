import { execFileSync } from 'node:child_process'
import { copyFile, mkdir, readFile, writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'
import pkg from '../package.json' with { type: 'json' }

const windows = process.platform === 'win32'
const wrapper = windows ? '.\\gradlew.bat' : './gradlew'
execFileSync(wrapper, [':app:assembleSideload'], {
  cwd: resolve('android'),
  shell: windows,
  stdio: 'inherit',
  windowsHide: true,
})
const { version, cutline } = pkg
const output = 'android/app/build/outputs/apk/sideload/'
const { applicationId, elements } = JSON.parse(await readFile(output + 'output-metadata.json', 'utf8'))
const info = elements.find((item) => item.outputFile === 'app-sideload.apk')
if (
  applicationId !== 'com.cutline.companion' ||
  info?.versionName !== version ||
  info.versionCode !== cutline.androidVersionCode
)
  throw new Error('The Android package does not match this Companion release.')

await mkdir('release', { recursive: true })
const apk = 'release/Widixo-Companion-' + version + '.apk'
await copyFile(output + 'app-sideload.apk', apk)
await copyFile(apk, 'release/Widixo-Companion.apk')
await writeFile(
  'dist/android.json',
  JSON.stringify({ version, versionCode: info.versionCode, bridge: cutline.bridge, applicationId }),
)
console.log('Built ' + apk)
