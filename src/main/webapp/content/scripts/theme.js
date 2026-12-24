/**
 * Applies the stored theme before the first paint.
 */
(function () {
  try {
    const root = document.documentElement;
    const stored = localStorage.getItem('docApplyTheme');
    if (stored === 'dark') {
      root.classList.add('docapply-dark-mode');
    } else if (stored === 'blossom') {
      root.classList.add('docapply-blossom');
    } else if (stored === 'aquabloom') {
      root.classList.add('docapply-aquabloom');
    }
  } catch {
    return;
  }
})();
