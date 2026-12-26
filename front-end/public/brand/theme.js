// A first-party, parser-blocking script: apply a saved override before the app paints.
try {
  const theme = localStorage.getItem('laslog-theme')
  if (theme === 'light' || theme === 'dark') document.documentElement.dataset.theme = theme
} catch {
  // Storage denial leaves the CSS system preference in effect.
}
