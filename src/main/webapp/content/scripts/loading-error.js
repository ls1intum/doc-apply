/**
 * Shows the troubleshooting text of the start page when the client has not replaced it after five seconds.
 */
window.addEventListener('load', function () {
  setTimeout(function () {
    const errorElement = document.getElementById('loading-error');
    if (errorElement) {
      errorElement.style.display = 'block';
    }
  }, 5000);
});
