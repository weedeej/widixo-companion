import { execFileSync, spawnSync } from 'node:child_process'
import { copyFile, mkdir, readFile, writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'
import pkg from '../package.json' with { type: 'json' }

const windows = process.platform === 'win32'
const wrapper = windows ? '.\\gradlew.bat' : './gradlew'

function signingEnvironment() {
  if (
    !windows ||
    process.env.WIDIXO_ANDROID_KEYSTORE !== undefined ||
    process.env.WIDIXO_ANDROID_KEY_ALIAS !== undefined ||
    process.env.WIDIXO_ANDROID_STORE_PASSWORD !== undefined ||
    process.env.WIDIXO_ANDROID_KEY_PASSWORD !== undefined
  )
    return process.env

  // Only the default release key uses this Windows user's DPAPI credential.
  // Keep the password in a pipe and the Gradle child environment.
  const powershell = resolve(process.env.SystemRoot, 'System32/WindowsPowerShell/v1.0/powershell.exe')
  const credential = spawnSync(
    powershell,
    [
      '-NoProfile',
      '-NonInteractive',
      '-Command',
      `$ErrorActionPreference = 'Stop'
       $env:PSModulePath = "$PSHOME\\Modules"
       $file = Join-Path $HOME '.cutline/signing/companion.dpapi'
       $secret = ConvertTo-SecureString (Get-Content -Raw -LiteralPath $file).Trim()
       [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
       [Console]::Write([Net.NetworkCredential]::new('', $secret).Password)`,
    ],
    { encoding: 'utf8', windowsHide: true, stdio: ['ignore', 'pipe', 'ignore'] },
  )
  if (credential.status !== 0 || !credential.stdout)
    throw new Error('Restore the Companion signing credential or set WIDIXO_ANDROID_STORE_PASSWORD.')
  return { ...process.env, WIDIXO_ANDROID_STORE_PASSWORD: credential.stdout }
}

execFileSync(wrapper, [':app:assembleSideload'], {
  cwd: resolve('android'),
  env: signingEnvironment(),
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
