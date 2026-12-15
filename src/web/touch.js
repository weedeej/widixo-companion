// This script is also available to the offline page, which never loads the
// editor bundle. Restore the local choice before its first paint.
try {
  if (localStorage.getItem('widixo.theme') === 'light') {
    document.documentElement.dataset.theme = 'light'
    const color = document.querySelector('meta[name="theme-color"]')
    if (color) color.content = '#ffffff'
  }
} catch {
  // Private browsing can disable storage. Use the default dark theme.
}

// WebKit can deliver a native pinch independently of pointer handling.
const options = { capture: true, passive: false }
for (const type of ['gesturestart', 'gesturechange']) {
  document.addEventListener(type, (event) => event.preventDefault(), options)
}

// Chromium reports trackpad pinches as Ctrl+wheel. Keep ordinary scrolling,
// text selection and explicit keyboard zoom shortcuts available.
document.addEventListener(
  'wheel',
  (event) => {
    if (event.ctrlKey && event.cancelable) event.preventDefault()
  },
  options,
)
