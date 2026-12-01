const readCssColor = (styles, token, fallback) =>
  styles.getPropertyValue(token).trim() || fallback

export function getChartThemeColors() {
  const styles = getComputedStyle(document.documentElement)

  return {
    surface: readCssColor(styles, '--surface', '#ffffff'),
    border: readCssColor(styles, '--gray-200', '#e5e6eb'),
    text: readCssColor(styles, '--gray-900', '#1d2129'),
    muted: readCssColor(styles, '--gray-500', '#86909c'),
    grid: readCssColor(styles, '--gray-100', '#f2f3f5'),
    brand: readCssColor(styles, '--brand-500', '#ff6a00'),
    success: readCssColor(styles, '--success', '#00b42a')
  }
}
