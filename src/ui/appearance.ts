import { initializeTheme, subscribeTheme } from '@widixo/core/ui/theme'
import icon from '@widixo/core/assets/icon.svg?inline'
import lightIcon from '@widixo/core/assets/icon-light.svg?inline'

// Pairing unmounts when the editor takes over. Keep the browser chrome and
// native system bars in sync for the lifetime of the document.
function syncAppearance() {
  const light = document.documentElement.dataset.theme === 'light'
  const favicon = document.querySelector<HTMLLinkElement>('link[rel="icon"]')
  if (favicon) favicon.href = light ? lightIcon : icon
  const bar = document.querySelector<HTMLMetaElement>('meta[name="theme-color"]')
  if (bar) bar.content = light ? '#ffffff' : '#121317'
  // Signed UI updates can arrive on Android shells predating this method.
  const shell = window.CutlineAndroid as { setLightTheme?: (enabled: boolean) => void } | undefined
  shell?.setLightTheme?.(light)
}

initializeTheme()
syncAppearance()
subscribeTheme(syncAppearance)
