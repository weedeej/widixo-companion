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
