import { execFileSync } from 'node:child_process'
import { copyFile, mkdir, readFile } from 'node:fs/promises'
import { resolve } from 'node:path'

const windows = process.platform === 'win32'
const wrapper = windows ? '.\\gradlew.bat' : './gradlew'
execFileSync(wrapper, [':app:assembleSideload'], {
  cwd: resolve('android'),
  shell: windows,
  stdio: 'inherit',
  windowsHide: true,
})
await mkdir('release', { recursive: true })
const { version } = JSON.parse(await readFile('package.json', 'utf8'))
const apk = 'release/Widixo-Companion-' + version + '.apk'
await copyFile('android/app/build/outputs/apk/sideload/app-sideload.apk', apk)
await copyFile(apk, 'release/Widixo-Companion.apk')
console.log('Built ' + apk)
